#!/usr/bin/env python3
"""
Write the table of the PDF processed per corpus, with the processing time against the baseline.

    processing_time.py --stats stats/ [--baseline baseline/] > table.md

--stats holds the stats-<dataset>-<shard>.json of the predict jobs of the run: the PDF of the
shard, the TEI produced, the seconds spent by `jatsEval` on them and the CPU of the runner.
--baseline is the reports artifact of the baseline run: its per-shard statistics (stats/*.json)
when it has them, otherwise the table of its overview.md, the one written by this script or,
for the runs before it, the same first five columns.

The time of a corpus is summed over its shards, model loading included: it is the processing
time of one runner, whatever the number of shards it was split into. It is compared per PDF,
since the baseline may have covered another number of PDF of a corpus.
"""

import argparse
import glob
import json
import os
import sys

TIME_COLUMN = "processing time (s, all shards)"


def load_stats(directory):
    """Return ({dataset: {"pdf", "tei", "seconds", "shards"}}, {cpu: shards}) of the stats-*.json of a directory."""
    datasets = {}
    cpus = {}
    for path in sorted(glob.glob(os.path.join(directory, "stats-*.json"))):
        with open(path, encoding="utf-8") as f:
            shard = json.load(f)
        entry = datasets.setdefault(shard["dataset"], {"pdf": 0, "tei": 0, "seconds": 0.0, "shards": 0})
        entry["pdf"] += shard["pdf"]
        entry["tei"] += shard["tei"]
        # a shard whose log gave no time (0) leaves the time of its corpus unknown
        entry["seconds"] = entry["seconds"] + shard["seconds"] if entry["seconds"] is not None and shard["seconds"] else None
        entry["shards"] += 1
        cpu = shard.get("cpu") or "unknown"
        cpus[cpu] = cpus.get(cpu, 0) + 1
    return dict(sorted(datasets.items())), cpus


def load_overview(path):
    """Return {dataset: {"pdf", "seconds"}} of the table of an overview.md, by the names of its columns."""
    datasets = {}
    columns = None
    with open(path, encoding="utf-8") as f:
        for line in f:
            stripped = line.strip()
            if not stripped.startswith("|"):
                columns = None
                continue
            cells = [cell.strip() for cell in stripped.strip("|").split("|")]
            if columns is None:
                columns = cells
                continue
            if set(stripped) <= set("|-: "):
                continue
            if "dataset" not in columns or "PDF" not in columns or TIME_COLUMN not in columns:
                continue
            row = dict(zip(columns, cells))
            try:
                time = float(row[TIME_COLUMN])
                datasets[row["dataset"]] = {"pdf": int(row["PDF"]), "seconds": time or None}
            except ValueError:
                continue
    return datasets


def load_baseline(directory):
    """Return ({dataset: {"pdf", "seconds"}}, {cpu: shards} or None) of a baseline artifact, ({}, None) without one."""
    if not directory or not os.path.isdir(directory):
        return {}, None
    if glob.glob(os.path.join(directory, "stats", "stats-*.json")):
        return load_stats(os.path.join(directory, "stats"))
    overview = os.path.join(directory, "overview.md")
    if os.path.isfile(overview):
        return load_overview(overview), None
    return {}, None


def per_pdf(entry):
    return entry["seconds"] / entry["pdf"] if entry and entry["pdf"] and entry["seconds"] is not None else None


def add(total, entry):
    """Add the PDF and the seconds of an entry to a total, whose time becomes unknown with the entry's."""
    total["pdf"] += entry["pdf"]
    total["seconds"] = total["seconds"] + entry["seconds"] if total["seconds"] is not None and entry["seconds"] is not None else None


def change(value, base):
    if value is None or base is None or base == 0:
        return "—"
    return f"{(value / base - 1) * 100:+.0f}%"


def seconds(value):
    return "—" if value is None else f"{value:.2f}"


def total_seconds(entry):
    return "?" if entry["seconds"] is None else str(round(entry["seconds"]))


def cpu_list(cpus):
    return ", ".join(f"{cpu} ({n})" for cpu, n in sorted(cpus.items(), key=lambda item: (-item[1], item[0])))


def render(stats, cpus, baseline, baseline_cpus, out):
    out.write(f"| dataset | PDF | TEI produced | without TEI | {TIME_COLUMN} | s per PDF |"
              + (" baseline s per PDF | change |" if baseline else "") + "\n")
    out.write("|---|---|---|---|---|---|" + ("---|---|" if baseline else "") + "\n")
    total = {"pdf": 0, "tei": 0, "seconds": 0.0}
    base_total = {"pdf": 0, "seconds": 0.0}
    complete = True
    for dataset, entry in stats.items():
        add(total, entry)
        total["tei"] += entry["tei"]
        cells = [dataset, str(entry["pdf"]), str(entry["tei"]), str(entry["pdf"] - entry["tei"]),
                 total_seconds(entry), seconds(per_pdf(entry))]
        if baseline:
            base = baseline.get(dataset)
            if base:
                add(base_total, base)
            else:
                complete = False
            cells += [seconds(per_pdf(base)), change(per_pdf(entry), per_pdf(base))]
        out.write("| " + " | ".join(cells) + " |\n")
    if len(stats) > 1:
        cells = ["**all**", str(total["pdf"]), str(total["tei"]), str(total["pdf"] - total["tei"]),
                 total_seconds(total), seconds(per_pdf(total))]
        if baseline:
            # over the same corpora only
            base = base_total if complete else None
            cells += [seconds(per_pdf(base)), change(per_pdf(total), per_pdf(base))]
        out.write("| " + " | ".join(cells) + " |\n")
    out.write("\n")
    if baseline:
        out.write("The processing time is the one of one runner (all the shards of a corpus summed, model loading "
                  "included), compared per PDF with the baseline. The runners do not all have the same CPU: "
                  "a change of a few percent is not significant.")
        if len(stats) > 1 and not complete:
            out.write(" Some corpora have no baseline: the change over all of them is not given.")
        out.write("\n\n")
    out.write(f"- **Runners of this run:** {cpu_list(cpus)}\n")
    if baseline_cpus:
        out.write(f"- **Runners of the baseline:** {cpu_list(baseline_cpus)}\n")
    out.write("\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--stats", required=True, help="directory holding the stats-<dataset>-<shard>.json of the run")
    parser.add_argument("--baseline", help="directory of the reports artifact of the baseline run")
    args = parser.parse_args()

    stats, cpus = load_stats(args.stats)
    if not stats:
        sys.exit(f"No stats-*.json found under {args.stats}")
    baseline, baseline_cpus = load_baseline(args.baseline)
    render(stats, cpus, baseline, baseline_cpus, sys.stdout)


if __name__ == "__main__":
    main()
