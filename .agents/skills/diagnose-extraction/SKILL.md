---
name: diagnose-extraction
description: Find why Grobid produces a wrong or incomplete TEI for a PDF and decide what kind of fix it needs. Use when a field is missing, wrong, duplicated or in the wrong place (title, authors, affiliations, abstract, sections, figures, references, callouts), when a document fails with an error code, or when investigating the documents behind a score drop.
---

# Diagnose an extraction error

Grobid is a cascade: each model works on what the previous stage gave it. An error seen in the TEI was
usually made earlier than where it shows. **Walk the cascade from the top and stop at the first stage
whose output is wrong.** Fixing a later stage for an error made earlier does not hold.

```
PDF --pdfalto--> tokens and layout
    --segmentation--> zones (front, body, references, footnotes, headers and footers, annex...)
        front      --header--> title, authors, affiliations, abstract...
                                 --name-header, affiliation-address, date
        body       --fulltext--> sections, paragraphs, figures, tables, callouts
                                 --figure, table
        references --reference-segmenter--> reference strings
                                 --citation--> fields --name-citation, date
    --assembly--> TEI (rules: linking authors to affiliations, callouts to references,
                  consolidation, sentence segmentation, coordinates)
```

## 1. Reproduce on a known configuration

- Note the version and revision of the service (`/api/version`) and check `/api/health`: `models.failed`
  must be empty. A model that failed to load is the diagnosis.
- Know the engine of each model (`models.loaded` in `/api/health`): Wapiti and DeLFT models make
  different errors. Reproduce with the configuration where the problem was seen (the skill
  `run-dl-models` for the Deep Learning models), on the code of the version reported.
- Switch consolidation off (`consolidateHeader=0`, `consolidateCitations=0`): otherwise the header and
  the references in the TEI may come from the consolidation service and not from the PDF.
- Ask for the same flavor as the original request, if any, and read what the flavor does by design
  (`doc/Grobid-specialized-processes.md`) before calling its output wrong. `/api/flavors` tells which
  models the service has for it; the others are the standard ones. By design, with `article/light` and
  `article/light-ref`, for instance, the abstract is part of the body.

## 2. Look at what each model labelled

One request gives the raw output of every model of the cascade:

```bash
curl --form input=@./paper.pdf --form debugMode=true --form consolidateHeader=0 \
     --form consolidateCitations=0 localhost:8070/api/processFulltextDocument > paper.debug.txt
```

The dump has one section per model (`=== model: segmentation ===`, `=== model: header ===`, ...). See
`doc/Grobid-service.md` ("Debug raw labelling output"). To read it:

- each row is a token with its features and, last, the predicted label. The `segmentation` section is
  different: one row per **line** of the PDF, starting with the first tokens of the line. It shows the
  order of the lines and their zone, not the words inside them;
- the labels are those of the models, not the element names of the training files: the segmentation
  model writes `<header>`, `<body>`, `<references>`, `<headnote>`, `<footnote>`, where the training TEI
  has `<front>`, `<body>`, `<listBibl>`, `<note>`. A label prefixed with `I-` starts a new field;
- `--form models=segmentation,header` restricts the dump, by exact name. With a flavor the sections
  are named after it (`segmentation-article-light`): leave the filter out rather than get an empty
  dump.

Read it in the order of the cascade:

| Stage | Question | Sign |
|---|---|---|
| pdfalto | Is the text there, in reading order, with the right characters? | lines out of order or repeated in the `segmentation` section; words missing or split and wrong glyphs in the token-level sections and in the pdfalto output |
| segmentation | Is each line in the right zone? | lines of the title page labelled body, an abstract outside the front, references labelled body or annex, footnotes inside the body |
| header, fulltext, reference-segmenter | Within the zone it received, are the fields right? | a correct zone with wrong labels inside |
| citation, names, affiliations, dates | Given the right string, are the sub-fields right? | the string is complete but split wrongly |
| assembly | The labels are right, yet the TEI is wrong? | then it is a rule in the code, not a model |

The segmentation model labels **lines**, the others label tokens. An error that starts or ends exactly
at a line or block boundary points at segmentation or at the layout features. As a rule the models of
a zone do not move text to another zone: text found in the wrong part of the TEI (an abstract in the
body, references in the body, a running title in a paragraph) was put there by segmentation, or by the
order of the lines coming from pdfalto.

Other views of the same thing:

- `createTraining` (skill `training-data`) writes what each model produced as annotated TEI, easier to
  read than the dump for long zones, and directly comparable with the training corpus.
- `teiCoordinates` adds the position of the elements in the PDF (`doc/Coordinates-in-PDF.md`).
- pdfalto alone, to see the tokens and the layout before any model. The executable of the platform is
  under `grobid-home/pdfalto/`, called by `DocumentSource` with these options:

  ```bash
  grobid-home/pdfalto/lin-64/pdfalto -fullFontName -noLineNumbers -discardClippedText -onlyGraphsCoord -annotation paper.pdf paper.xml
  ```

- The single-model services (`/api/processHeaderDocument`, `/api/processReferences`,
  `/api/processCitation`, `/api/processAffiliations`, `/api/processHeaderNames`, `/api/processDate`)
  test a stage alone on a string or a zone. They are not the same run as the full text:
  `processHeaderDocument` only reads the first pages of the PDF.

## 3. Error codes

A request that fails returns a code (`doc/Grobid-service.md`, "Errors handling"): `NO_BLOCKS` is a
scanned PDF without text layer, `PDFALTO_CONVERSION_FAILURE` and `TIMEOUT` are about the PDF conversion,
`TOO_MANY_BLOCKS` and `TOO_MANY_TOKENS` are size limits of `grobid.yaml`, `TAGGING_ERROR` is a model or
engine failure. An unknown `flavor` is refused with a `400` before the document is read. A request that fails must stay a failure: do not turn an exception into an empty result
to make a document "pass", the next person will read the empty result as "nothing to extract".

## 4. Choose the fix

| First wrong stage | Kind of fix |
|---|---|
| pdfalto (missing text, wrong order, glyphs) | in pdfalto, a separate project; in Grobid only the options and limits passed to it |
| a model, and the training corpus annotates such cases differently from each other | annotation errors: fix them across the corpus (skill `training-data`), then retrain |
| a model, the corpus is consistent but has few documents of that kind | more training data of that kind, chosen for what they represent |
| a model, and the features do not carry the information it would need | feature change, which means regenerating the features and retraining every model that uses them |
| assembly or post-processing | a rule in the code, with a unit test built from the labelled sequence |

Before deciding, look in the corpus of the model (`grobid-trainer/resources/dataset/<model>/corpus`) for
similar cases, for example with `grep -l` on the heading or the wording that characterises them: how
they are annotated tells whether the model learned an inconsistency or never saw the case. If the
corpus has many consistent examples and the model still fails on documents like them, more of the same
will not help: the features do not let the model tell the case apart.

For a rule:

- State it on structure and layout (what is between two elements, same line, same block, same font, an
  explicit marker) before reaching for a distance threshold, and never on a list of words or tokens
  taken from the few documents at hand. A rule tuned on five documents breaks the sixth.
- One document is a case, not evidence. Measure the rule on a few hundred documents with the skill
  `measure-change` before proposing it: count how many outputs it changes and how many of those are
  better.

For several documents at once, `grobid-home/scripts/select_error_cases.py` selects error cases from a
processed corpus by comparing the TEI with the gold XML.
