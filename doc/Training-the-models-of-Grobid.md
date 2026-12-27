<h1>Training and evaluating GROBID models</h1>

## Models

Grobid uses different sequence labelling models depending on the labeling task to be realized. For a complex extraction and parsing tasks (for instance header extraction and parsing), several models are used in cascade. The current models are the following ones:

* affiliation-address

* date

* citation

* header

* name-citation

* name-header

* patent

* segmentation

* reference-segmenter

* fulltext

* figure

* table

* funding-acknowledgement

The models are located under `grobid/grobid-home/models`. Each of these models can be retrained using amended or additional training data. For production, a model is trained with all the available training data to maximize the performance. For development purposes, it is also possible to evaluate a model with part of the training data as frozen set (e.g. holdout set), automatic random split or apply 10-fold cross-evaluation.

## Train and evaluate

> **Two ways to run a training.** The command line (the Gradle `train_*` tasks described in this
> section) is the main and recommended way to train and evaluate models. Alternatively, a training
> can be launched and controlled remotely through GROBID's REST API — start a training, follow its
> progress, list the ongoing trainings and interrupt one. See the
> [Training web API](Grobid-service.md#training-web-api) (`/api/modelTraining`,
> `/api/trainingResult`, `/api/allTraining`, `/api/killTraining`) for details.

The sub-project grobid-trainer is be used for training. The training data is located under the grobid-trainer/resources folder, more precisely under `grobid/grobid-trainer/resources/dataset/*MODEL*/corpus/`
where *MODEL* is the name of the model (so for instance, `grobid/grobid-trainer/resources/dataset/date/corpus/`).

Trainers read corpus files in case-sensitive filename order, independent of directory listing order.
Names are compared as returned by the filesystem, without Unicode normalization. Compared with
older versions, the new order can change generated data files, retrained model bytes, and
cross-validation folds or scores. Existing models are unaffected until retrained.

When generating a new model, a segmentation of data can be done (e.g. 80%-20%) between TEI files for training and for evaluating. This segmentation can be done following two manner:

- manually: annotated data are moved into two folders, data for training have to be present under `grobid/grobid-trainer/resources/dataset/*MODEL*/corpus/`, and data for evaluation under `grobid/grobid-trainer/resources/dataset/*MODEL*/evaluation/`.

- automatically: The data present under `grobid/grobid-trainer/resources/dataset/header/corpus` are randomly split following a given ratio (e.g. 0.8 for 80%). The first part is used for training and the second for evaluation.

There are different ways to generate the new model and run the evaluation, whether running the training and the evaluation of the new model separately or not, and whether to split automatically the training data or not. For any methods, the newly generated models are saved directly under grobid-home/models and replace the previous one. A rollback can be made by replacing the newly generated model by the backup record (`<model name>.wapiti.old`).

### Train and evaluation in one command (simple mode)

For simple training without particular parameters, a single command can be used as follow. All the available annotated files under `grobid/grobid-trainer/resources/dataset/*MODEL*/corpus` will be used for training and all available annotated files under `grobid/grobid-trainer/resources/dataset/*MODEL*/evaluation/` will be used for evaluation.

Under the main project directory `grobid/`, run the following command to execute both training and evaluation:

```bash
> ./gradlew train_<name_of_model>
```

Example: `train_header`, `train_date`, `train_name_header`, `train_name_citation`, `train_citation`, `train_affiliation_address`, `train_fulltext`, `train_patent_citation`, ...

Examples for training the header model:

```bash
> ./gradlew train_header
```

Examples for training the model for names in header:

```bash
> ./gradlew train_name_header
```

### Train and evaluation separately and using more parameters (full mode)

To have more flexibility and options for training and evaluating the models, use the following commands.

First be sure to have the full project libraries locally built (see [Install GROBID](Install-Grobid.md) for more details):

```bash
> ./gradlew clean build
```

Under the main project directory `grobid/`:

**Train** (generate a new model):

```bash
> java -Xmx1024m -Djava.library.path=grobid-home/lib/lin-64:grobid-home/lib/lin-64/jep -jar grobid-trainer/build/libs/grobid-trainer-<current version>-onejar.jar 0 <name of the model> -gH grobid-home
```

The training files considered are located under `grobid/grobid-trainer/resources/dataset/*MODEL*/corpus`

The training of the models can be controlled using different parameters. The `nbThreads` parameter in the configuration file `grobid-home/config/grobid.yaml` can be increased to speed up the training. Similarly, modifying the stopping criteria can help speed up the training. Please refer [this comment](https://github.com/kermitt2/grobid/issues/336#issuecomment-412516422) to know more.

**Evaluate**:

```bash
> java -Xmx1024m -Djava.library.path=grobid-home/lib/lin-64:grobid-home/lib/lin-64/jep -jar grobid-trainer/build/libs/grobid-trainer-<current version>-onejar.jar 1 <name of the model> -gH grobid-home
```

The considered evaluation files are located under `grobid/grobid-trainer/resources/dataset/*MODEL*/evaluation`

**Automatically split data, train and evaluate**:

```bash
> java -Xmx1024m -Djava.library.path=grobid-home/lib/lin-64:grobid-home/lib/lin-64/jep -jar grobid-trainer/build/libs/grobid-trainer-<current version>-onejar.jar 2 <name of the model> -gH grobid-home -s <segmentation ratio as a number between 0 and 1, e.g. 0.8 for 80%>
```

For instance, training the date model with a ratio of 75% for training and 25% for evaluation:

```bash
> java -Xmx1024m -Djava.library.path=grobid-home/lib/lin-64:grobid-home/lib/lin-64/jep -jar grobid-trainer/build/libs/grobid-trainer-<current version>-onejar.jar 2 date -gH grobid-home -s 0.75
```

A ratio of 1.0 means that all the data available under `grobid/grobid-trainer/resources/dataset/*MODEL*/corpus/` will be used for training the model, and the evaluation will be empty.

**Incremental training**:

The previous commands were starting a training from scratch, using all available training data in one training task.
Incremental training will start from an existing already train model and apply a further training task using the available training data under `grobid/grobid-trainer/resources/dataset/*MODEL*/corpus`.

Launching an incremental training is similar as the previous commands, but adding the parameter `-i`. An existing model under `grobid/grobid-home/models/*MODEL*` must be available. For example:

```bash
> java -Xmx1024m -Djava.library.path=grobid-home/lib/lin-64:grobid-home/lib/lin-64/jep -jar grobid-trainer/build/libs/grobid-trainer-<current version>-onejar.jar 0 <name of the model> -gH grobid-home -i
```

Note that a full training from scratch with all training data should normally provide better accuracy for a model than several iterative training with a partition of the training data. Using incremental training makes sense for example when the model has been trained with a lot of data during days/weeks, and an update is required, or for the development of training data when the update of a model must be quick to generate new training data.

In incremental training phases, the training parameters might require some update to stop the training earlier than in normal full training.

### Training Deep Learning (DeLFT) models

When the engine of a model is `delft`, the same commands train a DeLFT model. GROBID then runs DeLFT's training script in the DeLFT directory indicated by `delft.install`, which must be a source checkout of DeLFT (see [Deep Learning models](Deep-Learning-models.md#getting-started-with-deep-learning)):

```bash
python3 delft/applications/grobidTagger.py <model> train --input <training data> --output grobid-home/models \
    --architecture <delft.architecture> --embedding <delft.embeddings_name> --suffix <delft.suffix>
```

`python3` is the one of the environment GROBID is started in, which must be the environment where DeLFT is installed. The model is written to `grobid-home/models/<model>-<architecture>-<suffix>` (`<model>-<architecture>` without `suffix`), the directory GROBID loads it from with the same configuration. Without `embeddings_name`, the model is trained with `glove-840B`; an empty `embeddings_name` trains a model without word embeddings. `useELMo` is not supported by DeLFT 1.x.

A model trained directly with DeLFT (`python -m delft.applications.grobidTagger <model> train --architecture <architecture> --embedding glove-840B`) is saved under `data/models/sequenceLabelling/grobid-<model>-<architecture>` of the DeLFT directory (`grobid-<model>-<architecture>-<suffix>` with `--suffix`): copy it to `grobid-home/models/` without the `grobid-` prefix, e.g. `grobid-home/models/header-BidLSTM_CRF_FEATURES`.

DeLFT 1.x saves the weights as `model.safetensors`. It still loads the models trained with DeLFT 0.4.x (TensorFlow, `model_weights.hdf5`), such as the shipped ones, when installed with the `tensorflow-models` extra.

### N-folds cross-evaluation

For robust evaluation and reporting, n-fold cross-evaluation is commonly used, see the [Wikipedia article](https://en.wikipedia.org/wiki/Cross-validation_(statistics)).

GROBID implementation follows the standard approach, shuffling and dividing the annotated corpus in N equals folds, and performing N training and evaluations, where N-1 folds are used for training and the last one for evaluation. Folds are rotating for each training/evaluation, and thus each fold will be used for evaluation successively at least one time. Finally the evaluation scores for the N folds are averaged, the worst and best training/evaluations being indicated as information.

For performing a N fold evaluation:


```bash
> java -Xmx1024m -Djava.library.path=grobid-home/lib/lin-64:grobid-home/lib/lin-64/jep -jar grobid-trainer/build/libs/grobid-trainer-<current version>-onejar.jar 3 <name of the model> -gH grobid-home -n FOLD-NUMBER
```

`FOLD_NUMBER` must be > 1.

For instance for a 10-fold evaluation of the date model:
```bash
> java -Xmx1024m -Djava.library.path=grobid-home/lib/lin-64:grobid-home/lib/lin-64/jep -jar grobid-trainer/build/libs/grobid-trainer-<current version>-onejar.jar 3 date -gH grobid-home -n 10
```


## Generation of training data

To generate some training data from some input PDF, there are two ways. The recommended way is to use the [web service API](Grobid-service.md#generate-training-data). Alternatively, the batch grobid-core-`<current version>`.onejar.jar can be used: [Grobid batch](Grobid-batch.md) (`createTraining`).

For each PDF document in input directory, GROBID generates different files because each model has separate training data, and thus uses separate files. So we have one file for header (`*.training.header.tei.xml`), one for dates (`*.training.date.tei.xml`), one for names, etc...

When a model uses PDF layout features, an additional feature file (for example `*.training.header` for the header model) is generated without `.tei.xml` extension.

If you wish to maintain the training corpus as gold standard, these automatically generated data have to be checked and corrected manually before being moved to the training/evaluation folder of the corresponding model. For correcting/checking these data, the guidelines presented in the next section must be followed to ensure the consistency of the whole training sets.

The correction can be done in any text/XML editor, or with a dedicated graphical tool: the web-based [PDF-TEI Editor](PDF-TEI-Editor.md) lets you edit the pre-annotated TEI side-by-side with the source PDF, with schema validation and version control. See the [dedicated page](PDF-TEI-Editor.md) for details.


## Training guidelines

Annotation guidelines for creating the training data corresponding to the different GROBID models are available from the [following page](training/General-principles.md).


## Frequently asked questions

### Is there a GUI tool for annotating training data?

([#139](https://github.com/kermitt2/grobid/issues/139), [#610](https://github.com/kermitt2/grobid/issues/610))

Yes. The web-based [PDF-TEI Editor](PDF-TEI-Editor.md) lets you edit GROBID TEI training data alongside the PDF. The typical workflow is: use `createTraining` to pre-annotate, then open the generated TEI XML files in the editor for visual correction. See the [dedicated page](PDF-TEI-Editor.md) for details.

### Can I generate training data automatically (e.g., from BibTeX)?

([#147](https://github.com/kermitt2/grobid/issues/147))

Possible in theory by converting BibTeX to TEI XML format, but manual correction is always needed. Automated alignment provides volume but introduces redundancy.

### How are evaluation metrics calculated?

([#175](https://github.com/kermitt2/grobid/issues/175))

GROBID uses field-level metrics. Accuracy includes true negatives. Precision/recall are computed per field (title, authors, etc.), not per document.

### Why is CRF training slow? Why doesn't it scale with more CPUs?

([#431](https://github.com/kermitt2/grobid/issues/431), [#898](https://github.com/kermitt2/grobid/issues/898))

CRF training has serialized bottlenecks between epochs. Adding more CPUs shows diminishing returns. The model complexity (potentially 80M+ features) is the bottleneck, not parallelism. For faster training, consider deep learning models (BidLSTM-CRF, BERT).

### Why do training data files have inconsistent names?

([#467](https://github.com/kermitt2/grobid/issues/467))

Historical artifact from the original CORA dataset. TEI files and feature files may have mismatched naming conventions. This doesn't affect training functionality.

### How much training data do I need?

([#600](https://github.com/kermitt2/grobid/issues/600), [#974](https://github.com/kermitt2/grobid/issues/974))

There's no fixed threshold; it depends on document variability. Use learning curves (train with increasing data, measure improvement). Manual annotations consistently outperform synthetic data. The iterative approach works best: process documents, identify failures, add those as training examples.

### Can I annotate only specific labels (e.g., just title and abstract)?

([#806](https://github.com/kermitt2/grobid/issues/806))

No. Selective labeling hurts accuracy. All labels in a model must be annotated; the extra labels provide context that strengthens the labels you care about.

### I trained the wrong model — common training mistakes

([#820](https://github.com/kermitt2/grobid/issues/820))

Ensure you use the correct model name and corpus directory. E.g., training `reference-segmenter` is not the same as training `citation`. Check `grobid-trainer/resources/dataset/<MODEL>/corpus/`.

### Can GROBID be trained for non-English languages (e.g., Arabic)?

([#828](https://github.com/kermitt2/grobid/issues/828))

Yes. GROBID's PDF processing is language-independent. However, training is iterative: start with segmentation, then header, fulltext, and references. You may need to expand the language-specific lexicon.

### Can I use GPU for training?

([#964](https://github.com/kermitt2/grobid/issues/964))

Yes, for deep learning models. Configure the model engine to `delft` with architecture `BidLSTM_CRF_FEATURES`. GPU training is ~3x faster but may show ~2 F1-score points lower accuracy than CRF in some cases.
