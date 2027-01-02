#!/usr/bin/env python3
"""
Download one end-to-end evaluation corpus, or one shard of it, from the Hugging Face dataset.

The dataset holds one directory per corpus and, under it, one directory per article (see
doc/End-to-end-evaluation.md). Articles are sorted by name and dealt round-robin, so the
shards of a corpus are disjoint, cover it entirely and are the same on every run.

    fetch_dataset.py --dataset PMC_sample_1943 --output data --shard 0 --shards 4
    fetch_dataset.py --dataset PMC_sample_1943 --output data --content gold
    fetch_dataset.py --repo sciencialab/pdfs-arxiv-author-affiliations --dataset COMET_arxiv_1091 --output data

The arXiv corpus is in a private dataset: HF_TOKEN must hold a token that can read it
(the workflow passes its secret HF_TOKEN_COMET).

The corpora of PARQUET_CORPORA (Open Research Europe, SciELO Preprints and SciELO Brazil,
published by elifepathways) are read instead from the test split of their own dataset, at a
pinned release: one parquet row per document, holding the PDF and its JATS. --repo and --revision
do not apply to them. The translations the JATS carries as <sub-article article-type="translation">
are removed from the gold, because the PDF holds only the main article.

    fetch_dataset.py --dataset ORE_94 --output data

The LLaMore corpus (footnotes of law and humanities articles, for the flavor article/footnotes-refs)
is read from the private dataset Llamore/first_love, as its PDFs cannot be redistributed: HF_TOKEN
must hold a token that can read it (the workflow passes its secret HF_TOKEN_LLAMORE). The gold and
the PDFs are checked against their known checksums. --repo and --revision do not apply to it.

    fetch_dataset.py --dataset LLaMore_5 --output data

The files land under <output>/<dataset>/<article>/, the layout `jatsEval` expects.
"""

import argparse
import hashlib
import os
import random
import re
import shutil
import sys
import time
from collections import defaultdict
from concurrent.futures import ThreadPoolExecutor

from huggingface_hub import HfApi, hf_hub_download
from huggingface_hub.errors import RemoteEntryNotFoundError, RepositoryNotFoundError, RevisionNotFoundError

DEFAULT_REPO = "sciencialab/grobid-evaluation"
# corpus directory -> (dataset, release tag, split directory) of the corpora published as parquet
# files: the held-out test split, whose `xml` column is the JATS as corrected by the publishers of
# the dataset. The corpus names avoid "elife", "pmc", "plos" and "biorxiv", which select scoring
# rules in EndToEndEvaluation.
PARQUET_CORPORA = {
    "ORE_94": ("elifepathways/sciencebeam-dataset-ore", "v2.0.0", "pdf-jats/test"),
    "SciELO-preprints_209": ("elifepathways/sciencebeam-dataset-scielo-preprints", "v3.0.0", "pdf-jats/test"),
    "SciELO-BR_133": ("elifepathways/sciencebeam-dataset-scielo-br", "v4.0.0", "pdf-jats/test"),
}
# a private dataset: one row per article, the PDF in the column "pdf", the gold in the column "gold"
LLAMORE_CORPUS = "LLaMore_5"
LLAMORE_DATASET = "Llamore/first_love"
LLAMORE_PARQUET = "data/train-00000-of-00001.parquet"
# the first revision that exists is used: the pull request that added the gold, then main
LLAMORE_REVISIONS = ("refs/pr/1", "main")
# The articles and the SHA-256 of their gold and of their PDF. Both revisions can move: the
# content is checked instead of pinned.
LLAMORE_ARTICLES = {
    "10.1111_1467-6478.00057": {
        "gold": "122fe0a85400bd16283d1744c510abf10d9224d374910404fa5618b1bbeeb397",
        "pdf": "e8e34a472b6bfd621ed28bf287aae44ea3859efd5ae5f038f5d1aacd5f639e12",
    },
    "10.1111_1467-6478.00080": {
        "gold": "ebb288b0f8087a9d82442f06ad92448d5defaf465888567041be1e8f69a09f79",
        "pdf": "8414438ccd98ec17084729a55ca2ad6409a5b54c4c4e87f461e3721b0934f57e",
    },
    "10.12946__rg01__232-236": {
        "gold": "0a49cf152030aad6c81baf96c43a0bb2fe48f18e76408646b994bd12e91dab39",
        "pdf": "dcd37d4f1528b7e353eabe2a8c75f8c4fb85cd6ed007af0bf2286fb49990099e",
    },
    "10.1515_zfrs-1980-0103": {
        "gold": "be739e324e450facbb53569d5ca8dd2f47255d08a5686a37d9d9bfffeee6dd5d",
        "pdf": "4c990252e42cfa51a08267095ff06be7b6a705e883d3aa9839b4c89358687364",
    },
    "10.1515_zfrs-1980-0104": {
        "gold": "172d6fab74652227252aaa8f670ddd1b670199859610180bc18ab2f9dfaa970c",
        "pdf": "183917a2e4c6a7498400af288d6e6128f0c08a2373568322d2521288a51a71c7",
    },
}
# opening and closing tags of the JATS sub-articles, and the attribute of a translation
SUB_ARTICLE_TAG = re.compile(r"<(/?)sub-article\b([^>]*)>")
TRANSLATION = re.compile(r"""\barticle-type\s*=\s*["']translation["']""")
# how long a download waits, in total, for the Hugging Face rate limits to reset
RATE_LIMIT_WAIT = 60 * 60


def is_pdf(name):
    return name.lower().endswith(".pdf")


def is_gold(name):
    """Mirror of the gold file selection in EndToEndEvaluation."""
    if name.endswith(".nxml") or name.endswith(".pub2tei.tei.xml"):
        return True
    # the JSON gold records of the arXiv corpus, scored by score_arxiv.py and not by jatsEval
    if name.endswith(".gold.json"):
        return True
    # bioRxiv, PLOS and eLife JATS files have a plain .xml extension; the output of
    # the tools under evaluation (GROBID TEI, pdfx) must not be taken for gold data
    return name.endswith(".xml") and not name.endswith(".tei.xml") and not name.endswith(".pdfx.xml")


def list_articles(api, repo, revision, dataset):
    """Return {article directory: [file path in repo, ...]} for a corpus."""
    articles = defaultdict(list)
    for entry in api.list_repo_tree(
        repo, path_in_repo=dataset, recursive=True, repo_type="dataset", revision=revision
    ):
        if not hasattr(entry, "size"):
            # a directory
            continue
        parts = entry.path.split("/")
        if len(parts) < 3:
            # a file directly under the corpus directory (e.g. a readme), not an article
            continue
        articles[parts[1]].append(entry.path)
    return articles


def rate_limit_reset(error):
    """Seconds until the rate limit of a 429 response resets, None for any other error."""
    # hf_hub_download raises a 429 on the metadata request as the cause of a LocalEntryNotFoundError
    while error is not None and getattr(error, "response", None) is None:
        error = error.__cause__
    response = getattr(error, "response", None)
    if response is None or response.status_code != 429:
        return None
    # e.g. RateLimit: "resolvers";r=0;t=55
    match = re.search(r"\bt=(\d+)", response.headers.get("RateLimit", ""))
    if match:
        return int(match.group(1))
    retry_after = response.headers.get("Retry-After", "")
    return int(retry_after) if retry_after.isdigit() else 60


def with_retries(what, call, deadline, attempts=5, fatal=()):
    """
    Return call(), waiting for the rate limits to reset until `deadline` (time.monotonic()).
    The `fatal` exceptions are not retried.
    """
    attempt = 0
    while True:
        try:
            return call()
        except fatal:
            raise
        except Exception as e:
            reset = rate_limit_reset(e)
            if reset is not None:
                # the limit is shared with the other requests: they all wait for the same reset,
                # spread over a few seconds so as not to hit it again together
                delay = reset + random.uniform(1, 10)
                if time.monotonic() + delay > deadline:
                    raise
                print(f"Rate limited on {what}, retrying in {delay:.0f}s", file=sys.stderr)
            else:
                # network errors
                attempt += 1
                if attempt == attempts:
                    raise
                delay = 5 * 2 ** (attempt - 1)
                print(f"{what} failed ({e}), retrying in {delay}s", file=sys.stderr)
            time.sleep(delay)


def download(repo, revision, path, output, deadline):
    return with_retries(
        f"download of {path}",
        lambda: hf_hub_download(repo, path, repo_type="dataset", revision=revision, local_dir=output),
        deadline,
    )


def article_name(document_id):
    """Directory and file name of a document, from its opaque id."""
    name = re.sub(r"[^A-Za-z0-9._-]", "_", document_id)
    if name in ("", ".", ".."):
        raise ValueError(f"Document id {document_id!r} gives no usable file name")
    return name


def strip_translations(xml):
    """
    Remove the <sub-article article-type="translation"> elements, nested sub-articles included,
    from a JATS document, leaving the rest of the text untouched. Returns the text and the number
    of translations removed.
    """
    kept = []
    position = 0
    start = None
    depth = 0
    removed = 0
    for tag in SUB_ARTICLE_TAG.finditer(xml):
        closing = tag.group(1) == "/"
        empty = tag.group(2).rstrip().endswith("/")
        if start is None:
            if closing or not TRANSLATION.search(tag.group(2)):
                continue
            if empty:
                kept.append(xml[position : tag.start()])
                position = tag.end()
                removed += 1
                continue
            start = tag.start()
            depth = 1
        elif closing:
            depth -= 1
            if depth == 0:
                kept.append(xml[position:start])
                position = tag.end()
                start = None
                removed += 1
        elif not empty:
            depth += 1
    if start is not None:
        raise ValueError("Unclosed <sub-article article-type=\"translation\">")
    kept.append(xml[position:])
    return "".join(kept), removed


def fetch_parquet_corpus(args, deadline):
    """Write one shard of a corpus of PARQUET_CORPORA under <output>/<dataset>/<article>/."""
    import pyarrow.parquet as pq

    repo, revision, split = PARQUET_CORPORA[args.dataset]
    api = HfApi()
    files = with_retries(
        f"listing of {repo}@{revision}/{split}",
        lambda: sorted(
            entry.path
            for entry in api.list_repo_tree(repo, path_in_repo=split, repo_type="dataset", revision=revision)
            if entry.path.endswith(".parquet")
        ),
        deadline,
    )
    if not files:
        sys.exit(f"No parquet file under {split} in {repo}@{revision}")

    cache = os.path.join(args.output, f".parquet-{args.dataset}")
    with ThreadPoolExecutor(max_workers=args.workers) as executor:
        local_files = list(executor.map(lambda path: download(repo, revision, path, cache, deadline), files))

    # the shards are dealt over the sorted names, as for the other corpora
    names = {}
    for local in local_files:
        for document_id in pq.read_table(local, columns=["id"]).column("id").to_pylist():
            name = article_name(document_id)
            if name in names:
                sys.exit(f"Documents {names[name]!r} and {document_id!r} of {repo} map to the same name {name}")
            names[name] = document_id
    if not names:
        sys.exit(f"No document in {split} of {repo}@{revision}")
    selected = {names[name] for i, name in enumerate(sorted(names)) if i % args.shards == args.shard}

    print(
        f"{args.dataset}: {repo}@{revision}, shard {args.shard + 1}/{args.shards}, "
        f"{len(selected)} of {len(names)} articles"
    )

    columns = ["id", "xml"] + (["pdf"] if args.content == "all" else [])
    written = 0
    stripped = 0
    for local in local_files:
        parquet = pq.ParquetFile(local)
        # one row group at a time: the PDFs of a split take hundreds of MB
        for group in range(parquet.num_row_groups):
            for row in parquet.read_row_group(group, columns=columns).to_pylist():
                if row["id"] not in selected:
                    continue
                name = article_name(row["id"])
                if not row["xml"] or (args.content == "all" and not row["pdf"]):
                    sys.exit(f"Document {row['id']!r} of {repo} has no PDF or no XML")
                directory = os.path.join(args.output, args.dataset, name)
                os.makedirs(directory, exist_ok=True)
                try:
                    xml, removed = strip_translations(row["xml"])
                except ValueError as error:
                    sys.exit(f"Document {row['id']!r} of {repo}: {error}")
                stripped += removed > 0
                with open(os.path.join(directory, name + ".xml"), "w", encoding="utf-8") as f:
                    f.write(xml)
                if args.content == "all":
                    with open(os.path.join(directory, name + ".pdf"), "wb") as f:
                        f.write(row["pdf"])
                written += 1
    if written != len(selected):
        sys.exit(f"Wrote {written} of the {len(selected)} articles of the shard")
    # the parquet files hold the PDFs a second time
    shutil.rmtree(cache)

    if stripped:
        print(f"Translations removed from the JATS of {stripped} articles")

    print(f"Written under {os.path.join(args.output, args.dataset)}")


def download_llamore(deadline):
    """Return the parquet file of the LLaMore corpus and its revision, the first of LLAMORE_REVISIONS that exists."""
    for revision in LLAMORE_REVISIONS:
        try:
            parquet = with_retries(
                f"download of {LLAMORE_PARQUET}",
                lambda revision=revision: hf_hub_download(
                    LLAMORE_DATASET, LLAMORE_PARQUET, repo_type="dataset", revision=revision
                ),
                deadline,
                # trying again changes nothing
                fatal=(RepositoryNotFoundError, RevisionNotFoundError, RemoteEntryNotFoundError),
            )
            return parquet, revision
        except RevisionNotFoundError:
            print(f"No revision {revision} in the dataset {LLAMORE_DATASET}", file=sys.stderr)
        except RepositoryNotFoundError:
            sys.exit(
                f"The dataset {LLAMORE_DATASET} does not exist or HF_TOKEN cannot read it: "
                "it is private, give a token with read access to it"
            )
        except RemoteEntryNotFoundError:
            sys.exit(f"No {LLAMORE_PARQUET} in the dataset {LLAMORE_DATASET} at {revision}")
    sys.exit(f"The dataset {LLAMORE_DATASET} has none of the revisions {', '.join(LLAMORE_REVISIONS)}")


def fetch_llamore_corpus(args, deadline):
    """Write one shard of the LLaMore corpus under <output>/<dataset>/<article>/."""
    import pyarrow.parquet as pq

    selected = [name for i, name in enumerate(sorted(LLAMORE_ARTICLES)) if i % args.shards == args.shard]
    parquet, revision = download_llamore(deadline)
    source = f"the dataset {LLAMORE_DATASET} at {revision}"
    print(
        f"{args.dataset}: {LLAMORE_DATASET} at {revision}, shard {args.shard + 1}/{args.shards}, "
        f"{len(selected)} of {len(LLAMORE_ARTICLES)} articles"
    )
    if "gold" not in pq.read_schema(parquet).names:
        sys.exit(f"{LLAMORE_PARQUET} has no column gold in {source}")
    rows = {row["pdf"]["path"]: row for row in pq.read_table(parquet, columns=["pdf", "gold"]).to_pylist()}

    for name in selected:
        row = rows.get(name + ".pdf")
        if row is None:
            sys.exit(f"No article {name} in {source}")
        # not a JATS file: jatsEval would take a plain .xml for its gold data
        files = [("gold", ".llamore.tei.xml", (row["gold"] or "").encode("utf-8"))]
        if args.content == "all":
            files.append(("pdf", ".pdf", row["pdf"]["bytes"] or b""))
        directory = os.path.join(args.output, args.dataset, name)
        os.makedirs(directory, exist_ok=True)
        for column, suffix, content in files:
            checksum = hashlib.sha256(content).hexdigest()
            if checksum != LLAMORE_ARTICLES[name][column]:
                sys.exit(
                    f"The {column} of {name} in {source} is not the expected one: the scores would not be "
                    "comparable with those of the earlier runs. To use it, set its checksum in LLAMORE_ARTICLES: "
                    f"{checksum}"
                )
            with open(os.path.join(directory, name + suffix), "wb") as file:
                file.write(content)
    print(f"Written under {os.path.join(args.output, args.dataset)}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument(
        "--dataset",
        required=True,
        help=f"corpus directory in the dataset, e.g. PMC_sample_1943, a corpus of PARQUET_CORPORA or {LLAMORE_CORPUS}",
    )
    parser.add_argument("--output", required=True, help="directory under which <dataset>/ is created")
    parser.add_argument("--repo", default=DEFAULT_REPO, help=f"Hugging Face dataset (default: {DEFAULT_REPO})")
    parser.add_argument("--revision", default="main", help="branch, tag or commit of the dataset (default: main)")
    parser.add_argument("--shard", type=int, default=0, help="index of the shard to download (default: 0)")
    parser.add_argument("--shards", type=int, default=1, help="number of shards the corpus is split into (default: 1)")
    parser.add_argument(
        "--content",
        choices=["all", "gold"],
        default="all",
        help="'all' downloads the PDF and the gold data, 'gold' only the gold data (default: all)",
    )
    parser.add_argument("--workers", type=int, default=8, help="parallel downloads (default: 8)")
    args = parser.parse_args()

    if args.shards < 1 or not 0 <= args.shard < args.shards:
        parser.error(f"--shard must be in [0, {args.shards}), got {args.shard}")

    deadline = time.monotonic() + RATE_LIMIT_WAIT
    if args.dataset in PARQUET_CORPORA:
        fetch_parquet_corpus(args, deadline)
        return
    if args.dataset == LLAMORE_CORPUS:
        fetch_llamore_corpus(args, deadline)
        return

    api = HfApi()
    articles = with_retries(
        f"listing of {args.dataset}", lambda: list_articles(api, args.repo, args.revision, args.dataset), deadline
    )
    if not articles:
        sys.exit(f"No article found under {args.dataset} in {args.repo}@{args.revision}")

    selected = [name for i, name in enumerate(sorted(articles)) if i % args.shards == args.shard]

    files = []
    for name in selected:
        for path in articles[name]:
            basename = os.path.basename(path)
            if is_gold(basename) or (args.content == "all" and is_pdf(basename)):
                files.append(path)

    print(
        f"{args.dataset}: shard {args.shard + 1}/{args.shards}, "
        f"{len(selected)} of {len(articles)} articles, {len(files)} files"
    )

    with ThreadPoolExecutor(max_workers=args.workers) as executor:
        list(executor.map(lambda path: download(args.repo, args.revision, path, args.output, deadline), files))

    print(f"Downloaded under {os.path.join(args.output, args.dataset)}")


if __name__ == "__main__":
    main()
