#!/usr/bin/env python3
"""
Score the references GROBID extracts from the footnotes of the LLaMore corpus against its gold.

    score_footnotes.py --data data/LLaMore_5 --output reports/report-LLaMore_5.md [--json footnotes-eval.json]

The corpus directory holds one directory per article, with the gold (<stem>.llamore.tei.xml, as
named by fetch_dataset.py) and the TEI produced by `jatsEval` (<stem>.fulltext*.tei.xml). The
alignment and the metrics come from the Space sciencialab/grobid-footnote-eval, vendored under
footnotes/, which computes them with llamore. footnotes/README.md lists what was changed: the
scores are not comparable with those of the Space.

The footnotes are matched on their number and on their raw text: the TEI must be produced with
the raw citations (`jatsEval -PincludeRawCitations=1`), and a reference without its
note[@type="raw_reference"] stops the scoring. An article without TEI counts as an article where
GROBID found nothing (the Space leaves it out of the scores).

A bibliography at the end of an article (the instance of the gold without footnote number) is not
a footnote: its references are scored in their own section, and left out of all the other scores.

The Markdown report has the layout of the `jatsEval` reports, so that compare_reports.py renders
it and compares it with a baseline the same way. --json writes the scores of each article and the
footnotes and references that were matched, missed or wrong.
"""

import argparse
import json
import sys
from pathlib import Path

from lxml import etree

sys.path.insert(0, str(Path(__file__).resolve().parent / "footnotes"))

from evaluate import (  # noqa: E402
    F1,
    TEI_NS,
    Footnote,
    FootnoteAlignment,
    _flatten_refs,
    _raw_text_similarity,
    align_footnotes,
    compute_alignment_metrics,
    compute_micro_with_stats,
    parse_gold_references,
    parse_grobid_references,
)
from llamore.metrics import precision_recall_f1  # noqa: E402

GOLD_SUFFIX = ".llamore.tei.xml"
# minimum similarity of two footnotes, references or field values that match, as in the Space
THRESHOLD = 0.8
SECTION = "Footnotes and references (LLaMore)"
SECTION_MATCHED = "Fields of the matched references (LLaMore)"
SECTION_BIBLIOGRAPHY = "References of the bibliography (LLaMore)"
MATCHING = f"Fuzzy Matching (similarity of at least {THRESHOLD})"
TABLE_HEADER = "| label | precision | recall | f1 | support |\n|--- |--- |--- |--- |--- |\n"


def check_raw_references(path):
    """Exit if a reference of the TEI has no raw text: the footnotes would be matched on less than in the Space."""
    for reference in etree.parse(str(path)).iterfind(
        f".//{{{TEI_NS}}}back//{{{TEI_NS}}}div[@type='references']//{{{TEI_NS}}}biblStruct"
    ):
        if reference.find(f"{{{TEI_NS}}}note[@type='raw_reference']") is None:
            sys.exit(
                f"{path} has references without their raw text: process the PDFs with the raw citations "
                "(jatsEval -PincludeRawCitations=1)"
            )


def load_corpus(data):
    """Return [(article, gold footnotes, predicted footnotes)] and the articles without TEI."""
    articles, without_tei = [], []
    for gold_path in sorted(data.glob(f"*/*{GOLD_SUFFIX}")):
        name = gold_path.name[: -len(GOLD_SUFFIX)]
        gold = parse_gold_references(str(gold_path))
        if not gold:
            sys.exit(f"No reference in the gold {gold_path}")
        tei = sorted(gold_path.parent.glob("*.fulltext*.tei.xml"))
        if len(tei) > 1:
            sys.exit(f"More than one TEI for {name}: {', '.join(str(path) for path in tei)}")
        predicted = []
        if tei:
            check_raw_references(tei[0])
            predicted, _ = parse_grobid_references(tei[0].read_text(encoding="utf-8"))
        else:
            without_tei.append(name)
        articles.append((name, gold, predicted))
    return articles, without_tei


def split_bibliography(gold, predicted):
    """
    Return (gold footnotes, predicted footnotes, gold bibliography, predicted bibliography, numbered),
    each bibliography being a Footnote, or None, and numbered the count of the references of the
    predicted one that carry a footnote number, which they should not.

    A predicted reference is one of the bibliography if its raw text is found there, and is closer
    to it than to any footnote. It is decided per reference, whatever its footnote number: GROBID
    can attach a bibliography to the last footnote.
    """
    notes = [footnote for footnote in gold if footnote.number]
    unnumbered = [footnote for footnote in gold if not footnote.number]
    if not unnumbered:
        return gold, predicted, None, None, 0
    bibliography = Footnote(
        raw=" ".join(footnote.raw for footnote in unnumbered),
        refs=[reference for footnote in unnumbered for reference in footnote.refs],
    )

    def in_bibliography(raw):
        similarity = _raw_text_similarity(bibliography.raw, raw)
        return similarity >= THRESHOLD and all(similarity > _raw_text_similarity(note.raw, raw) for note in notes)

    predicted_notes, found, numbered = [], Footnote(raw=""), 0
    for footnote in predicted:
        kept = Footnote(raw="", number=footnote.number)
        for reference, raw in zip(footnote.refs, footnote.ref_raws):
            target = found if in_bibliography(raw) else kept
            if target is found and footnote.number:
                numbered += 1
            target.refs.append(reference)
            target.ref_raws.append(raw)
            target.raw = f"{target.raw} {raw}".strip()
        if kept.refs:
            predicted_notes.append(kept)
    return notes, predicted_notes, bibliography, found if found.refs else None, numbered


def add_counts(total, counts):
    for key, value in counts.items():
        total[key] = total.get(key, 0) + value


def score(articles):
    """Scores of the corpus and of each article, the counts being summed over the articles."""
    f1 = F1(levenshtein_distance=THRESHOLD)
    footnotes, references, matched_fields, details = {}, {}, {}, []
    bibliography = {"articles": [], "found": 0, "numbered": 0, "references": {}, "fields": {}}
    notes = []
    for name, gold, predicted in articles:
        gold, predicted, gold_bibliography, predicted_bibliography, numbered = split_bibliography(gold, predicted)
        notes.append((gold, predicted))
        if gold_bibliography:
            score_bibliography(name, gold_bibliography, predicted_bibliography, f1, bibliography)
            bibliography["found"] += len(predicted_bibliography.refs) if predicted_bibliography else 0
            bibliography["numbered"] += numbered
        alignment = align_footnotes(gold, predicted, THRESHOLD)
        metrics = compute_alignment_metrics(gold, predicted, alignment, THRESHOLD, f1)
        for total, level in ((footnotes, "footnote_level"), (references, "reference_level")):
            add_counts(total, {key: metrics[level][key] for key in ("tp", "fp", "fn")})
        for field, counts in metrics["conditional_field_raw"].items():
            add_counts(matched_fields.setdefault(field, {}), counts)
        details.append(
            {
                "article": name,
                "footnotes": metrics["footnote_level"],
                "references": metrics["reference_level"],
                "missed_footnotes": [describe(gold[i]) for i in alignment.gold_only],
                "wrong_footnotes": [describe(predicted[j]) for j in alignment.pred_only],
                "matched_footnotes": [
                    {
                        "similarity": round(similarity, 3),
                        "gold": describe(gold[i]),
                        "predicted": describe(predicted[j]),
                        "missed_references": len(pair["gold_only"]),
                        "wrong_references": len(pair["pred_only"]),
                    }
                    for (i, j, similarity), pair in zip(alignment.matched, metrics["per_pair_ref_alignments"])
                ],
            }
        )

    predicted_references = [_flatten_refs(predicted) for _, predicted in notes]
    gold_references = [_flatten_refs(gold) for gold, _ in notes]
    return {
        "footnotes": footnotes,
        "references": references,
        "fields": compute_micro_with_stats(f1, predicted_references, gold_references)["raw_stats"],
        "matched_fields": matched_fields,
        "macro_f1": f1.compute_macro_average(
            predicted_references, gold_references, show_progress=False, num_processes=0
        ),
        "bibliography": bibliography,
        "articles": details,
    }


def score_bibliography(name, gold, predicted, f1, total):
    """Add the scores of the bibliography of an article, whose references are matched as in a footnote."""
    predicted = [predicted] if predicted else []
    alignment = FootnoteAlignment(
        matched=[(0, 0, 1.0)] if predicted else [], gold_only=[] if predicted else [0], pred_only=[]
    )
    level = compute_alignment_metrics([gold], predicted, alignment, THRESHOLD, f1)["reference_level"]
    fields = compute_micro_with_stats(f1, [_flatten_refs(predicted)], [_flatten_refs([gold])])["raw_stats"]
    total["articles"].append(name)
    add_counts(total["references"], {key: level[key] for key in ("tp", "fp", "fn")})
    for field, counts in fields.items():
        add_counts(total["fields"].setdefault(field, {}), counts)


def describe(footnote):
    return {"n": footnote.number, "references": len(footnote.refs), "raw": footnote.raw}


def row(label, matches, expected, found, bold=False):
    metric = precision_recall_f1(matches, expected, found)
    cells = [label] + [f"{round(100 * metric[key], 2):g}" for key in ("precision", "recall", "f1")]
    if bold:
        cells = [f"**{cell}**" for cell in cells]
    return "| " + " | ".join(cells) + f" | {expected} |\n"


def level_row(label, counts):
    return row(label, counts["tp"], counts["tp"] + counts["fn"], counts["tp"] + counts["fp"])


def write_fields(fields, out):
    """The rows of the fields, in alphabetical order, and their micro average."""
    total = {}
    for field in sorted(fields):
        counts = fields[field]
        add_counts(total, counts)
        # e.g. ScoredReference.authors.Person.surname
        label = field.removeprefix("ScoredReference.")
        out.write(row(label, counts["matches"], counts["labels"], counts["predictions"]))
    out.write("| | | | | |\n")
    out.write(
        row(
            "all fields (micro avg.)",
            total.get("matches", 0),
            total.get("labels", 0),
            total.get("predictions", 0),
            bold=True,
        )
    )


def write_report(result, documents, without_tei, out):
    out.write(f"\n## {SECTION}\n\n")
    # the first sentence is the one of the jatsEval reports, which compare_reports.py reads
    out.write(
        f"Evaluation on {documents} random PDF files out of {documents} PDF (ratio 1.0). "
        f"{without_tei} of them have no TEI and count as articles without reference.\n\n"
        "A footnote is matched on its number and its raw text, a reference within its matched footnote. "
        "The fields are compared over all the references of an article, whether their footnote is matched or not.\n"
    )
    out.write(f"\n#### {MATCHING}\n\n**Field-level results**\n\n{TABLE_HEADER}")
    out.write(level_row("footnote", result["footnotes"]))
    out.write(level_row("reference", result["references"]))
    out.write("| | | | | |\n")
    write_fields(result["fields"], out)
    for level in ("footnotes", "references"):
        out.write(f"\n**{level.capitalize()} per article**\n\n{TABLE_HEADER}")
        for article in result["articles"]:
            out.write(level_row(article["article"], article[level]))
    out.write(f"\nMean F1 of the references (macro average): {round(100 * result['macro_f1'], 2):g}\n")

    out.write(f"\n## {SECTION_MATCHED}\n\n")
    out.write("How well the fields are extracted once the reference is found.\n")
    out.write(f"\n#### {MATCHING}\n\n**Field-level results**\n\n{TABLE_HEADER}")
    write_fields(result["matched_fields"], out)

    bibliography = result["bibliography"]
    if bibliography["articles"]:
        out.write(f"\n## {SECTION_BIBLIOGRAPHY}\n\n")
        out.write(
            f"The bibliography at the end of {', '.join(bibliography['articles'])}, left out of the scores above.\n"
            f"References found there with a footnote number, which they should not have: {bibliography['numbered']} "
            f"of {bibliography['found']} (not counted in the scores).\n"
        )
        out.write(f"\n#### {MATCHING}\n\n**Field-level results**\n\n{TABLE_HEADER}")
        out.write(level_row("reference", bibliography["references"]))
        out.write("| | | | | |\n")
        write_fields(bibliography["fields"], out)
    out.write("\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--data", required=True, type=Path, help="corpus directory, e.g. data/LLaMore_5")
    parser.add_argument("--output", required=True, type=Path, help="Markdown report to write")
    parser.add_argument("--json", type=Path, help="scores and matches of each article to write (JSON)")
    args = parser.parse_args()

    articles, without_tei = load_corpus(args.data)
    if not articles:
        sys.exit(f"No gold (*/*{GOLD_SUFFIX}) under {args.data}")
    if len(without_tei) == len(articles):
        sys.exit(f"No TEI (*/*.fulltext*.tei.xml) under {args.data}")

    result = score(articles)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    with open(args.output, "w", encoding="utf-8") as out:
        write_report(result, len(articles), len(without_tei), out)
    if args.json:
        result["articles_without_tei"] = without_tei
        args.json.write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
    print(
        f"{len(articles)} articles, {len(articles) - len(without_tei)} with TEI; report written to {args.output}",
        file=sys.stderr,
    )


if __name__ == "__main__":
    main()
