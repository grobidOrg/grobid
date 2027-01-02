"""
Evaluation module for GROBID footnote extraction against LLaMore gold standard.

Uses llamore's Reference model and F1 metrics to compare GROBID TEI XML output
against gold standard annotations.
"""

import re
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Tuple

from lxml import etree
import numpy as np
from scipy.optimize import linear_sum_assignment
from pydantic import Field
from rapidfuzz import fuzz as rffuzz

from llamore.parser import TeiBiblStruct
from llamore.reference import Person, Reference, References
from llamore.metrics import F1 as LlamoreF1, precision_recall_f1


# ---------------------------------------------------------------------------
# Data shapes
# ---------------------------------------------------------------------------

@dataclass
class Footnote:
    """One footnote with its raw text and parsed references.

    `raw` is the original footnote text (gold: <input type="raw">,
    GROBID: full text of the <note type="foot"> element). May be empty
    if not available.

    `ref_raws` is a parallel list to `refs`, holding the per-reference raw
    citation text when available (GROBID emits this as <note type="raw_reference">
    when called with include_raw_citations=True). Entries are "" when no
    per-ref raw text is available — notably the gold side, where raw text
    is only known per footnote, not per citation.

    `number` is the footnote number/label this group of references belongs to
    (gold: <note n="…">/<label>, GROBID: the `n` attribute on each <biblStruct>).
    None when unknown — e.g. default GROBID, whose back-matter bibliography has
    no footnote provenance. Note it is not a unique key: the same printed number
    can recur across sections of one document.
    """
    raw: str
    refs: List[Reference] = field(default_factory=list)
    ref_raws: List[str] = field(default_factory=list)
    number: Optional[str] = None

    def __post_init__(self):
        if not self.ref_raws:
            self.ref_raws = [""] * len(self.refs)
        elif len(self.ref_raws) != len(self.refs):
            # Pad/trim to match refs length so indexing is always safe.
            if len(self.ref_raws) < len(self.refs):
                self.ref_raws = self.ref_raws + [""] * (len(self.refs) - len(self.ref_raws))
            else:
                self.ref_raws = self.ref_raws[: len(self.refs)]

    def __len__(self) -> int:
        return len(self.refs)

    def __iter__(self):
        return iter(self.refs)

NS_LLAMORE = {"d": "https://gitlab.mpcdf.mpg.de/dcfidalgo/llamore"}
NS_TEI = {"tei": "http://www.tei-c.org/ns/1.0"}
TEI_NS = "http://www.tei-c.org/ns/1.0"


# ---------------------------------------------------------------------------
# One notation for the gold and for GROBID (not in the Space, see README.md)
# ---------------------------------------------------------------------------

class ScoredReference(Reference):
    """A llamore Reference in the notation shared by the gold and by GROBID.

    `cited_pages` holds the cited ranges that are pages (not paragraphs, chapters...). Like
    `refs`, it is excluded from the scored fields.
    """
    cited_pages: Optional[str] = Field(default=None, exclude=True)


_PAGES_RE = re.compile(r"(\d+)(?:\s*[-\u2010-\u2015]\s*(\d+))?")
_NAME_SEPARATORS_RE = re.compile(r"[.\s]+")


def _page_span(text: Optional[str]) -> Optional[Tuple[int, Optional[int]]]:
    """First and last page of a page expression: "pp. 125\u20136" is (125, 126), "9 ff." is (9, None)."""
    match = _PAGES_RE.search(text or "")
    if match is None:
        return None
    first, last = match.groups()
    if last is not None and len(last) < len(first):
        last = first[: len(first) - len(last)] + last
    return int(first), int(last) if last is not None else None


def _same_pages(a: Optional[str], b: Optional[str]) -> bool:
    """True if both start on the same page and, when both give a last page, end on the same one."""
    span_a, span_b = _page_span(a), _page_span(b)
    if span_a is None or span_b is None or span_a[0] != span_b[0]:
        return False
    return span_a[1] is None or span_b[1] is None or span_a[1] == span_b[1]


def _normalize_person(person):
    """Join the first and middle names, without dots and spaces: "F. R." and "F" + "R" are "FR"."""
    if not isinstance(person, Person):
        return person
    forenames = _NAME_SEPARATORS_RE.sub("", (person.first_name or "") + (person.middle_name or ""))
    return person.model_copy(update={"first_name": forenames or None, "middle_name": None})


def _parse_biblstruct(parser: TeiBiblStruct, bs) -> List[ScoredReference]:
    """The reference of a <biblStruct>, as a list: empty if the biblStruct is."""
    # GROBID writes a range as <biblScope unit="page" from="12" to="15"/>, llamore only reads the text
    for scope in bs.iter(f"{{{TEI_NS}}}biblScope"):
        if not (scope.text or "").strip() and scope.get("from"):
            scope.text = "-".join(v for v in (scope.get("from"), scope.get("to")) if v)
    cited_pages = " ".join(
        _element_full_text(c) for c in bs.iter(f"{{{TEI_NS}}}citedRange") if c.get("unit") == "page"
    )
    references = []
    for ref in parser.to_references(bs, raise_empty_error=False):
        values = {name: getattr(ref, name) for name in type(ref).model_fields}
        for role in ("authors", "editors"):
            if values[role]:
                values[role] = [_normalize_person(person) for person in values[role]]
        values["translator"] = _normalize_person(values["translator"])
        # llamore fills it from @source, which holds the identifier of the annotation, not a number
        values["footnote_number"] = None
        references.append(ScoredReference(**values, cited_pages=cited_pages or None))
    return references


class F1(LlamoreF1):
    """The F1 of llamore, with pages compared by number and accepted as the cited pages.

    GROBID has no field for the cited page and writes it as the pages. When its pages are not the
    ones of the gold but are the cited ones, they count as `cited_range`, and only there.
    """

    @staticmethod
    def _in_gold_notation(prediction, label):
        if not isinstance(prediction, ScoredReference) or not isinstance(label, ScoredReference):
            return prediction
        if _same_pages(prediction.pages, label.pages):
            return prediction.model_copy(update={"pages": label.pages})
        if prediction.cited_range is None and _same_pages(prediction.pages, label.cited_pages):
            return prediction.model_copy(update={"pages": None, "cited_range": label.cited_range})
        return prediction

    def _count_matches(self, prediction, label):
        return super()._count_matches(self._in_gold_notation(prediction, label), label)

    def _count_stats_per_field(self, prediction, label):
        return super()._count_stats_per_field(self._in_gold_notation(prediction, label), label)


# ---------------------------------------------------------------------------
# Gold standard parsing
# ---------------------------------------------------------------------------

def parse_gold_references(xml_path: str) -> List[Footnote]:
    """
    Parse gold standard XML and extract References from biblstruct outputs.

    Returns a list of Footnote (one per instance with at least one reference).
    Each Footnote carries the raw input text and one or more References.
    """
    parser = TeiBiblStruct()
    tree = etree.parse(xml_path)

    instances = tree.findall(".//d:instance", NS_LLAMORE)
    footnotes: List[Footnote] = []

    for inst in instances:
        instance_refs = []
        for output in inst.findall("d:output", NS_LLAMORE):
            if output.get("type") == "biblstruct":
                list_bibls = output.findall(".//tei:listBibl", NS_TEI)
                for lb in list_bibls:
                    for bs in lb.findall("tei:biblStruct", NS_TEI):
                        instance_refs.extend(_parse_biblstruct(parser, bs))

        if not instance_refs:
            continue

        input_elem = inst.find("d:input", NS_LLAMORE)
        raw = (input_elem.text or "").strip() if input_elem is not None else ""
        footnotes.append(Footnote(raw=raw, refs=instance_refs,
                                  number=_gold_footnote_number(inst)))

    return footnotes


def _gold_footnote_number(inst) -> Optional[str]:
    """Footnote number for a gold instance, from <note n="…"> or <label>."""
    note = inst.find(".//tei:note", NS_TEI)
    if note is not None and note.get("n"):
        return note.get("n").strip()
    label = inst.find(".//tei:label", NS_TEI)
    if label is not None and (label.text or "").strip():
        return label.text.strip()
    return None


def _element_full_text(elem) -> str:
    """Collect all text in an element (including descendants), normalizing whitespace."""
    return " ".join(t.strip() for t in elem.itertext() if t and t.strip())


def _extract_raw_reference(bs) -> str:
    """Return the raw citation text emitted by GROBID alongside a <biblStruct>.

    GROBID with include_raw_citations=True emits a sibling or child element
    <note type="raw_reference">…</note>. We accept both placements, and also
    fall back to the parent <bibl>'s text content if that's what we got.
    """
    # Child <note type="raw_reference">
    for n in bs.findall(f"{{{TEI_NS}}}note"):
        if n.get("type") == "raw_reference":
            text = (n.text or "").strip()
            if text:
                return text
    # Sibling <note type="raw_reference"> right after the biblStruct
    parent = bs.getparent()
    if parent is not None:
        siblings = list(parent)
        try:
            idx = siblings.index(bs)
        except ValueError:
            idx = -1
        if idx >= 0:
            for sib in siblings[idx + 1: idx + 3]:
                if (sib.tag == f"{{{TEI_NS}}}note"
                        and sib.get("type") == "raw_reference"):
                    text = (sib.text or "").strip()
                    if text:
                        return text
                # Stop scanning if we hit another biblStruct
                if sib.tag == f"{{{TEI_NS}}}biblStruct":
                    break
    return ""


def parse_grobid_references(tei_xml: str) -> Tuple[List[Footnote], str]:
    """
    Parse GROBID TEI XML output and extract bibliographic references.

    GROBID emits structured bibliographic references in
    ``<back>/<div type="references">/<listBibl>/<biblStruct>``. This holds for
    both the default GROBID model and for flavors such as
    ``article/dh-law-footnotes`` — the flavor extracts citations from
    footnotes but still aggregates them in the canonical references section.
    Footnote ``<note>`` bodies themselves carry raw text, not structured
    ``biblStruct`` elements, so we do not parse them here.

    When the footnote flavor is used, each ``<biblStruct>`` carries an ``n``
    attribute with its source footnote number. We group ``biblStruct``s sharing
    the same ``n`` into a single Footnote, reconstructing the footnote grouping
    that the gold standard annotates per ``<instance>``. Without ``n`` (default
    GROBID, whose back-matter bibliography has no footnote provenance) each
    ``biblStruct`` becomes its own singleton Footnote.

    Returns:
        - A list of Footnote, one per source footnote when ``n`` is present,
          otherwise one per ``biblStruct``. Each carries the raw_reference text
          emitted alongside the biblStruct by ``include_raw_citations=True``.
        - A debug string with summary info.
    """
    parser = TeiBiblStruct()
    root = etree.fromstring(tei_xml.encode("utf-8") if isinstance(tei_xml, str) else tei_xml)

    debug_lines = []

    refs_divs = root.xpath(
        ".//tei:back//tei:div[@type='references']",
        namespaces={"tei": TEI_NS},
    )

    # Collect parsed biblStructs in document order, keeping each one's footnote
    # number (the `n` attribute) so we can group them afterwards.
    parsed: List[Tuple[Optional[str], List[Reference], str]] = []  # (number, refs, raw_ref)
    for div in refs_divs:
        for bs in div.findall(f".//{{{TEI_NS}}}biblStruct"):
            try:
                refs = _parse_biblstruct(parser, bs)
            except Exception as e:
                debug_lines.append(f"  biblStruct error: {e}")
                continue
            if not refs:
                continue
            number = (bs.get("n") or "").strip() or None
            raw_ref = _extract_raw_reference(bs)
            raw_for_ref = raw_ref or _element_full_text(bs)
            parsed.append((number, list(refs), raw_for_ref))
            bs_id = bs.get("{http://www.w3.org/XML/1998/namespace}id", "?")
            debug_lines.append(f"  biblStruct {bs_id} (n={number}): {len(refs)} ref(s)")

    footnotes = _group_parsed_biblstructs(parsed)

    debug_str = f"Total footnotes: {len(footnotes)} (from {len(parsed)} biblStruct(s))\n" + "\n".join(debug_lines)
    return footnotes, debug_str


def _group_parsed_biblstructs(
    parsed: List[Tuple[Optional[str], List[Reference], str]],
) -> List[Footnote]:
    """Group parsed biblStructs into Footnotes by their footnote number `n`.

    biblStructs sharing the same non-empty `n` are merged into one Footnote
    (preserving first-seen order). Any biblStruct without an `n` becomes its
    own singleton Footnote, so default-GROBID output (no footnote numbers)
    keeps its one-reference-per-footnote behaviour.
    """
    footnotes: List[Footnote] = []
    by_number: Dict[str, Footnote] = {}
    for number, refs, raw_ref in parsed:
        if number is None:
            footnotes.append(Footnote(
                raw=raw_ref, refs=refs, ref_raws=[raw_ref] * len(refs),
            ))
            continue
        fn = by_number.get(number)
        if fn is None:
            fn = Footnote(raw="", refs=[], ref_raws=[], number=number)
            by_number[number] = fn
            footnotes.append(fn)
        fn.refs.extend(refs)
        fn.ref_raws.extend([raw_ref] * len(refs))
        fn.raw = (fn.raw + " " + raw_ref).strip() if fn.raw else raw_ref
    return footnotes


# ---------------------------------------------------------------------------
# Evaluation
# ---------------------------------------------------------------------------

def _flatten_refs(footnotes: List[Footnote]) -> References:
    """Flatten footnote references into a single References list."""
    flat = References()
    for fn in footnotes:
        flat.extend(fn.refs)
    return flat


# ---------------------------------------------------------------------------
# Alignment
# ---------------------------------------------------------------------------

_WHITESPACE_RE = re.compile(r"\s+")
_NONALPHANUM_RE = re.compile(r"[^\w\s]", flags=re.UNICODE)


def _normalize_text(s: str) -> str:
    """Lowercase, strip punctuation, collapse whitespace."""
    if not s:
        return ""
    s = s.lower()
    s = _NONALPHANUM_RE.sub(" ", s)
    s = _WHITESPACE_RE.sub(" ", s).strip()
    return s


def _synth_key_similarity(a: str, b: str) -> float:
    """Token-set similarity for Reference synth keys, in [0, 1].

    Uses rapidfuzz.fuzz.token_set_ratio because synth keys concatenate fields
    (authors, titles, date, pages, scope, …) that GROBID and the gold
    annotator may extract to differing levels of detail — e.g. gold may have
    `pages=470, cited_range="at 485 and 481"` while GROBID only got `pages=470`.
    Edit-distance-based similarity penalises these legitimate length
    asymmetries; token-set ignores word order and unmatched trailing tokens.
    """
    na, nb = _normalize_text(a), _normalize_text(b)
    if not na and not nb:
        return 1.0
    if not na or not nb:
        return 0.0
    return rffuzz.token_set_ratio(na, nb) / 100.0


def _raw_text_similarity(a: str, b: str) -> float:
    """Substring-aware similarity for footnote raw text in [0, 1].

    Uses rapidfuzz.fuzz.partial_ratio because raw text on the two sides may
    come from different units of segmentation:
    - gold raw = full footnote text ("1 see G. Jones, ...")
    - pred raw (default GROBID) = full footnote text — similar length
    - pred raw (footnote flavor) = one citation only ("G. Jones, ...") —
      a substring of the gold raw.
    Plain Levenshtein under-credits substring matches; partial_ratio aligns
    the shorter string to its best matching window in the longer one.
    """
    na, nb = _normalize_text(a), _normalize_text(b)
    if not na and not nb:
        return 1.0
    if not na or not nb:
        return 0.0
    return rffuzz.partial_ratio(na, nb) / 100.0


def _ref_synth_key(ref: Reference) -> str:
    """Build a synthesized comparison key by walking all string fields of a Reference.

    Catches refs whose only content is e.g. cited_range / footnote_number / pages
    where author and title fields are absent.
    """
    parts: List[str] = []

    def collect(obj) -> None:
        if obj is None:
            return
        if isinstance(obj, str):
            s = obj.strip()
            if s:
                parts.append(s)
            return
        if isinstance(obj, (int, float)):
            parts.append(str(obj))
            return
        if isinstance(obj, (list, tuple, set)):
            for x in obj:
                collect(x)
            return
        if isinstance(obj, dict):
            for v in obj.values():
                collect(v)
            return
        # Dataclass or generic object: traverse __dict__
        d = getattr(obj, "__dict__", None)
        if d:
            for v in d.values():
                collect(v)

    collect(ref)
    return " ".join(parts)


def _footnote_similarity(g: Footnote, p: Footnote) -> float:
    """Similarity in [0, 1] between a gold and a predicted footnote.

    Raw footnote text (partial-ratio) is the discriminating signal. When both
    sides report the same footnote number we treat that as strong evidence and
    rescale into [0.7, 1.0], so a numbered match clears typical thresholds while
    raw text still orders competing candidates (footnote numbers are not unique
    within a document). A number *mismatch* is never penalised — GROBID's
    numbering may drift from the printed labels — so those pairs fall back to
    raw-text similarity alone.
    """
    g_key = g.raw or " ".join(_ref_synth_key(r) for r in g.refs)
    p_key = p.raw or " ".join(_ref_synth_key(r) for r in p.refs)
    base = _raw_text_similarity(g_key, p_key)
    if g.number and p.number and g.number == p.number:
        return 0.7 + 0.3 * base
    return base


@dataclass
class FootnoteAlignment:
    """Result of aligning gold footnotes to predicted footnotes for one document."""
    matched: List[Tuple[int, int, float]]  # (gold_idx, pred_idx, similarity)
    gold_only: List[int]
    pred_only: List[int]


def align_footnotes(
    gold: List[Footnote],
    pred: List[Footnote],
    threshold: float,
) -> FootnoteAlignment:
    """Hungarian-assignment alignment of gold to pred footnotes by raw text.

    Falls back to a synthesized ref key when raw text is unavailable on
    either side. Pairs below `threshold` are dropped to gold_only/pred_only.
    """
    if not gold or not pred:
        return FootnoteAlignment(
            matched=[],
            gold_only=list(range(len(gold))),
            pred_only=list(range(len(pred))),
        )

    n_gold, n_pred = len(gold), len(pred)
    sim = np.zeros((n_gold, n_pred), dtype=float)
    for i, g in enumerate(gold):
        for j, p in enumerate(pred):
            sim[i, j] = _footnote_similarity(g, p)

    cost = 1.0 - sim
    row_ind, col_ind = linear_sum_assignment(cost)

    matched: List[Tuple[int, int, float]] = []
    matched_gold = set()
    matched_pred = set()
    for i, j in zip(row_ind, col_ind):
        s = sim[i, j]
        if s >= threshold:
            matched.append((int(i), int(j), float(s)))
            matched_gold.add(int(i))
            matched_pred.add(int(j))

    gold_only = [i for i in range(n_gold) if i not in matched_gold]
    pred_only = [j for j in range(n_pred) if j not in matched_pred]
    return FootnoteAlignment(matched=matched, gold_only=gold_only, pred_only=pred_only)


@dataclass
class RefAlignment:
    """Result of aligning gold to pred Reference items inside one footnote pair."""
    matched: List[Tuple[int, int, float]]  # (gold_idx, pred_idx, similarity)
    gold_only: List[int]
    pred_only: List[int]


def align_refs_in_pair(
    gold_refs: List[Reference],
    pred_refs: List[Reference],
    threshold: float,
) -> RefAlignment:
    """Hungarian alignment of references within a matched footnote pair.

    Uses the synthesized key (authors+titles+date+pages). Permissive
    thresholding because the surrounding footnote is already paired.
    """
    if not gold_refs or not pred_refs:
        return RefAlignment(
            matched=[],
            gold_only=list(range(len(gold_refs))),
            pred_only=list(range(len(pred_refs))),
        )

    n_g, n_p = len(gold_refs), len(pred_refs)
    sim = np.zeros((n_g, n_p), dtype=float)
    for i, g in enumerate(gold_refs):
        for j, p in enumerate(pred_refs):
            sim[i, j] = _synth_key_similarity(_ref_synth_key(g), _ref_synth_key(p))

    cost = 1.0 - sim
    row_ind, col_ind = linear_sum_assignment(cost)

    matched: List[Tuple[int, int, float]] = []
    m_g, m_p = set(), set()
    for i, j in zip(row_ind, col_ind):
        s = sim[i, j]
        if s >= threshold:
            matched.append((int(i), int(j), float(s)))
            m_g.add(int(i))
            m_p.add(int(j))

    g_only = [i for i in range(n_g) if i not in m_g]
    p_only = [j for j in range(n_p) if j not in m_p]
    return RefAlignment(matched=matched, gold_only=g_only, pred_only=p_only)


def compute_alignment_metrics(
    gold: List[Footnote],
    pred: List[Footnote],
    fn_alignment: FootnoteAlignment,
    levenshtein_threshold: float,
    f1_metric: F1,
) -> Dict:
    """Compute footnote-level, reference-level, and conditional-field metrics
    from a footnote-level alignment.
    """
    fn_tp = len(fn_alignment.matched)
    fn_fp = len(fn_alignment.pred_only)
    fn_fn = len(fn_alignment.gold_only)
    fn_pr = precision_recall_f1(fn_tp, fn_tp + fn_fn, fn_tp + fn_fp)

    matched_ref_pairs: List[Tuple[Reference, Reference]] = []
    ref_tp = ref_fp = ref_fn = 0

    # Unmatched footnotes contribute all their refs as FN/FP directly
    for gi in fn_alignment.gold_only:
        ref_fn += len(gold[gi].refs)
    for pj in fn_alignment.pred_only:
        ref_fp += len(pred[pj].refs)

    per_pair_ref_alignments: List[Dict] = []
    for gi, pj, _sim in fn_alignment.matched:
        g_refs = gold[gi].refs
        p_refs = pred[pj].refs
        ra = align_refs_in_pair(g_refs, p_refs, levenshtein_threshold)
        ref_tp += len(ra.matched)
        ref_fn += len(ra.gold_only)
        ref_fp += len(ra.pred_only)
        for i, j, _s in ra.matched:
            matched_ref_pairs.append((g_refs[i], p_refs[j]))
        per_pair_ref_alignments.append({
            "gold_idx": gi,
            "pred_idx": pj,
            "matched": ra.matched,
            "gold_only": ra.gold_only,
            "pred_only": ra.pred_only,
        })

    ref_pr = precision_recall_f1(ref_tp, ref_tp + ref_fn, ref_tp + ref_fp)

    # Conditional per-field metrics over matched ref pairs only
    cond_stats: Dict = {}
    for g_ref, p_ref in matched_ref_pairs:
        sub_stats = f1_metric._compute_stats_per_field(
            References([p_ref]), References([g_ref])
        )
        f1_metric._update_stats(cond_stats, sub_stats)

    cond_metrics: Dict[str, Dict] = {}
    cond_raw: Dict[str, Dict] = {}
    cond_total = {"predictions": 0, "labels": 0, "matches": 0}
    for fld, counts in cond_stats.items():
        for k, v in counts.items():
            cond_total[k] += v
        cond_metrics[fld] = precision_recall_f1(
            counts["matches"], counts["labels"], counts["predictions"]
        )
        cond_raw[fld] = dict(counts)
    cond_metrics["micro_average"] = precision_recall_f1(
        cond_total["matches"], cond_total["labels"], cond_total["predictions"]
    )

    return {
        "footnote_level": {
            "tp": fn_tp, "fp": fn_fp, "fn": fn_fn,
            "precision": fn_pr["precision"],
            "recall": fn_pr["recall"],
            "f1": fn_pr["f1"],
        },
        "reference_level": {
            "tp": ref_tp, "fp": ref_fp, "fn": ref_fn,
            "precision": ref_pr["precision"],
            "recall": ref_pr["recall"],
            "f1": ref_pr["f1"],
        },
        "conditional_field_metrics": cond_metrics,
        "conditional_field_raw": cond_raw,
        "per_pair_ref_alignments": per_pair_ref_alignments,
        "matched_pair_count": len(matched_ref_pairs),
    }


def compute_micro_with_stats(
    f1_metric: F1,
    predictions: List[References],
    labels: List[References],
) -> Dict:
    """
    Compute micro average metrics AND return raw per-field stats
    (matches, labels, predictions counts) needed for field filtering.
    """
    stats = {}
    for preds, labs in zip(predictions, labels):
        sub_stats = f1_metric._compute_stats_per_field(preds, labs)
        f1_metric._update_stats(stats, sub_stats)

    # Compute per-field and micro average metrics
    metrics = {}
    raw_stats = {}
    total_counts = {"predictions": 0, "labels": 0, "matches": 0}
    for field, counts in stats.items():
        for k, v in counts.items():
            total_counts[k] += v
        metrics[field] = precision_recall_f1(
            counts["matches"], counts["labels"], counts["predictions"]
        )
        raw_stats[field] = dict(counts)

    metrics["micro_average"] = precision_recall_f1(
        total_counts["matches"], total_counts["labels"], total_counts["predictions"]
    )

    return {"metrics": metrics, "raw_stats": raw_stats}
