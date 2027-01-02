<h1>End-to-end evaluation</h1>

Individual models can be evaluated as explained in [Training the different models of Grobid](Training-the-models-of-Grobid.md).

For an end-to-end evaluation, covering the whole extraction process from the parsing of PDF to the end result of the cascading of several sequence labelling models, GROBID includes two possible evaluation progresses:

* against JATS-encoded (NLM) articles, such as [PubMed Central](http://www.ncbi.nlm.nih.gov/pmc), [bioRxiv](https://www.biorxiv.org), [PLOS](https://plos.org/ ) or [eLife](https://elifesciences.org/ ). For example, PubMed Central provides both PDF and fulltext XML files in the [NLM](http://www.ncbi.nlm.nih.gov/pmc/pmcdoc/tagging-guidelines/article/style.html) format. Keeping in mind some limits described below, it is possible to estimate the ability of Grobid to extract and normalize the content of the PDF documents for matching the quality of the NLM file. bioRxiv is used in Grobid to evaluate more precisely performance on preprint articles.

* against TEI documents produced by [Pub2TEI](https://github.com/kermitt2/Pub2TEI). Pub2TEI is a set of XSLT that permit to transform various _native_ XML publishers (including Elsevier, Wiley, Springer, etc. XML formats) into a common TEI format. This TEI format can be used as ground-truth structure information for evaluating GROBID output, keeping in mind some limits described below.

For actual benchmarks, see the [Benchmarking page](benchmarks/Benchmarking.md). We describe below the datasets and how to run the benchmarks.

## Datasets

The corpus used for the end-to-end evaluation of Grobid are all available in a single Hugging Face dataset: [https://huggingface.co/datasets/sciencialab/grobid-evaluation](https://huggingface.co/datasets/sciencialab/grobid-evaluation) (DOI: [10.57967/hf/9553](https://doi.org/10.57967/hf/9553)), apart from the arXiv corpus, [the LLaMore corpus](#references-in-the-footnotes-the-llamore-corpus) and [the elifepathways corpora](#the-elifepathways-corpora-open-research-europe-scielo-preprints-scielo-brazil), which are read from their own datasets. Some of these datasets have been further annotated to make the evaluation of certain sub-structures possible (in particular code and data availability sections & funding sections).

*Previously, these datasets were archived on Zenodo at [https://zenodo.org/record/7708580](https://zenodo.org/record/7708580). The Hugging Face repository is now the canonical source.*

These resources are originally published under CC-BY license. Our additional annotations are similarly under CC-BY. We thank NIH, bioRxiv, PLOS and eLife for making these resources Open Access and reusable.

### PubMedCentral gold-standard data

Since ages, we are evaluating GROBID using the `PMC_sample_1943` dataset compiled by Alexandru Constantin. The dataset is available at this [url](https://huggingface.co/datasets/sciencialab/grobid-evaluation) (around 1.5GB in size). The sample dataset contains 1943 articles from 1943 different journals corresponding to the latest publications from a 2011 snapshot.

Any similar PubMed Central set of articles could normally be used, as long they follow the same directory structure: one directory per article containing at least the corresponding PDF file and the reference NLM file.

We suppose in the following that the archive is decompressed under `PATH_TO_PMC/PMC_sample_1943/`.

#### Author–affiliation linking corrections

Manual/curation changes to the author→affiliation links (see [Author–affiliation linking in the gold data](#authoraffiliation-linking-in-the-gold-data)). For `PMC_sample_1943`: **965 authors across 282 files** were auto-linked from a single affiliation, **3 files** completed by forced bijection, and **37** id-less affiliations were given ids for hand-linking; **20** collaboration/consortium contributors were marked and excluded. Two files remain unrecoverable and stay unlinked (out of scope): `Cases_J_2010_Mar_9_3_76` (one author with no affiliation in the JATS *or* the PDF) and `Cryst_Growth_Des_2011_Jun_1_11(6)_2107-2111` (13 authors — the PDF lists the affiliations but prints no author superscripts).

#### Statement-section annotations (author contributions & competing interests)

This dataset is not covered, and kept out because JATS XML too messy. See [Statement sections](#statement-sections-author-contributions-and-competing-interests).

### The bioRxiv gold-standard data

For evaluation on preprint articles, we are using the balanced bioRxiv 10k dataset originally compiled with care and published by Daniel Ecer ([eLife](https://elifesciences.org)), available on [Hugging Face](https://huggingface.co/datasets/sciencialab/grobid-evaluation). More precisely we publish benchmarks using the test subset of 2000 articles. The zip archive is similar in structure to the above PMC sample 1943 dataset and further documented below.

#### Author–affiliation linking corrections

For `biorxiv-10k-test-2000`: **643 authors across 203 files** were auto-linked from a single affiliation, **9** id-less affiliations were given ids for hand-linking, and **39** collaboration contributors were marked and excluded; individual files were repaired by hand (e.g. a dangling `rid` in `050567v1`, and `244319v1` where the affiliation text itself names the author). Eight files remain unlinked (out of scope), mostly source gaps where the JATS dropped the author superscripts (e.g. `338731v1`) or the superscript points to an affiliation not printed in the document.

#### Statement-section annotations (author contributions & competing interests)

To let the evaluation distinguish these statement types, `sec-type` was added to the relevant `<sec>` elements (reference-annotation only — no PDF or document text touched): `sec-type="contribution"` on ~489 author-contribution sections and `sec-type="conflict"` on ~215 competing-interest sections, across 722 files. **Both are scored for bioRxiv** (no fields removed): these edits create the gold matched by `//sec[@sec-type="contribution"]` and `//sec[@sec-type="conflict"]`. See [Statement sections](#statement-sections-author-contributions-and-competing-interests).

### The PLOS 1000 dataset

This is a set of 1000 PLOS articles, called `PLOS_1000` and available on [Hugging Face](https://huggingface.co/datasets/sciencialab/grobid-evaluation), randomly selected from the full [PLOS Open Access collection](https://allof.plos.org/allofplos.zip). Again, for each article, the published PDF is available with the corresponding publisher JATS XML file, around 1.3GB total size.

#### Author–affiliation linking corrections

For `PLOS_1000`: PLOS encodes explicit `<xref>` affiliation links, so almost no completion was needed — **6** authors were linked under the single-real-affiliation pattern (the academic-editor affiliation excluded) plus one single-affiliation case, and **43** collaboration contributors were marked and excluded. No files remain to complete.

#### Statement-section annotations (author contributions & competing interests)

PLOS overloads `fn-type="con"` for both contributions and conflicts, so author-contribution footnotes were given `type="contribution"` (~176 across 183 files; a few `id="contrib…"` / `id="ack…"` footnotes were also typed) to disambiguate. **Only conflicts are scored for PLOS**: `contribution_stmt` is removed (contributions are attributes in the author list), while conflicts already match `//fn[@fn-type="conflict"]`. See [Statement sections](#statement-sections-author-contributions-and-competing-interests).

### eLife 984 dataset

The `eLife_984` dataset is a set of 984 articles from eLife, available on [Hugging Face](https://huggingface.co/datasets/sciencialab/grobid-evaluation), randomly selected from their [open collection available on GitHub](https://github.com/elifesciences/elife-article-xml). Every articles come with the published PDF, the publisher JATS XML file and the eLife public HTML file (as bonus, not used), all in their latest version, around 4.5G total.

#### Author–affiliation linking corrections

For `eLife_984`: eLife already encodes explicit affiliation links, so no single-affiliation completion was required. The apparent gaps were **collaboration consortiums** — e.g. 28721's "Swiss HIV Cohort Study" and 72779's "Barwon Infant Study Investigator team", whose nested member rolls were mis-read as unlinked authors — now flagged `specific-use="collaboration"` and excluded (**12** contributors), together with editorial and peer-review affiliations from `<sub-article>` and editorial-board contrib-groups. **8** id-less affiliations were given ids. No author→affiliation completion remains.

#### Statement-section annotations (author contributions & competing interests)

Competing-interest footnotes are ignored for the time being (authors contributions are not standalone text elements) — pending revisit. See [Statement sections](#statement-sections-author-contributions-and-competing-interests).

### arXiv authors and affiliations

The `COMET_arxiv_1091` dataset evaluates the authors and their affiliations only (the authors alone for the [light flavors](#flavors), which do not extract affiliations). It is the test split of [cometadata/arxiv-author-affiliations](https://huggingface.co/datasets/cometadata/arxiv-author-affiliations) (CC0): arXiv preprints of all fields and periods, whose authors and affiliations were annotated manually. The 1,091 articles of the split that have a PDF are kept. The train split is not used for evaluation: part of it is in the training data of the header name model.

The gold data is not JATS but one JSON record per article, `<article>.gold.json` next to `<article>.pdf`:

```json
{"arxiv_id": "arXiv:0704.1459", "authors": [{"name": "Valentin Ferenczi", "affiliations": ["Institut de Mathématiques de Jussieu, Université Pierre et Marie Curie–Paris 6, ..."]}], ...}
```

`jatsEval -Prun=1` processes the PDFs, but does not score this gold data: `.github/scripts/evaluation/score_arxiv.py` does, see [Authors and affiliations of the arXiv corpus](#authors-and-affiliations-of-the-arxiv-corpus). The arXiv PDFs are not ours to redistribute, so this corpus is in a separate, private Hugging Face dataset, `sciencialab/pdfs-arxiv-author-affiliations`.

### The elifepathways corpora (Open Research Europe, SciELO Preprints, SciELO Brazil)

Three more JATS corpora are read directly from the public datasets published by [elifepathways](https://huggingface.co/elifepathways), and are not copied into `sciencialab/grobid-evaluation`:

| corpus | dataset | release | articles |
| --- | --- | --- | ---: |
| `ORE_94` | [elifepathways/sciencebeam-dataset-ore](https://huggingface.co/datasets/elifepathways/sciencebeam-dataset-ore) | v2.0.0 | 94 |
| `SciELO-preprints_209` | [elifepathways/sciencebeam-dataset-scielo-preprints](https://huggingface.co/datasets/elifepathways/sciencebeam-dataset-scielo-preprints) | v3.0.0 | 209 |
| `SciELO-BR_133` | [elifepathways/sciencebeam-dataset-scielo-br](https://huggingface.co/datasets/elifepathways/sciencebeam-dataset-scielo-br) | v4.0.0 | 133 |

* Only the `test` split is used: the dataset holds it out as a benchmark. The train and validation splits are left out.
* Each dataset stores one parquet row per article, holding the PDF and its JATS. `.github/scripts/evaluation/fetch_dataset.py` writes them into the [directory structure](#directory-structure) below. Use `<id>/<id>.pdf` and `<id>/<id>.xml`; characters other than letters, digits, `.`, `_` and `-` in the id become `_`. The release is pinned in the script (`PARQUET_CORPORA`), so that scores stay comparable when the datasets are updated.
* The gold is the `xml` column. It holds the JATS as corrected by the publishers of the dataset (the publisher's original is in `xml_upstream`).
* The SciELO Preprints are mostly in Portuguese and Spanish. Their gold abstracts start with their heading (`Resumo`, `Resumen`), which, unlike `Abstract`, is not stripped from the gold. This keeps their strict abstract scores low.
* Some SciELO Brazil articles carry a translation of the main article, as `<sub-article article-type="translation">`. Their PDF holds only the main article, so `fetch_dataset.py` removes the translations from the gold: otherwise their sections, paragraphs and figures would count as text that GROBID missed. Release v4.0.0 removed the articles whose PDF was the translation rather than the main article.
* The Open Research Europe PDFs include their reviewer reports, which the JATS carries as `<sub-article article-type="reviewer-report">`: their references are part of the gold.
* The corpus names avoid `elife`, `pmc`, `plos` and `biorxiv`, which select [scoring rules](#statement-sections-author-contributions-and-competing-interests) meant for the other corpora.
* The elifepathways dataset `sciencebeam-dataset-biorxiv` is left out, because `biorxiv-10k-test-2000` already covers bioRxiv.

The articles are published by their authors under CC BY 4.0. To credit one, give its authors, title, DOI and licence. The `attributions.csv` of each dataset lists them.

## Getting publisher gold-standard data

Some publishers release publications in XML format complementary to PDF in Open Access, allowing text mining (see for instance the dedicated subset of PMC publications). On contractual basis, it is possible to acquire native XML from mainstream publishers. Unfortunately, each publisher uses a different XML schema and covering all these formats would be a very time-consuming work. To ease the processing of these XML documents, the project [Pub2TEI](https://github.com/kermitt2/Pub2TEI) permits to transform the native XML formats of a dozen mainstream publishers into a common TEI format which is the same as the output of GROBID.

See [Pub2TEI](https://github.com/kermitt2/Pub2TEI) for converting native publisher XML into usable TEI.

## Directory structure

For running the evaluation, the tool assumes that the files are organised in a set of directory in the following way:

* a root directory containing one sub-directory per article

* each article sub-directory containing at least the PDF version and a gold XML structured version of the article (in NLM format for PubMedCentral evaluation or in TEI format for the Pub2TEI-based evaluation). See the diagram below - the name of the sub-directory and the files is free.

* extension for files generated with [Pub2TEI](https://github.com/kermitt2/Pub2TEI) is `.pub2tei.tei.xml`. Extension for NLM files is `.nxml` (PMC) or `.xml` (bioRxiv). GROBID will generate additional TEI files with extension `.fulltext.tei.xml`.

```
├── article1
│   ├── article1.pdf
│   └── article1.pub2tei.tei.xml
│   └── article1.nxml
│
└── articles2
│   ├── article2.pdf
│   └── article2.pub2tei.tei.xml
│   └── article2.nxml
...
```

## Warning on JATS/NLM format

JATS/NLM is a very loose XML format, in the sense that there are multiple ways to encode the same information. As a consequence, there are a variety of JATS flavors depending on the publisher and it is not possible to guarantee that any JATS files will be supported as gold standard dataset by the `jatsEval` process. PMC and bioRxiv JATS articles are supported, but for a larger variety of JATS files it is recommended to convert them first into TEI with [Pub2TEI](https://github.com/kermitt2/Pub2TEI) and use the `teiEval` process. [Pub2TEI](https://github.com/kermitt2/Pub2TEI) supports all the JATS/NLM variants we are aware of, and convert them into a constrained and unambiguous single TEI format without information loss.

## Configuration for evaluation

The evaluation tasks (`jatsEval`/`teiEval`) load the default `grobid-home/config/grobid.yaml`. For results comparable to the published [benchmarks](benchmarks/Benchmarking.md), that configuration must be set up as follows:

* **Consolidation via biblio-glutton** — bibliographical reference matching must use a running [biblio-glutton](https://github.com/kermitt2/biblio-glutton) service, not the default CrossRef REST API. In `grobid.yaml`, set `consolidation.service: "glutton"` and point `consolidation.glutton.url` at your glutton instance. See [Consolidation](Consolidation.md).

* **Deep Learning (DeLFT) models** — the models for which Deep Learning significantly outperforms CRF must use `engine: "delft"`: `citation`, `affiliation-address`, `reference-segmenter`, `header` and `funding-acknowledgement`. See [Deep Learning models](Deep-Learning-models.md).

A ready-made preset with both already configured is shipped as `grobid-home/config/grobid-evaluation.yaml` — copy it over `grobid.yaml` (adjusting the glutton URL) as the simplest way to satisfy the requirements.

### Pre-flight configuration check

Because a misconfigured `grobid.yaml` silently produces degraded results over a run that can take hours, a pre-flight check is provided:

```bash
> ./gradlew checkEvalConfig
```

It verifies that consolidation is set to biblio-glutton **and** that the glutton URL actually answers, and that the five models above resolve to the DeLFT engine. It prints an itemized report and exits non-zero if anything is wrong.

If you intentionally want to benchmark a non-standard configuration (for example CRF instead of DeLFT for a given model, or without glutton), run the check in **warn mode** — it still reports what differs from the recommended setup but exits 0:

```bash
> ./gradlew checkEvalConfig -PcheckMode=warn
```

For an evaluation [without consolidation](#without-consolidation), biblio-glutton is not needed: skip its check with `-PcheckConsolidation=false` (the DeLFT models are still checked).

```bash
> ./gradlew checkEvalConfig -PcheckConsolidation=false
```

The [multi-dataset runner script](#multi-dataset-runner-script) `grobid-home/scripts/run_evaluation.sh` runs this check automatically before starting and aborts if it fails (unless invoked with `--warn` or `--skip-checks`).

## Running and evaluating

### JATS encoded corpus, e.g. PubMed Central, bioRxiv, PLOS, eLife

Under ```grobid/```, the following command line is used to run and evaluate Grobid on the dataset:
```bash
> ./gradlew jatsEval -Pp2t=ABS_PATH_TO_JATS_DATASET/DATASET -Prun=1
```

Replace the absolute path and directory dataset name by the selected dataset for end-to-end evaluation, for example `PMC_sample_1943`, `biorxiv-10k-test-2000`, `PLOS_1000` or `eLife_984` (see above for downloading these datasets).

The parameters `run` indicates if GROBID has to be executed on all the PDF of the data set. The resulting TEI file will be added in each article subdirectory. If you only want to run the evaluation without re-executing Grobid on the PDF, set the parameter to 0:
```bash
> ./gradlew jatsEval -Pp2t=ABS_PATH_TO_JATS_DATASET/DATASET -Prun=0
```
It is also possible to set a ratio of evaluation data to be used expressed as a number between 0 and 1 introduced by the parameter `fileRatio`. For instance, if you want to evaluate Grobid against only 10% of the PubMedCentral files, use:
```bash
> ./gradlew jatsEval -Pp2t=ABS_PATH_TO_JATS_DATASET/DATASET -Prun=0 -PfileRatio=0.1
```

#### Without consolidation

The PDFs are processed with header consolidation (`consolidateHeader=1`), citations and funders being never consolidated. To evaluate the models alone, without any call to a consolidation service, set the parameter `consolidateHeader` to `0` (it accepts the values `0` to `3` of the `consolidateHeader` parameter of the service, and only matters with `-Prun=1`):
```bash
> ./gradlew jatsEval -Pp2t=ABS_PATH_TO_JATS_DATASET/DATASET -Prun=1 -PconsolidateHeader=0
```
The header scores are then lower than with consolidation, most visibly on the fields consolidation completes or corrects (authors, title): they are not comparable with the published benchmarks.

### Pub2TEI-based

Under ```grobid/```, the following command line is used to run and evaluate Grobid on the dataset:
```bash
> ./gradlew teiEval -Pp2t=ABS_PATH_TO_TEI/ -Prun=1
```
The parameters `run` indicates if GROBID has to be executed on all the PDF of the data set. The resulting GROBID TEI file will be added in each article subdirectory. If you only want to run the evaluation without re-executing Grobid on the PDF, set the parameter to 0:
```bash
> ./gradlew teiEval -Pp2t=ABS_PATH_TO_TEI/ -Prun=0
```
It is also possible to set a ratio of evaluation data to be used expressed as a number between 0 and 1 introduced by the parameter `fileRatio`. For instance, if you want to evaluate Grobid against only 10% of the Pub2TEI-produced files, use:
```bash
> ./gradlew teiEval -Pp2t=ABS_PATH_TO_TEI/ -Prun=0 -PfileRatio=0.1
```

### Authors and affiliations of the arXiv corpus

The PDFs of `COMET_arxiv_1091` are processed with `jatsEval`, as above (it finds no JATS gold file and scores nothing), with the raw text of each affiliation in the TEI (`-PincludeRawAffiliations=1`), and the TEI is then scored with `.github/scripts/evaluation/score_arxiv.py`, which needs `numpy`, `scipy`, `rapidfuzz` and `pyyaml`:

```bash
> ./gradlew jatsEval -Pp2t=ABS_PATH_TO/COMET_arxiv_1091 -Prun=1 -PconsolidateHeader=0 -PincludeRawAffiliations=1
> python .github/scripts/evaluation/score_arxiv.py --data ABS_PATH_TO/COMET_arxiv_1091 --output report-COMET_arxiv_1091.md --json arxiv-eval.json
```

The scorer is the one of ScienciaLAB/grobid-affiliation-evaluation, copied under `.github/scripts/evaluation/arxiv/` (see its README). The authors of an article are matched one to one with the gold authors on their normalised full name (all the forenames in full, the surname and its suffix such as "Jr"; honorifics and notes in parentheses left out, the parts compared in any order and the initials with or without spaces), exactly (_strict_) or with a similarity of at least 0.95 (_fuzzy_), and three scores are reported per matching:

* `author`: the authors found;
* `affiliations`: the affiliations of the matched authors, matched the same way (the affiliations of the authors not matched being false positives or false negatives) on their raw text (`note[@type="raw_affiliation"]`) without the leading marker, as printed in the PDF like the gold;
* `combined`: the authors found with all their affiliations.

The affiliations are not scored on their structured fields (`orgName`, `address`): rebuilt into one string, their parts come in a fixed order (department, institution, laboratory, then the address) instead of the printed one, and a second institution or laboratory is lost, so that a correct affiliation would count as both missed and wrong. A TEI with an author affiliation without its raw text stops the scoring. Scores of the arXiv affiliations before this change (structured fields) are about 20 points lower and not comparable. The forenames after the first were also reduced to an initial before, and names written in another order or form ("Sun Wenxiang", "Abramowicz, M.A.", "Dr. Marco Baldan", "RY Chiao") did not match, which made about 5% of the correct authors fail to match.

### References in the footnotes: the LLaMore corpus

`LLaMore_5` evaluates the flavor `article/footnotes-refs`: five law and humanities articles whose references are in the footnotes, annotated for [LLaMore](https://github.com/mpilhlt/llamore). It is the corpus of the Hugging Face Space [sciencialab/grobid-footnote-eval](https://huggingface.co/spaces/sciencialab/grobid-footnote-eval): the gold is in the repository of the Space, and the PDFs, which cannot be redistributed, in the private dataset `Llamore/first_love`. `HF_TOKEN` must hold a token that can read this dataset.

The PDFs are processed with `jatsEval` (it finds no JATS gold file and scores nothing), with the raw text of each reference in the TEI (`-PincludeRawCitations=1`), and the TEI is then scored with `.github/scripts/evaluation/score_footnotes.py`, which needs `llamore`, `lxml`, `numpy`, `scipy` and `rapidfuzz`:

```bash
> python .github/scripts/evaluation/fetch_dataset.py --dataset LLaMore_5 --output ABS_PATH_TO
> ./gradlew jatsEval -Pp2t=ABS_PATH_TO/LLaMore_5 -Prun=1 -PconsolidateHeader=0 -PincludeRawCitations=1 -Pflavor=article/footnotes-refs
> python .github/scripts/evaluation/score_footnotes.py --data ABS_PATH_TO/LLaMore_5 --output report-LLaMore_5.md --json footnotes-eval.json
```

The scorer is the one of the Space, copied under `.github/scripts/evaluation/footnotes/` and changed to compare the values of the gold and of GROBID in the same notation: its README lists the changes, which make the scores not comparable with those of the Space. The report gives:

* `footnote`: the footnotes found, matched on their number and raw text;
* `reference`: the references found within the matched footnotes;
* the fields of all the references, and, in a second table, those of the matched references only. A cited page, which GROBID writes as the pages of the reference, counts as `cited_range`;
* the references of the bibliography that ends one of the articles, in a section of their own: they are left out of the scores above.

With five articles, one article changes the scores a lot: the report also gives the footnotes and the references found in each of them.

An article without TEI counts as an article where GROBID found no author. The report has the layout of the `jatsEval` reports, and `--json` writes the matches of every article. `--authors-only` scores the authors alone and leaves the affiliations out of the report: the workflow passes it for the `article/light` and `article/light-ref` flavors, which do not extract affiliations.

### Multi-dataset runner script

The Gradle tasks above evaluate one dataset at a time. To benchmark GROBID over several gold corpora in one go (e.g. `PMC_sample_1943`, `biorxiv-10k-test-2000`, `PLOS_1000` and `eLife_984` together), use the wrapper script `grobid-home/scripts/run_evaluation.sh`.

It expects a single root folder containing one sub-directory per dataset, iterates (non-recursively) over the matching sub-directories, and runs `jatsEval` on each:

```
grobid-eval-datasets/            <- the root folder passed with -d
├── PMC_sample_1943/
├── biorxiv-10k-test-2000/
├── PLOS_1000/
└── eLife_984/
```

Before running anything, the script performs the [pre-flight configuration check](#pre-flight-configuration-check) and aborts if `grobid.yaml` is not correctly configured for evaluation.

For each dataset, it writes two files into the output directory (`-o`, default: current directory), named after the dataset and the report suffix (`-s`):

* `report-<dataset>-<suffix>.txt` — the captured Gradle console output of the run.
* `report-<dataset>-<suffix>.md` — the Markdown benchmark report produced by `jatsEval` (moved from `grobid-home/tmp/report.md`).

Typical invocations:

```bash
# run every dataset under the root, executing GROBID on the PDFs, with the pre-flight check
> sh grobid-home/scripts/run_evaluation.sh -d ABS_PATH_TO/grobid-eval-datasets -s master -r 1

# only re-evaluate existing TEI (do not re-run GROBID) on 10% of the files, writing reports to ./reports
> sh grobid-home/scripts/run_evaluation.sh -d ABS_PATH_TO/grobid-eval-datasets -r 0 -f 0.1 -o ./reports

# restrict to a subset of datasets with a glob pattern
> sh grobid-home/scripts/run_evaluation.sh -d ABS_PATH_TO/grobid-eval-datasets -p 'PLOS_*'

# report config issues but run anyway (e.g. benchmarking a variant configuration)
> sh grobid-home/scripts/run_evaluation.sh -d ABS_PATH_TO/grobid-eval-datasets --warn

# skip the pre-flight check entirely
> sh grobid-home/scripts/run_evaluation.sh -d ABS_PATH_TO/grobid-eval-datasets --skip-checks

# print the commands without executing them
> sh grobid-home/scripts/run_evaluation.sh -d ABS_PATH_TO/grobid-eval-datasets --dry-run
```

Options (run with `-h` for the full list):

| Option | Meaning | Default |
|---|---|---|
| `-d EVAL_ROOT` | Root folder containing one sub-directory per dataset (**required**) | — |
| `-s REPORT_SUFFIX` | Suffix appended to the report file names | `master` |
| `-r RUN` | Run GROBID on the PDFs (`1`) or only evaluate existing TEI (`0`) | `1` |
| `-f FILERATIO` | Ratio of files to evaluate, `0.0`–`1.0` | `1` |
| `-l FLAVOR` | Optional `flavor` passed to Gradle (see below) | empty |
| `-g GRADLEW_PATH` | Path to the `gradlew` executable | `./gradlew` |
| `-j JAVA_NATIVE_LIB` | Path to the LMDB native library (sets `JAVA_TOOL_OPTIONS`) | unset |
| `-o OUT_DIR` | Directory where the per-dataset reports are written | current dir |
| `-p PATTERN` | Glob pattern selecting the dataset sub-directories | `*` |
| `-k` / `--skip-checks` | Skip the pre-flight config check (or `SKIP_CHECKS=1`) | off |
| `-w` / `--warn` | Report config problems but run anyway | off |
| `-n` / `--dry-run` | Print the commands without executing them | off |

The script exits non-zero if any single dataset evaluation fails, but continues with the remaining datasets so a run over several corpora is not aborted by one failure.

### Flavors

A model flavor evaluates a different document shape from the full model, so it evaluates a different set of fields. Which fields each flavor scores is declared in `EvaluationFieldSelection` (`grobid-trainer/.../evaluation/utilities/`), naming entries of the field catalogue held by `FieldSpecification`:

| Flavor (`-l` / `-Pflavor`) | header | full text | citations |
|---|---|---|---|
| *(none — the full model)* | `title`, `authors`, `first_author`, `affiliation_linked`, `abstract`, `keywords`, `doi` | all structures | all fields |
| `article/light` | `title`, `authors`, `first_author` | *not evaluated* | *not evaluated* |
| `article/light-ref` | `title`, `authors`, `first_author` | *not evaluated* | all fields |
| `article/footnotes-refs` | as the full model | all structures | all fields |

The corpus of `article/footnotes-refs` is scored differently, see [the LLaMore corpus](#references-in-the-footnotes-the-llamore-corpus).

The remaining flavors (`blank`, `sdo/3gpp`, `sdo/ietf`) are **not supported** by the end-to-end evaluation — there is no JATS/TEI gold corpus of that document shape — and are rejected with an explicit error rather than silently producing an empty report.

To evaluate a field that is in the catalogue but currently selected by no flavor (for instance `publisher` on citations, or the flat `affiliations` header field), add its name to the relevant list in `EvaluationFieldSelection`; there is no need to touch `FieldSpecification`.

### On GitHub Actions

The workflow `.github/workflows/evaluation.yml` (_End-to-end evaluation_) runs the evaluation of a branch or of a pull request on GitHub-hosted runners, over the full gold corpora, and reports the scores next to those of the default branch. It can be started in two ways:

* manually, from the _Actions_ tab (_Run workflow_) or with `gh workflow run evaluation.yml --ref my-branch -f profile=delft`, on any branch,

* on a pull request, by adding the label `evaluation:crf` or `evaluation:delft`. The run is [without consolidation](#consolidation-and-biblio-glutton) unless the pull request also has the label `evaluation:glutton`. Once the pull request has one of these two labels, each push evaluates it again, with the same labels, except the pushes to a draft pull request (marking it ready for review evaluates it) and the pushes that change nothing but the documentation (`doc/` and the `.md` files) since the latest commit evaluated. The runs of a pull request do not overlap: a new run waits for the one going to finish, and replaces the run already waiting, so that the latest commit is always evaluated. Label the pull request with the corpora to evaluate (see below) to keep these runs short.

On a pull request, the corpora are selected with labels too:

| Label | Corpus |
|---|---|
| `corpus:all` | all of them, except `LLaMore_5`; `LLaMore_5` alone for the flavor `article/footnotes-refs` |
| `corpus:pubmed` | `PMC_sample_1943` |
| `corpus:biorxiv` | `biorxiv-10k-test-2000` |
| `corpus:plos` | `PLOS_1000` |
| `corpus:elife` | `eLife_984` |
| `corpus:arxiv` | `COMET_arxiv_1091` |
| `corpus:ore` <!-- codespell:ignore ore --> | `ORE_94` |
| `corpus:scielo-preprints` | `SciELO-preprints_209` |
| `corpus:scielo-br` | `SciELO-BR_133` |
| `corpus:llamore` | `LLaMore_5` |

Adding `evaluation:crf` or `evaluation:delft` evaluates the corpora labelled on the pull request, or those of `corpus:all` if none is. Adding a `corpus:*` label to a pull request that already has one of these two labels evaluates that corpus alone, with the profile of that label (the pull request must then have only one of them). A `corpus:*` label added before them starts nothing: it only selects the corpora of the next run. The label `evaluation:glutton` works the same way: added to a pull request that has `evaluation:crf` or `evaluation:delft`, it evaluates the labelled corpora again with biblio-glutton; added before, it only switches the next runs to biblio-glutton.

The [flavors](#flavors) are selected the same way, with the labels `flavor:article/light`, `flavor:article/light-ref` and `flavor:article/footnotes-refs`. Each flavor label evaluates its flavor over the labelled corpora, with its own report, comment and baseline; a pull request with several of these labels evaluates these flavors in the same run. Without a flavor label, the full models are evaluated. Adding a `flavor:*` label to a pull request that has `evaluation:crf` or `evaluation:delft` evaluates that flavor alone; added before, it only selects the flavors of the next runs.

The arXiv corpus is in a private Hugging Face dataset, read with the repository secret `HF_TOKEN_COMET`, a Hugging Face token that can read `sciencialab/pdfs-arxiv-author-affiliations`. Pull requests from forks get no secret: their runs leave arXiv out of `corpus:all` (with a notice), and fail at once with `corpus:arxiv`. The PDFs of the LLaMore corpus are in the private dataset `Llamore/first_love`, read with the secret `HF_TOKEN_LLAMORE`; a run from a fork fails at once if it selects this corpus. As the artifacts of a run are public, this corpus is scored by its `predict` job, always a single one, and only the report is uploaded, not the TEI.

Two profiles are available:

| Profile | Configuration | Comparable to the published benchmarks |
|---|---|---|
| `crf` | the default `grobid.yaml`, every model with the engine it ships with | no |
| `delft` | the `grobid-evaluation.yaml` preset (see [Configuration for evaluation](#configuration-for-evaluation)), the Deep Learning models running on CPU | only with biblio-glutton |

A manual run can also be restricted to one corpus, select a [flavor](#flavors), consolidate with biblio-glutton, at the [instance it is given](#consolidation-and-biblio-glutton), and set the number of parallel jobs per corpus.

The runners have 4 CPU, no GPU, and stop a job after 6 hours, so each corpus is cut into shards:

1. `predict` — one job per shard downloads its articles from the [Hugging Face dataset](https://huggingface.co/datasets/sciencialab/grobid-evaluation) (`sciencialab/pdfs-arxiv-author-affiliations` for arXiv, the Space and the private dataset of [the LLaMore corpus](#references-in-the-footnotes-the-llamore-corpus), the [elifepathways datasets](#the-elifepathways-corpora-open-research-europe-scielo-preprints-scielo-brazil) for their three corpora), runs the [pre-flight configuration check](#pre-flight-configuration-check) and processes the PDFs. The shards of a corpus are disjoint and the same on every run.

2. `score` — one job per corpus gathers the TEI and the gold data of all its shards and runs `jatsEval` with `-Prun=0` (`score_arxiv.py` for arXiv; LLaMore is already scored, by `score_footnotes.py` in its `predict` job), so the report is computed over the whole corpus exactly as by a local run. A corpus is not scored if one of its shards failed.

3. `report` — the reports are compared with those of the latest successful run of the workflow on the default branch with the same profile, flavor and consolidation (named by its artifact, and checked against the overview inside it). The scores are written to the run summary and, for a pull request, posted as a comment. A comment holds at most 65,536 characters: when the scores are longer, they are posted as several comments (numbered in their title), each holding whole corpora, and a corpus whose full report alone exceeds a comment keeps only its table there. For each corpus, a table gives the micro-average F1 of the header, citation and fulltext per matching (for arXiv, the F1 of the authors, of the affiliations and of the authors with all their affiliations; the authors only for the light flavors; for LLaMore, the F1 of the footnotes, of the references and of their fields), followed by the full report, collapsed, laid out as in the [benchmark pages](benchmarks/Benchmarking.md) (field-level precision, recall, F1 and support per section and matching, then the instance-level results and the citation contexts). Each score that moved is followed by its delta against the baseline, in brackets. The reports are also kept as the artifact `evaluation-reports-<profile>` (`evaluation-reports-<profile>-<flavor>` for a flavor, with `/` replaced by `_`) for 90 days: this artifact is the baseline of the later runs, so **run the workflow on the default branch to set or refresh the baseline**, with the same profile, flavor and consolidation. Without a baseline, the scores are reported without deltas.

#### Consolidation and biblio-glutton

By default, the PDFs are processed without consolidation (`-PconsolidateHeader=0`) and biblio-glutton is neither needed nor checked: a run does not depend on any external service, but its header scores are lower and not comparable with the published benchmarks (see [Without consolidation](#without-consolidation)).

With the label `evaluation:glutton` (or the `consolidation` input set to `glutton`), the header is consolidated with biblio-glutton, which must then be reachable from the runners: the run stops at the pre-flight check otherwise. The instance is, in this order:

1. the one of the `glutton_url` input of a manual run, which is only accepted with the `consolidation` input set to `glutton`,
2. the one of the repository variable `GROBID_EVAL_GLUTTON_URL`, which is also how the runs of a pull request get another instance,
3. the one set in `grobid-evaluation.yaml`.

```bash
> gh workflow run evaluation.yml --ref my-branch -f profile=delft -f consolidation=glutton -f glutton_url=https://sciencialab-biblio-glutton.hf.space
```

The address is the base URL of the instance (`http://host:port` or `https://host`, with or without a trailing slash), and is written in the overview of the report. The reports of such a run are kept as the artifact `evaluation-reports-<profile>-glutton`, so it is only ever compared with a baseline run with biblio-glutton as well, whatever the instance of each: compare runs made with the same one.

The scripts used by the workflow are under `.github/scripts/evaluation/`. `fetch_dataset.py` can also be used to get a corpus locally, and `compare_reports.py` to compare the reports of two local runs (the `report-*.md` files being matched by name between the two directories):

```bash
> python .github/scripts/evaluation/fetch_dataset.py --dataset PLOS_1000 --output ABS_PATH_TO/grobid-eval-datasets
> python .github/scripts/evaluation/fetch_dataset.py --dataset SciELO-preprints_209 --output ABS_PATH_TO/grobid-eval-datasets
> python .github/scripts/evaluation/compare_reports.py --reports ./reports --baseline ./reports-master
```

## Evaluation results

The evaluation provides precision, recall and F1-score for the different fields in the header and bibliographical references. In addition, the scores are also computed at *instance* level, which means at the level of a complete header or complete citation.

An experimental evaluation for the structures of the full text body is also proposed. This is not reliable in the current state, because most of the annotations of the full texts in PubMed Central are not uniform. For instance, the numbering of the section header is sometime included in the section header annotation, sometime not. The PubMed Central annotations will need to be standardized as a pre-process for a meaningful evaluation, which is a task planned in the next releases.

## Matching techniques


The evaluation covers four different string matching techniques for textual fields, based on the existing evaluation approaches observed in the literature:

* __strict__, i.e. exact match,

* __soft__ corresponding to matching ignoring punctuations, character case and space character mismatches,

* __relative Levenshtein distance__ relative to the max length of two strings

* [__Ratcliff/Obershelp similarity__](http://xlinux.nist.gov/dads/HTML/ratcliffObershelp.html)

These matching variants only apply to textual fields, not numerical and dates fields (such as volume, issue, dates, pages).

The header `doi` is compared as an identifier: both values are lower-cased and stripped of a `doi:` prefix, then matched exactly.



## Limits

### Non structured information in XML "gold" data

A relatively important number of citations in the NLM files (and other native publisher XML) are encoded only as raw string, for example in the first file of the set `AAPS_J_2011_Mar_9_13(2)_230-239/12248_2011_Article_9260.nxml`:

```xml
	  ...
      <ref id="CR9">
        <label>9.</label>
        <mixed-citation publication-type="other">Pira&#xF1;a and PCluster: a modeling environment and cluster infrastructure for NONMEM. Keizer RJ, van Benten M, Beijnen JH, Schellens JH, Huitema AD. Comput Methods Programs Biomed. 2011;101(1):72&#x2013;9.</mixed-citation>
      </ref>
      <ref id="CR10">
        <label>10.</label>
        <mixed-citation publication-type="other">Holford, N. VPC, the visual predictive check&#x2014;superiority to standard diagnostic (Rorschach) plots. In: PAGE 2005. 2005.</mixed-citation>
      </ref>
	  ...
```
(this file contains for instance 3 non-encoded citations out of 18)

As a consequence, the fields extracted by GROBID will not match any reference 'expected' values and will all be considered as false positive. The scores for the citation structures are thus lower than the actual performance of the system.

### Non encoded information in XML "gold" data for intervals

In the reference NLM/JATS files from PMC, in the case of range citation callout, e.g. __[1-4]__, usually only the label number visible in the text are annotated. For example, the following text

```
Recent studies have described the use of contrast material with high iodine content (370 mg I/ml or 400 mg I/ml) for coronary CT angiography (CCTA) (1 – 4).
```

which is annotated as follow:

```xml
Recent studies have described the use of contrast material with high iodine content (370 mg I/ml or 400 mg I/ml) for coronary CT angiography (CCTA) (<xref ref-type="bibr" rid="b1">1</xref>&#x2013;<xref ref-type="bibr" rid="b4">4</xref>).
```

The references 2 and 3 are thus missing.

GROBID expends intervals and will likely identify and match these "intermediary" callouts (including 2 and 3 in the above example). However these additional correct extractions and matching from GROBID will be counted as false positive in the evaluation because missing from the "gold" data.


### Author–affiliation linking in the gold data

The end-to-end evaluation includes an `affiliation_linked` metric: each extracted author is paired with its gold counterpart (by normalised surname, with forename initial as tie-break) and the affiliations attached to each are compared. It is evaluated for the **default (full) model only**: the `article/light` and `article/light-ref` flavors target documents where author affiliations are not the object of the extraction, and their field selection is reduced to `title`, `authors` and `first_author` (see `EvaluationFieldSelection`). Scoring an author requires a *machine-readable* author→affiliation link in the gold JATS — an `<xref ref-type="aff" rid="..."/>` placed **inside** the `<contrib contrib-type="author">`, or an `<aff>` nested directly in that contrib. The `<aff>` element itself lives as a sibling inside the `<contrib-group>` (or is referenced by id); it is the `xref` *inside the contrib* that establishes the link.

In practice, publisher JATS frequently encodes the association only *positionally* — the author's printed superscript is resolved by the PDF layout — or drops it entirely during conversion. Authors with no resolvable link are treated as **out of scope**: they are skipped, not counted as missed. The raw metric therefore understates performance on these corpora unless the gold links are completed.

To make the metric meaningful, the gold affiliation links were curated with a tiered pipeline, from safe/automatic to manual:

1. **single affiliation** — a contributor group with exactly one `<aff>`: every author is linked to it;
2. **single real affiliation** — the same, once editor affiliations are excluded (the PLOS academic-editor pattern);
3. **forced bijection** — exactly one unlinked author and exactly one unreferenced affiliation;
4. **unlabeled default** — a group whose single *unlabeled* `<aff>` is the shared default for every author that carries no superscript;
5. **id backfill** — an `id` is added to id-less `<aff>` elements so the remainder can be hand-linked;
6. **manual** — the author→affiliation mapping is read from the PDF superscripts and added by hand.

Two classes of contributor are deliberately **excluded**, not missing:

- **Collaboration / consortium group authors** (`<collab>`, e.g. eLife 28721's "Swiss HIV Cohort Study") are flagged `specific-use="collaboration"` on their wrapping `<contrib>` and skipped — they are group authors, not individually affiliated, and their nested member rolls are never scored.
- **Editors and reviewers** — eLife peer-review `<sub-article>` blocks and editorial-board `<contrib-group content-type="section">` — are out of scope for author-affiliation scoring.

Finally, some links are **genuinely unrecoverable** and are left unlinked, because the source itself is incomplete:

- an author printed with **no superscript anywhere** (neither JATS nor PDF), so no affiliation is asserted for them;
- a superscript that **points to an affiliation that was never printed** in the document.

These are source-data gaps that no author→affiliation metric can score; they remain documented known gaps rather than extraction errors.

### Statement sections: author contributions and competing interests

GROBID extracts several *statement* sections from the back matter — funding, data/code availability, author contributions and competing (conflict of) interests. Two things determine whether each is evaluated: the evaluator removes some statement fields per corpus (`EndToEndEvaluation`), and the gold is annotated (commit `1e43b54`) so that the sections match — or deliberately *don't* match — the XPaths of the scored fields (`FieldSpecification`). These are reference-annotation edits only; no PDF or actual document text is touched. **The raw XML delta is therefore not the same as what gets scored.**

What is actually scored, per dataset:

| Dataset | `contribution_stmt` | `conflict_stmt` |
|---|---|---|
| bioRxiv | scored | scored |
| PLOS | not scored (removed) | scored |
| eLife | not scored (removed) | not scored (removed) |
| PMC | not scored (removed) | not scored (removed) |

The removals and the reasons given in the evaluator:

- **eLife** — both removed: contributions are not standalone text elements (a combination of the author and text), too hard to align "for the time being" — pending revisit.
- **PMC** — both removed (along with availability and funding): not covered, and keeping them would make metrics non-comparable over time.
- **PLOS** — contributions removed (they are attributes in the author list, not text elements); conflicts remain scored.
- **bioRxiv** — nothing removed: both scored.

How each annotation connects to that — the XML edit and the field-removal are two halves of one intent: each edit makes the gold match (or not match) an XPath for a field that is (or isn't) scored in that corpus.

- **bioRxiv** *enables both*: `sec-type="contribution"` (~489) and `sec-type="conflict"` (~215) make the sections match `//sec[@sec-type="contribution"]` and `//sec[@sec-type="conflict"]` — nothing is removed, so this is the gold that gets scored.
- **PLOS** *disambiguates*: PLOS overloads `fn-type="con"`; conflicts already match `//fn[@fn-type="conflict"]` (scored), and `type="contribution"` is added to the contribution footnotes to match `//fn[@type="contribution"]` — but since `contribution_stmt` is removed for PLOS, only conflicts are scored.
- **eLife**: ignored.
- **PMC**: ignored.

### Character encoding and glyphs

XML and PDF content frequently contain many differences at character-level. This is due to PDF which tend to use particular glyphs for enhancing visual rendering. Those special glyths are often loaded in the PDF itself and uses particular unicode not matching unicode of characters in XML. Similarly some special characters are expressed with fonts (for instance using a Greek font to render a λ, using the unicode of the letter _l_).

### Ordering and presentation variants of structures and sub-structures

The order of some structures might also be changed from the logical representation (XML) to the particular PDF presentation base on (unknown) style transformation.

Still related to style rendering, text can be post-processed. For instance, in a bibliographical reference, forenames can be present in full form in the XML, but shorten to initials only in the PDF.

### Evaluation criteria

The tool uses currently rather strict evaluation criteria. For instance, `authors` field is considered correct only if the whole set of authors, including the order of authors, match. More partial and fine-grained matching is not implemented yet.

*Given these limit, this evaluation cannot be considered currently as a reliable absolute evaluation (how good GROBID will extract valid and usable structures from PDF), but rather as a way to keep track of progress from one version of GROBID to another one and avoid regressions.*

