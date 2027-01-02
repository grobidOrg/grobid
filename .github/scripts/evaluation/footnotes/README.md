# Footnote reference scorer

Scorer of the LLaMore corpus of the end-to-end evaluation (`LLaMore_5`, see
doc/End-to-end-evaluation.md): five law and humanities articles whose references are in the
footnotes, annotated for [LLaMore](https://github.com/mpilhlt/llamore). `../score_footnotes.py` is
the entry point.

`evaluate.py` is copied from the Hugging Face Space
[sciencialab/grobid-footnote-eval](https://huggingface.co/spaces/sciencialab/grobid-footnote-eval),
developed in ScienciaLAB/grobid-footnotes-llamore-eval (commit 359db97, Apache 2.0). What is not
needed to score a TEI is removed: the calls to a GROBID service, the side-by-side display of the
footnotes, the evaluation of a directory of PDFs and the command line.

The scores are not comparable with those of the Space, nor with the reports made before these
changes, because the gold and GROBID do not write the same value the same way:

* `footnote_number` is not scored: llamore fills it with the identifier of the annotation
  (`@source`), which GROBID cannot produce;
* the page ranges of GROBID are read: they are in `@from` and `@to`, and llamore only reads text;
* pages are compared by number: "pp. 125–6" is "125-126", and "9 ff." is "9". Two expressions
  match if they start on the same page and, when both give a last page, end on the same one;
* a cited page counts: GROBID has no field for it and writes it as the pages. When these are not the
  pages of the gold but are its cited pages, they count as `cited_range`, and only there. A wrong
  page always counts in `pages`, so only the recall of `cited_range` is meaningful. Cited
  paragraphs, chapters... are never accepted, nor can a cited page be found next to the pages of an
  article: GROBID extracts one of the two;
* the first and middle names are compared joined, without dots and spaces: "F. R." is "F" and "R".
  There is no `middle_name` any more;
* the bibliography at the end of an article (10.1515_zfrs-1980-0103) is not a footnote: its
  references are scored in their own section and left out of all the other scores;
* an article without TEI counts as an article where nothing was found, where the Space leaves it
  out.

A perfect extraction written as GROBID writes it gets 97.6 for the fields (73 before these
changes): the rest is the cited ranges that GROBID cannot express.

The gold and the PDFs are in the private dataset `Llamore/first_love` (columns `gold` and `pdf`), as
the PDFs cannot be redistributed. For the same reason, the workflow scores the corpus in the job that
processes the PDFs, and uploads the report but not the TEI. The gold is the one of the Space with its
missing notes added. The dataset is read from the pull request that added the gold, or from `main`
once this revision is gone. The checksums are in `../fetch_dataset.py`: a change of the gold or of a
PDF stops the evaluation until they are updated.

The scores, from the whole footnote to the single field:

* `footnote`: the footnotes found. The references with the same number (`@n`) are one footnote,
  matched one to one with the gold (Hungarian algorithm) on its number and raw text, with a
  similarity of at least 0.8;
* `reference`: the references found within the matched footnotes, matched the same way on their
  authors, title, date... The references of the other footnotes are missed or wrong;
* the fields of all the references of an article, whether their footnote is matched or not, and
  their micro average: the score of LLaMore, `llamore.F1` with a Levenshtein similarity of at
  least 0.8;
* the fields of the matched references only: how well a reference is parsed once it is found;
* the references of the bibliography and their fields. Their footnote number is not scored, but the
  report says how many carry one: they should have none.

Dependencies: `llamore`, `lxml`, `numpy`, `pydantic`, `scipy`, `rapidfuzz`.
