---
name: add-model-or-flavor
description: Add a new flavor (a variant of the segmentation, header or fulltext model for another kind of document) or a new sequence labelling model to Grobid, and wire it through the code, the trainer, the configuration, the build and the evaluation. Use when asked to create a flavor or a model, or when a flavor is ignored at training or at processing time.
---

# Add a flavor or a model

Reference pages: `doc/Grobid-specialized-processes.md` ("Adding a new flavor (for developers)"),
`doc/Notes-grobid-developers.md` ("Configuration of GROBID module models"), `doc/Configuration.md`.

First decide which one is needed:

- a **flavor** when the cascade stays the same and one or more of `segmentation`, `header`, `fulltext`
  need their own training data, and possibly their own labels, for another kind of document. The other
  models are shared with the standard processing;
- a **model** when a new structure has to be labelled that no existing model covers;
- neither when more training data for an existing model would do: a flavor splits the data and has to
  be maintained, trained and evaluated on its own.

## A flavor

A flavor is identified by a string such as `article/light` or `sdo/ietf`, and must be registered. What
happens otherwise depends on the side:

| | Unregistered or misspelt flavor | Registered flavor, no model on disk |
|---|---|---|
| service | rejected with a `400` error that lists the known flavors | uses the standard model, with a line in the log |
| trainer | **prints a warning and trains the standard model** | **trains the standard model** |

Except for the `400`, all of them give plausible results from the wrong model.

For the trainer of a registered flavor, this means: **as long as the flavored model is
not on disk, training the flavor trains the standard model**, on the standard corpus, and replaces the
standard model at the end. The first training of a new flavor therefore needs the bootstrap of the
skill `train-model` ("Run it"): create the model file at the flavor's path first, and check the corpus
paths the trainer prints.

For a flavor `xxx/yyy` of the `segmentation` model (the same for `header` and `fulltext`):

| Step | Where |
|---|---|
| 1. Register the identifier | `Flavor` enum in `grobid-core/src/main/java/org/grobid/core/GrobidModels.java`: `XXX_YYY("xxx/yyy")`. Also add the model entry next to the existing ones (`SEGMENTATION_XXX_YYY("segmentation/xxx/yyy")`): the flavored model resolves without it, but the `models` filter of the debug dump only knows the entries of the enum |
| 2. Labels differ from the standard model? add a SAX parser and select it for the flavor | `grobid-trainer/src/main/java/org/grobid/trainer/sax/`, selection in the trainer (`SegmentationTrainer`, `HeaderTrainer`, `FulltextTrainer`) |
| 3. Register the trainer | "Flavor variants" block of `grobid-trainer/src/main/java/org/grobid/trainer/TrainerRegistry.java`, used by the trainer jar and the training web API (the Gradle task does not go through it). Look at the keys of the existing flavors before naming yours: they are shortened (`header-ietf`, `segmentation-light-ref`) |
| 4. Add the Gradle task | `complexTrainerTasks` in `build.gradle`: `"train_segmentation_xxx_yyy": ["org.grobid.trainer.SegmentationTrainer", "xxx/yyy"]`; the existing names are shortened too (`train_header_ietf`) |
| 5. Training data | `grobid-trainer/resources/dataset/segmentation/xxx/yyy/` with `corpus/tei`, `corpus/raw`, `evaluation/` and `crfpp-templates/` holding the template under the name of the base model (`segmentation.template`) |
| 6. Configuration block | `grobid-home/config/grobid.yaml`, `name: "segmentation-xxx-yyy"`, with a `wapiti` block (start from the values of the base model). Engine and architecture are inherited from the base model unless set; set `engine: "wapiti"` explicitly when only a Wapiti model exists, as `header-sdo-ietf` does. Keep `grobid-full.yaml` and `grobid-evaluation.yaml` in step |
| 7. Evaluation decision | every flavor must be either given its fields in `EvaluationFieldSelection` or listed in `UNSUPPORTED_FLAVORS` of `FieldSpecificationTest`, which fails otherwise; and in the list of unsupported flavors of `doc/End-to-end-evaluation.md` ("Flavors") |
| 8. Tests | the per-flavor cases of `GrobidModelsTest` and `GrobidRestServiceParamsTest` |
| 9. Console and documentation | the flavor selector of `grobid-service/src/main/resources/web/index.html`; the table of flavors in `doc/Grobid-specialized-processes.md` |

Then train it (skill `train-model`, with the bootstrap above); the model lands in
`grobid-home/models/segmentation/xxx/yyy/`.

To make the flavor part of the end-to-end evaluation (only meaningful if a gold corpus of that kind of
document exists):

- declare the fields it produces in `EvaluationFieldSelection`
  (`grobid-trainer/src/main/java/org/grobid/trainer/evaluation/utilities/`); the flavors without an
  entry are rejected by the evaluation with an explicit error;
- add it to the `flavor` input and to the `flavor:*` labels of `.github/workflows/evaluation.yml`, and
  to the table of `doc/End-to-end-evaluation.md` ("Flavors").

### Check that the flavored model is really used

Because of the silent fallback, this check is part of the work, not an option:

1. the training log reads the corpus of the flavor (the trainer prints the paths at its start:
   `.../dataset/segmentation/xxx/yyy/corpus/...`, not `.../dataset/segmentation/corpus/...`), with no
   `Warning, the flavor is not recognized`, and `git status` shows the model of the flavor as the only
   model changed;
2. the model file exists at the flavor's path, with a date after the training started;
3. after a restart of the service, `curl localhost:8070/api/flavors` lists the model under the flavor
   (`{"flavor": "xxx/yyy", "models": ["segmentation"]}`): it gives the models found on disk for the
   engine configured. An empty list means that the standard models are used (except for `blank`, which
   applies no model);
4. after the same restart (the parsers of a flavor are created once and kept), a PDF sent to
   `/api/processFulltextDocument` with `--form flavor=xxx/yyy --form debugMode=true` gives a section
   named after the flavored model (`=== model: segmentation-xxx-yyy ===`), and the log of the service
   does not say `The requested flavor xxx/yyy for model segmentation ... is not available on disk.
   Defaulting to the standard model`. That message is expected for the models the flavor does not
   have (a header-only flavor logs it for `segmentation` and `fulltext`). The `flavor` parameter
   exists on the full text services, on `processReferences` (where it selects the segmentation model)
   and on `createTraining`, not on `processHeaderDocument`;
5. a unit test covers `Flavor.fromLabel("xxx/yyy")` and the selection of the parser.

## A model

Follow an existing model of the same kind from end to end; `funding-acknowledgement` is a compact one
that touches every place. The pieces, in the order they depend on each other:

| Piece | Where (example: funding-acknowledgement) |
|---|---|
| Registry entry, whose string is the directory under `grobid-home/models` | `GrobidModels.FUNDING_ACKNOWLEDGEMENT` |
| Labels | `grobid-core/src/main/java/org/grobid/core/engines/label/TaggingLabels.java` |
| Features | `grobid-core/src/main/java/org/grobid/core/features/FeaturesVectorFunding.java` |
| Parser: builds the features, calls the model, turns the labels into objects and TEI | `engines/FundingAcknowledgementParser.java`, registered in `EngineParsers`, called from the stage that feeds it (`FullTextParser`) |
| Training files written by `createTraining`, so that the corpus can be produced from PDFs | the same parser and the stage that calls it |
| SAX parser reading the training TEI | `grobid-trainer/.../sax/TEIFundingAcknowledgementSaxParser.java` |
| Trainer | `grobid-trainer/.../FundingAcknowledgementTrainer.java`, registered in `TrainerRegistry` |
| Gradle task | `trainerTasks` in `build.gradle` |
| Corpus and Wapiti template | `grobid-trainer/resources/dataset/<model>/{corpus,evaluation,crfpp-templates}` |
| Configuration block (engine, Wapiti stopping criteria, DeLFT architecture and sequence lengths) | `grobid-home/config/grobid.yaml` and the two presets |
| Service entry point, if the model is callable alone | `GrobidPaths`, `GrobidRestService`, `GrobidRestProcessString` |
| Raw output in the debug dump | the list of models of `doc/Grobid-service.md` ("Debug raw labelling output") |
| Guidelines and documentation | a page under `doc/training/`, the list of models in `doc/Training-the-models-of-Grobid.md` |

Rules that hold for any new model:

- The features written at training time and at processing time must come from the same code. A model
  whose trainer builds features one way and whose parser builds them another way trains well and
  predicts badly. Pin them with a case in `FeatureGenerationGoldenTest` (skill `build-and-test`).
- The code that turns labels into objects is tested without the model, with `GrobidModels.DUMMY` and a
  labelled sequence as input.
- Start with Wapiti: it trains on little data and its failures are easier to read. Add the DeLFT
  configuration when the corpus is large enough to compare the two (skill `measure-change`).
- A model shipped in `grobid-home/models` must be reproducible from the corpus committed with it.
- A model that fails to load or to tag makes the request fail; do not return an empty result instead.
