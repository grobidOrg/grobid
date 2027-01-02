---
name: e2e-evaluation
description: Run, trigger or read the end-to-end evaluation of Grobid against the gold corpora (PMC, bioRxiv, PLOS, eLife, arXiv, Open Research Europe, SciELO), locally with jatsEval or on GitHub Actions with the evaluation labels of a pull request. Use when asked to benchmark a branch, to add evaluation or corpus labels to a pull request, or to explain why a score moved in an evaluation report.
---

# End-to-end evaluation

Reference page: `doc/End-to-end-evaluation.md`. Workflow: `.github/workflows/evaluation.yml`. Scripts:
`.github/scripts/evaluation/`.

The evaluation processes the PDFs of a gold corpus and compares the TEI with the publisher XML, field by
field, for the header, the citations and the full text. It measures the whole pipeline, not one model:
for one model on its own evaluation set, see the skill `train-model`.

**It is a measurement, not a target.** Do not work towards the scores: no rule, parameter, model or
training document is chosen because it raises them, otherwise they stop measuring anything. Report what
was measured: the scores, the baseline, what moved and what is known about why. Do not conclude from the
scores that a change is good or bad, that a pull request should be merged or reverted, or that one model
should replace another: a score mixes the change with the retraining variation, the choices of the gold
data and the way the fields are matched, and fields and corpora often move in opposite directions. That
judgement belongs to the maintainers, with other evidence next to the scores (skill `measure-change`).

## On GitHub Actions (the usual way)

A full run takes hours on a workstation; the workflow splits each corpus into shards and reports the
scores next to those of the default branch.

**Pull request**: add labels.

| Label | Effect |
|---|---|
| `evaluation:crf` or `evaluation:delft` | starts a run with that profile; from then on every push is evaluated again (not the pushes to a draft, nor those changing only `doc/` and `.md` files) |
| `corpus:pubmed`, `corpus:biorxiv`, `corpus:plos`, `corpus:elife`, `corpus:arxiv`, `corpus:ore` <!-- codespell:ignore ore -->, `corpus:scielo-preprints`, `corpus:scielo-br`, `corpus:all` | selects the corpora; none means all of them |
| `flavor:article/light`, `flavor:article/light-ref` | evaluates that flavor, with its own report and baseline; none means the full models |
| `evaluation:glutton` | consolidates the header with biblio-glutton |

Order matters: a `corpus:*`, `flavor:*` or `evaluation:glutton` label added **before** the profile label
only selects what the next run does; added **after**, it starts a run (for that corpus or flavor alone;
for `evaluation:glutton`, of the labelled corpora with consolidation). Put the corpus labels first to
keep the runs short. Only **adding** a label starts something: to run again with a label that is already
there, remove it and add it back, or push. A pull request with both profile labels fails. Adding the
profile label to a draft pull request starts a run; the later pushes to a draft do not, until it is
marked ready for review.

**Any branch**, manually:

```bash
gh workflow run evaluation.yml --ref <branch> -f profile=delft -f datasets=PLOS_1000
```

Profiles: `crf` is the default `grobid.yaml`; `delft` is the preset `grobid-evaluation.yaml`, with the
Deep Learning models on CPU. A pull request from a fork gets no secret and a read-only token: the arXiv
corpus is left out (and `corpus:arxiv` makes the run fail), and the report cannot be posted as a
comment. For such a pull request, as for a manual run, the scores are in the summary of the run and in
the artifact `evaluation-reports-<profile>`: a missing comment does not mean that the run failed. The runs are without consolidation unless asked.

## Locally

1. Get a corpus: `python .github/scripts/evaluation/fetch_dataset.py --dataset PLOS_1000 --output <root>`.
   The layout is one directory per article holding the PDF and the gold XML.
2. Configure. `python .github/scripts/evaluation/configure_grobid.py --profile delft --delft-install <dir>`
   writes the `grobid.yaml` of a profile as the workflow does (`--profile crf` for the other one); the
   `delft` profile needs the local set-up of the skill `run-dl-models`. Then check it:
   `./gradlew checkEvalConfig` (add `-PcheckConsolidation=false` for a run without consolidation,
   `-PcheckMode=warn` to report without failing). A wrong `grobid.yaml` gives degraded scores without
   any error, over a run of hours.
3. Run and score: `./gradlew jatsEval -Pp2t=<root>/PLOS_1000 -Prun=1`. The header is consolidated by
   default, which the workflow does not do: add `-PconsolidateHeader=0` to compare with its reports.

| Option | Meaning |
|---|---|
| `-Prun=1` / `-Prun=0` | process the PDFs, or only score the TEI already in the article directories |
| `-PfileRatio=0.1` | use 10% of the documents |
| `-PconsolidateHeader=0` | no consolidation service called (default `1`) |
| `-Pflavor=article/light` | evaluate a flavor, on the fields it produces |
| `-PincludeRawAffiliations=1` | needed for the arXiv corpus, which is then scored by `score_arxiv.py` |

The report is written to `grobid-home/tmp/report.md`: copy it before the next run overwrites it.

For several corpora, `bash grobid-home/scripts/run_evaluation.sh -d <root> -s <suffix> -o <reports>`
runs the check and each corpus, and names the reports `report-<dataset>-<suffix>.md`. Run it with
`bash`: the script uses bash options and fails under a POSIX `sh`. `-n` prints the commands only. It
has no option for consolidation: it runs `jatsEval` with its default, header consolidation on.

Compare two runs of `run_evaluation.sh`, written to different output directories, by giving the suffix
(`-s`) of each:

```bash
python .github/scripts/evaluation/compare_reports.py --reports <new> --suffix <new suffix> \
       --baseline <old> --baseline-suffix <old suffix>
```

Without the two options the reports are matched on everything after `report-` in their name, which only
works when both runs have the same suffix. A warning says when no dataset is in common: the scores are
then shown without deltas.

`-Prun=0` scores existing TEI in a few minutes: after changing only the evaluation code, or to score TEI
produced elsewhere, do not process the PDFs again.

## Reading a report

Do these checks before explaining any number. They establish what the numbers measure, not whether the
change should be accepted.

1. **Which baseline.** The report of a pull request is compared with the latest successful run of the
   same profile, flavor and consolidation **on the default branch**, not with the commit the branch
   started from. The comment names it (`**Baseline:** <sha>`). Compare that commit with
   `git merge-base origin/master <branch>`:
   - baseline older than the branch base: the deltas include everything merged in between;
   - baseline newer: the deltas include what the branch has not merged yet.
   In both cases a delta on a field the branch does not touch is the sign. Another pull request
   evaluated against the same baseline shows the same foreign deltas, which isolates the branch's own.
   To refresh the baseline, run the workflow on the default branch with the same profile **and all the
   corpora**: the latest successful run is the baseline, so a run of one corpus leaves the others
   without deltas. Running the same commit again against the same baseline settles nothing. To
   compare a branch with the commit it started from, evaluate both, download the artifact
   `evaluation-reports-<profile>` of each run and use `compare_reports.py`.
2. **Same documents.** The overview table of the report gives, per corpus, the PDFs, the TEI produced
   and the documents **without TEI**: look there first, a change that makes documents fail lowers every
   field at once. The report warns when the baseline and the run did not score the same number of PDFs.
   When a shard fails, nothing is scored in that run.
3. **Comparable configuration.** Scores without consolidation are lower on the header (title, authors)
   and are not comparable with the published benchmarks of `doc/benchmarks/`. `crf` and `delft` runs are
   not comparable with each other. A flavor scores fewer fields (`EvaluationFieldSelection`).
4. **Size of the effect.** Retraining a model on unchanged data moves a field by a few tenths of a
   point. Before attributing a small delta to a change, see the skill `measure-change`.
5. **What is scored.** Only the fields listed in `EvaluationFieldSelection` are evaluated. A change to
   a structure outside that list (figure captions, paragraphs...) cannot move any score: no delta is
   then not a result about the change.

Then read by field, not by average: the table shown for each corpus is the micro-average, the fields
are in the collapsed full report under it, with precision, recall and F1 per field for four matchings
(strict, soft, Levenshtein, Ratcliff/Obershelp). A drop in strict alone with soft unchanged is
a difference of punctuation, case or spacing; a drop in recall alone is missing content; a drop in
precision alone is extra content. Find the cause with the skill `diagnose-extraction` on documents
where the field changed, and count the cases over the whole corpus rather than describing one document.

When reporting, give the gains and the losses with the same detail, per corpus and per field, and say
which deltas are within the usual variation or unexplained. Do not sum them up in a verdict ("better
overall", "safe to merge").

## Traps

- The gold data has known limits (`doc/End-to-end-evaluation.md`, "Limits"): a "regression" can be a
  correct extraction that the gold encodes differently.
- The same paper can be in two corpora under different identifiers: do not use an evaluation corpus as
  a source of training documents, and do not choose training documents from the failures of a
  benchmark.
- Without `gh`, the runs, the pull request and its report comments can be read from the public REST API
  of GitHub (`/repos/<owner>/<repo>/actions/workflows/evaluation.yml/runs`, `/issues/<n>/comments`).
  The summary of a run and its artifacts need a login: when the scores are only there, ask for them.
