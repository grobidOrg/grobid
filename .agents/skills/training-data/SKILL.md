---
name: training-data
description: Create, correct, add or audit the training data of a Grobid model (TEI annotation files and raw feature files under grobid-trainer/resources/dataset). Use when generating pre-annotated files from PDFs with createTraining, correcting annotations, adding documents to a corpus, fixing an annotation error across a corpus, or when a trainer reports a document it cannot align.
---

# Training data

Reference pages: `doc/training/General-principles.md` and the guideline page of each model in
`doc/training/`, `doc/Training-the-models-of-Grobid.md` ("Generation of training data"),
`doc/Grobid-service.md` ("Generate training data"), `doc/PDF-TEI-Editor.md`.

## What a training document is

For a model that uses layout features (`segmentation`, `header`, `fulltext`, `reference-segmenter`,
`figure`, `table`) a document is **two files that go together**:

- `corpus/tei/<name>.training.<model>.tei.xml`: the text of the zone with the annotation tags. This is
  the file a person corrects.
- `corpus/raw/<name>.training.<model>`: one line per token with its features (font, position, lexicon
  matches); for `segmentation`, one line per line of the PDF. It is generated and never edited by hand.

The trainer walks both in parallel and matches them token by token. The other models (`date`,
`citation`, `name/header`, `name/citation`, `affiliation-address`, `funding-acknowledgement`,
`patent/citation`) have only XML files, directly under `corpus/`.

Layout under `grobid-trainer/resources/dataset/<model>/`: `corpus/` is used for training,
`evaluation/` is the holdout set of the model, `crfpp-templates/` holds the Wapiti feature templates,
and a flavor has the same three directories under `<flavor>/` (for example `header/article/light/`).

## Creating new documents

1. **Read the guideline page of the model first**: `doc/training/segmentation.md`, `header.md`,
   `fulltext.md`, `Bibliographical-references.md`, `affiliation-address.md`, `date.md`. The labels are
   not always what the name suggests (for instance what belongs to the header zone of the segmentation
   model and what goes to the body or the annex).
2. **Pre-annotate with `createTraining`**, never from scratch, on a server with the configuration of
   the full Docker image (the image itself, or the skill `run-dl-models`): the better the
   pre-annotation, the less there is to correct. Some models, such as `segmentation`, run with Wapiti
   there too; what matters is to use the models that are deployed.
   Name the PDF as the document should be named in the corpus, without spaces, before sending it: the
   files in the zip take its name.

   ```bash
   curl --form input=@./paper.pdf --output paper.zip localhost:8070/api/createTraining
   ```

   Add `--form flavor=article/light-ref` for a flavor. The zip holds the files of every model that
   found something to annotate (`doc/training/General-principles.md` lists them), and some `.rawtxt`
   text dumps. Take only the pair of the model you are working on: files added uncorrected to the
   corpus of another model are noise for it. The batch command
   `createTraining` (`doc/Grobid-batch.md`) does the same for a directory. `createTrainingBlank` gives
   the text and the features without labels, to start a new model.
3. **Correct the TEI**, by hand or in the PDF-TEI Editor, following two rules without exception:
   - **the text is never changed**: no typo fixed, no character added or removed, no reordering. Only
     the tags move. The model must learn on the text exactly as it is extracted from the PDF, noise
     included;
   - `<lb/>` marks a real end of line of the PDF and is part of the text stream: it stays where it is.
     A line break in the XML file itself is only a space.
4. **Put both files in the corpus**, TEI under `corpus/tei`, raw under `corpus/raw`, without renaming
   one of them alone. New documents go to `corpus/`; `evaluation/` only changes on purpose. The
   segmentation trainer looks for the raw file named as the TEI file without `.tei.xml`; the header
   trainer first uses the PDF name declared in the TEI.
5. **Validate each document with the trainer**, because a document that does not align is skipped or
   half-used without failing the training:
   - the XML is well-formed: `xmllint --noout <file>`;
   - start the training of the model (`./gradlew train_<model>`, skill `train-model`) and read the
     beginning of its output, before the iterations of the engine: it must not report the document as
     missing its raw file (`raw header file not found for ...`, `The raw file does not exist`) nor,
     for segmentation, as dropped
     (`too many synchronization issues, file not used in training data and to be fixed!`);
   - the segmentation trainer also prints an alignment summary: `documents used: N (fully aligned: A,
     partially aligned: P)`, `documents discarded: D`, and the list of the documents with the lowest
     share of raw lines written. A new document must be fully aligned: it must not raise the partially
     aligned or discarded counts, nor appear in that list;
   - this is the start of a real training, which runs for hours and replaces the model at its end.
     Either let it be the retraining, or interrupt it once the data is checked: the model on disk is
     only replaced when a training completes.

When the guidelines do not say how to annotate a kind of document (the title pages of a thesis, a
report, a book chapter), do not decide alone: look at how the corpus annotates similar documents
(`grep -l` on a characteristic word over `corpus/tei`), ask the maintainers when it is not settled, and
write the rule in the guideline page with the documents.

## Changing existing data

- Fix a real annotation error wherever it occurs: search the whole corpus for the same pattern, and
  apply the same decision to `corpus/` and `evaluation/`. One document corrected against the rest of
  the corpus teaches the model a contradiction.
- If the fix settles a case the guidelines did not cover, add the rule to the guideline page of the
  model in the same change.
- A TEI correction only moves tags, so the raw file stays valid. If you find yourself needing to edit
  a raw file, the change is not an annotation correction: stop and look at the next section.
- The light flavors use copies of the standard segmentation, header and fulltext corpora, with the
  abstract moved out of the header (`doc/Grobid-specialized-processes.md`): a correction or an addition
  to the standard corpus has to be carried to the copy.
- Moving documents between `corpus/` and `evaluation/` makes the model's evaluation incomparable with
  the earlier ones: do it only on purpose, and say so.
- After a change of data, the models trained on it are stale: see the skill `train-model`.

## Regenerating raw feature files

Needed when the features or the tokenisation change (see `FeatureGenerationGoldenTest` in the skill
`build-and-test`). It requires the source PDFs, which are not in the repository.

- Do not run a plain `createTraining` over a corrected corpus and keep its raw files: today's models
  draw the zones differently from the ones that produced the stored document (another header zone,
  other reference block), so the new raw file no longer covers the tokens of the corrected TEI.
  Regenerate the features **for the stored zone**.
- Gate every document: the regenerated raw file must align with the unchanged TEI in the trainer, as in
  step 5 above. A high share of matching tokens is not enough, the trainer can still reject the
  document.
- Compare tokens after normalisation: older raw files carry unnormalised dashes and Unicode forms.
- Keep the documents that cannot be regenerated as they were, and list them.

## Choosing documents

- Add documents because they represent a kind of document or layout the corpus lacks, not because a
  benchmark failed on them. Documents picked from the failures of an evaluation corpus tune the model
  to that corpus and make its scores meaningless; the same paper may also be in an evaluation corpus
  under another identifier.
- Only documents whose licence allows redistribution go into the repository.
- Prefer several documents of different sources to many from one journal: the layout features make
  near-duplicates of documents sharing a template.
