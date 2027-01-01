# Footnote reference scorer

Scorer of the LLaMore corpus of the end-to-end evaluation (`LLaMore_5`, see
doc/End-to-end-evaluation.md): five law and humanities articles whose references are in the
footnotes, annotated for [LLaMore](https://github.com/mpilhlt/llamore). `../score_footnotes.py` is
the entry point.

`evaluate.py` is copied from the Hugging Face Space
[sciencialab/grobid-footnote-eval](https://huggingface.co/spaces/sciencialab/grobid-footnote-eval),
developed in ScienciaLAB/grobid-footnotes-llamore-eval (commit 359db97, Apache 2.0). What is not needed to score a TEI is removed, the rest is unchanged:
the calls to a GROBID service, the side-by-side display of the footnotes, the evaluation of a
directory of PDFs and the command line. `../score_footnotes.py` computes the same scores as the
Space, except that an article without TEI counts as an article where nothing was found, where the
Space leaves it out.

The gold is read from the repository of the Space, and its checksums are in `../fetch_dataset.py`:
a change of the gold stops the evaluation until they are updated. The PDFs are in the private
dataset `Llamore/first_love`, as they cannot be redistributed. For the same reason, the workflow scores the
corpus in the job that processes the PDFs, and uploads the report but not the TEI.

The scores, from the whole footnote to the single field:

* `footnote`: the footnotes found. The references with the same number (`@n`) are one footnote,
  matched one to one with the gold (Hungarian algorithm) on its number and raw text, with a
  similarity of at least 0.8;
* `reference`: the references found within the matched footnotes, matched the same way on their
  authors, title, date... The references of the other footnotes are missed or wrong;
* the fields of all the references of an article, whether their footnote is matched or not, and
  their micro average: the score of LLaMore, `llamore.F1` with a Levenshtein similarity of at
  least 0.8;
* the fields of the matched references only: how well a reference is parsed once it is found.

Dependencies: `llamore`, `lxml`, `numpy`, `scipy`, `rapidfuzz`.
