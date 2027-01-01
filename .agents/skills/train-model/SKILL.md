---
name: train-model
description: Train or retrain a Grobid sequence labelling model, with Wapiti (CRF) or DeLFT (Deep Learning), for the standard model or a flavor. Use when asked to retrain a model after a change of training data or features, to run a holdout, split or n-fold evaluation of a model, or to find which Gradle task trains a model and where the result is written.
---

# Train a Grobid model

Reference pages: `doc/Training-the-models-of-Grobid.md`, `doc/Grobid-specialized-processes.md`
("Training the specialised flavor models"), `doc/Deep-Learning-models.md`.

## 1. Find the task

The tasks are declared in `build.gradle` (maps `trainerTasks` and `complexTrainerTasks`). The task name
is not always the model name:

| Model (directory under `grobid-home/models`) | Task |
|---|---|
| `segmentation`, `header`, `fulltext` | `train_segmentation`, `train_header`, `train_fulltext` |
| the same for a flavor | `train_<model>_article_light`, `train_<model>_article_light_ref`, `train_header_ietf`, `train_segmentation_ietf` |
| `reference-segmenter` | `train_reference_segmentation` |
| `citation`, `date`, `figure`, `table`, `shorttext` | `train_citation`, `train_date`, `train_figure`, `train_table`, `train_shorttext` |
| `affiliation-address` | `train_affiliation_address` |
| `name/header`, `name/citation` | `train_name_header`, `train_name_citation` |
| `patent/citation` | `train_patent_citation` |
| `funding-acknowledgement` | `train_funding_acknowledgement` |

`./gradlew train_<name>` trains on every file of `grobid-trainer/resources/dataset/<model>/corpus`, then
evaluates on `.../<model>/evaluation` and prints the report. A flavor reads
`grobid-trainer/resources/dataset/<model>/<flavor>/` (for example `header/article/light/corpus`).
`article/light-ref` is a link to the `article/light` data: the two flavors have separate models trained
on the same files, so a change of that data concerns both.

A flavored model is written with slashes in paths (`header/article/light`) and with hyphens as a name
(`header-article-light`: the configuration block, the DeLFT directory, the feature file in
`grobid-home/tmp`).

For a split, an n-fold evaluation, an incremental training or other Wapiti parameters, use the trainer
jar (`./gradlew clean assemble` first), as described in `doc/Training-the-models-of-Grobid.md`
("Train and evaluation separately and using more parameters (full mode)"): mode `0` train, `1` evaluate,
`2` split with `-s <ratio>`, `3` n-fold with `-n <folds>`, and `-i` for incremental.

## 2. Check which engine will train

The engine is the one configured for the model in `grobid-home/config/grobid.yaml` (`engine: "wapiti"`
or `engine: "delft"`). A flavor without its own `engine` follows its base model. Read the block of the
model before starting: with the wrong engine, hours go into the wrong model.

- **Wapiti** writes `grobid-home/models/<model>/model.wapiti` (a flavor:
  `grobid-home/models/header/article/light/model.wapiti`). The new model is first written as
  `model.wapiti.new` and takes its place when the training completes; the previous one is renamed
  `model.wapiti.old`. Git ignores `*.old` but not `*.new`: remove the `.new` file an interrupted
  training leaves behind. The stopping criteria (`epsilon`, `window`, `nbMaxIterations`)
  are in the `wapiti` block of the model, the thread count in `grobid.wapiti.nbThreads`.
- **DeLFT** runs `delft/applications/grobidTagger.py` in the directory `delft.install`, which must be a
  source checkout of DeLFT, in the Python environment Grobid is started from. The model is written to
  `grobid-home/models/<model>-<architecture>[-<suffix>]`. See the skill `run-dl-models` for the
  environment.

Most models exist in both forms (for example `header/model.wapiti` and `header-BidLSTM_CRF_FEATURES/`).
A change of training data makes both stale. Retrain both, or say explicitly which one was not retrained.

## 3. Run it

- Check what else is training on the machine: `ps -eo pid,etime,cmd | grep -E "train_|org.grobid.trainer"`
  (the trainer itself runs as `java ... org.grobid.trainer.<Model>Trainer`). Wapiti uses every
  processor (`nbThreads: 0`), so two trainings at once slow each other down; two trainings of the same
  model in one checkout also write the same model file.
- The large models (segmentation, header, fulltext) take hours with Wapiti. Start a long training in
  the background with its output in a log file (for example
  `nohup ./gradlew train_header > logs/train_header.log 2>&1 &`; `logs/` is ignored by git), confirm
  that the paths it prints are those of the corpus you mean and that the first iterations appear, then
  **watch the log for `BUILD SUCCESSFUL` or `BUILD FAILED`** rather than checking from time to time.
- Read the first part of the log before leaving it: the trainers of the layout-based models report the
  documents they cannot use (`raw header file not found for ...`, `The raw file does not exist`). The
  segmentation trainer also prints an alignment summary, and
  `too many synchronization issues, file not used in training data and to be fixed!` for a document it
  drops. A dropped document is a data problem to fix first (skill `training-data`), not something to
  train around.
- A flavor is always trained on its own corpus, into its own model, whether that model exists already or
  not. An unknown flavor name (`Unknown flavor '...', must be one of ...`) or a flavor without corpus
  (`No training corpus for the model ...`) stops the training. The paths printed at the start
  (`TEI files: .../dataset/<model>/<flavor>/corpus/tei`) confirm which corpus is read.
- Never stop the Gradle daemons (`./gradlew --stop`) to "clean up": it kills the trainings of every
  checkout of the user.

### Training a DeLFT model outside Grobid

On a machine with a GPU, DeLFT can be run directly. Its input is the feature file Grobid builds from the
corpus: every trainer writes it to `grobid-home/tmp/<model>*.train` before starting the engine, and the
file stays there. Then, in the DeLFT directory:

```bash
python -m delft.applications.grobidTagger <model> train --architecture <architecture> --embedding glove-840B --input <file>.train
```

The result is under `data/models/sequenceLabelling/grobid-<model>-<architecture>` of DeLFT: copy it to
`grobid-home/models/` **without the `grobid-` prefix**. Use the DeLFT version given by `DELFT_VERSION`
in `Dockerfile.delft`.

## 4. After the training

1. Keep the evaluation report the trainer printed (per-label precision, recall, F1): it is the first
   comparison with the previous model, on the model's own evaluation set.
2. Process a few documents with the new model and look at the output before any benchmark.
3. Run the end-to-end evaluation (skill `e2e-evaluation`) for a model that feeds the published scores,
   and report the scores as a measurement, not as the reason to keep or drop the model: retraining on
   unchanged data already moves them a little. The effect of the new model on the output is studied
   with the skill `measure-change`.
4. Commit the model together with the training data or the code that produced it, so that a commit
   never holds a model that its own tree cannot reproduce. Say in the message which data and engine.

## Traps

- `article/light` and `article/light-ref` share one corpus per model
  (`dataset/{segmentation,header,fulltext}/article/light`), a copy of the standard corpus with the
  abstract moved out of the header. After an update of the standard corpus, refresh the copy before
  training a light model (`doc/Grobid-specialized-processes.md`).
- There is no Deep Learning model for `fulltext`: it is Wapiti only.
- The trainers read the corpus in the order of the file names since #1714; before, in the order given by
  the file system. The folds of an n-fold evaluation are therefore not the ones of an older revision:
  compare two n-fold results only when both were obtained with this order.
- A change in feature generation changes the strings the model sees. Models trained before it degrade
  silently: regenerate the raw feature files of the corpus and retrain (see `FeatureGenerationGoldenTest`
  in the skill `build-and-test`).
- The models in the repository are not compacted. `./gradlew compactModels` is run when the Docker
  images are built, not before a commit.
- A full training with all the data is better than several incremental ones. Use `-i` only to get a
  quick model while producing training data.
