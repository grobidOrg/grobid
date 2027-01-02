---
name: measure-change
description: Measure whether a change to Grobid (a rule in the code, a retrained model, corrected or added training data, a new pdfalto) improves the output, with a paired before/after comparison. Use when asked whether a change helps, to assess a rule or a model before proposing it, to explain a difference between two evaluation runs, or to find out whether a small score difference is more than noise.
---

# Measure the effect of a change

A change to Grobid is judged on what it does to the output of many documents, counted, not on the
document that motivated it and not on an average alone. The method is the same for a rule, a model or
data: **same documents, same configuration, one difference, every changed output classified.**

## 1. Set up a paired comparison

- **Before** and **after** are two builds that differ by the change only: the branch and the commit it
  started from (`git merge-base`), not the branch and whatever the default branch is today.
- Same configuration on both sides: engines of the models, consolidation, flavor, pdfalto version.
  Switch consolidation off unless it is the subject: it hides or adds differences of its own, and
  depends on an external service.
- Same documents, processed by both. Keep the list.
- Two separate checkouts or git worktrees, each with its own `grobid-home`, avoid mixing models and
  temporary files, and allow running both sides at once.

In practice, for the service:

1. `git worktree add <dir> $(git merge-base origin/master <branch>)` for the "before" side.
2. Give the second checkout other ports: `server.applicationConnectors.port` (8070) and
   `server.adminConnectors.port` (8071) in its `grobid-home/config/grobid.yaml`. Do not commit it.
3. `./gradlew run` in each, then check `/api/health` on both (skill `run-dl-models` when the Deep
   Learning models are involved).
4. Send every document to both, keeping the HTTP status with the output:

   ```bash
   curl -s -o out/$name.tei.xml -w "%{http_code}\n" --form input=@$pdf \
        --form consolidateHeader=0 --form consolidateCitations=0 localhost:8070/api/processFulltextDocument
   ```

   A directory can also be processed with the batch command `processFullText` (`doc/Grobid-batch.md`)
   or one of the clients (`doc/Grobid-service.md`, "Clients for GROBID Web Services").

## 2. Choose the documents

Two sets, for two questions:

- **A study set, to see what the change does.** A few hundred to a few thousand documents of varied
  sources and layouts that are in no evaluation corpus and no training corpus. Without gold data, the
  outputs are compared with each other. This is where cases are read and the rule is adjusted.
- **The evaluation corpora, for the score** (skill `e2e-evaluation`), run once the change is settled. The
  score is a measurement to report next to the counts, not a target to reach.

Do not study and adjust on the evaluation corpora: after a few rounds the rule fits their documents,
and the score no longer says anything about other documents.

## 3. Compare outputs, not only scores

For each document, compare the two outputs on the structures the change can affect (a field of the
header, the reference list, the figures, the callouts...). The raw labels of each model are available
with `debugMode` (skill `diagnose-extraction`), the TEI for the final result.

There is no ready-made tool for this: write a small script that extracts the elements concerned from
both TEI files (for a figure caption, `//figure/head` and `//figure/figDesc`) and compares them, and
keep it with the results. Do not compare whole files as they are: every TEI carries in its header the
time of its processing (`<application ... when="...">`) and the revision of the build
(`<label type="revision">`), and a relative link of the PDF can come out with the temporary directory of
the server (`file://localhost/...`). Remove these three before looking for identical outputs.

Report **counts over the whole set**:

| Count | Why |
|---|---|
| documents processed on both sides, and failures on each side | a change that makes documents fail is seen here first |
| documents whose output is identical | usually the large majority: the scope of the change |
| documents changed, by class of difference | what the change really does |
| within each class: better, worse, neither | read a random sample of each class, not the first ones |

Define the classes from the data (for example "title gained a subtitle", "author list lost its last
name", "paragraph split in two") and count all of them, including the ones nobody was looking for: side
effects are the classes not anticipated. A handful of examples chosen to illustrate is not a result,
whatever they show.

When a judgement cannot be made from the outputs alone, open the PDF. When a class is large, sample it
at random and give the sample size.

## 4. Separate noise from effect

- **Code change, same models**: with the values of step 3 removed, a document gives the same output on
  every run, so a difference is caused by the change. This only holds when both
  sides are recent enough: before #1724, the identifiers of the funders, the figures given to a caption
  and the detected language could change each time the service started, and before #1729 the linked
  citation callouts, when two styles were equally frequent. For an older revision, or when a difference
  looks unrelated to the change, process some documents twice with the same build, **restarting the
  service in between**, and count what differs: two runs of one service do not show this variation.
- **Retrained model**: training is not deterministic. Retraining on unchanged data already changes some
  outputs and moves the end-to-end scores of a field by a few tenths of a point, sometimes more on a
  small corpus. So, for a change of data or features:
  - compare with a model retrained on the old data in the same conditions, not only with the shipped
    one, when the expected effect is small;
  - repeat the training before stating a difference of that size as an effect of the change: one that
    survives several runs is real;
  - an effect on fields the change cannot touch gives the size of the noise in the run.
- **Evaluation reports**: check what the baseline is before reading a delta (skill `e2e-evaluation`,
  "Reading a report"). Per corpus, give the number of documents behind a difference: 0.3 point over
  1,000 documents is three documents.
- **Check that the evaluation scores what was changed.** The fields scored are listed in
  `EvaluationFieldSelection`; many structures are not among them (figure captions and paragraphs, for
  instance). For such a change the scores cannot move: unchanged scores then only say that nothing else
  broke, and the study set is the whole evidence.
- Locally, `jatsEval` consolidates the header unless `-PconsolidateHeader=0` is given: pass the same
  value on both sides.
- A stricter matching falling while the softer ones hold is a change of punctuation, case or spacing,
  not of content; it can also be an artefact of how the evaluator normalises the gold. Look at the
  cases before calling it a regression or an improvement.

## 5. Judge the change on the cases

This is about the changed outputs counted in step 3. The end-to-end scores are not a criterion here:
they are reported as measured, and whether to accept the change is for the maintainers to decide.

- Better and worse cases are not exchangeable: a rule that fixes 40 documents and damages 10 others in
  a new way is a different proposal from one that fixes 30 and damages none. Give both numbers.
- If the gain comes from one source of documents and the loss from another, say so: the rule may need
  a condition on structure, or it encodes the habits of one publisher.
- Prefer the rule that is stated on structure and layout and needs no tuning to the one with a
  threshold or a word list fitted to the study set: a parameter fitted on a sample is noise on the next
  one. When a threshold is unavoidable, show the counts on both sides of it.
- A score that moves, up or down, without cases that explain it is not understood yet: report it as such.
- Propose the change when the changed outputs are mostly better, every class of damage is known and
  counted, and none of them is worse than what is fixed. Otherwise narrow the rule and measure again;
  "it fixes my examples" is where the measure starts.
- The scores of the continuous integration need a pull request: open it as a draft with the counts,
  then add the evaluation labels (skill `e2e-evaluation`). The pull request also needs a unit test of
  the rule and a changelog line (skill `build-and-test`).

## 6. Report

State, in this order: what was compared (the two commits, the configuration, the documents and how
many), the counts of step 3, the evaluation scores with their baseline, what was not checked. Keep the
list of documents and the outputs of both sides until the change is merged: the next question is
always about a class that was not counted.
