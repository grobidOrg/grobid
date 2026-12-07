"""Download a PaddleX layout model (PP-DocLayout) and export it to ONNX for the layout detection
engine "onnx" of GROBID.

The output directory receives the two files the engine reads: inference.yml (labels, input size,
default threshold) and inference.onnx. By default it is grobid-home/models/<model>, where the
engine looks when layoutDetection.modelDir is empty.

Requirements (only for the export; GROBID itself does not need Python for this engine), with
Python 3.11:
    pip install -r export_layout_model-requirements.txt

Usage:
    python export_layout_model.py [--model PP-DocLayout-L] [--revision SHA] [--output DIR]

The conversion is the one PaddleX runs for its ONNX Runtime backend (Paddle2ONNX, opset 7): the
ONNX model gives the same boxes as the Paddle one.
"""

import argparse
import hashlib
import os
import shutil
import sys
import tempfile

# Hugging Face revisions of the PaddlePaddle/<model> repositories the engine was checked with, and
# the structure of their export (see structure()).
REVISIONS = {
    "PP-DocLayout-L": "ca760c3336d922ee63cdbff85003181222e3911c",
}
STRUCTURES = {
    ("PP-DocLayout-L", "ca760c3336d922ee63cdbff85003181222e3911c"): (
        "cca0172a97a7fe19c5dde0849cc63d6163a3ca8f18102776c2fb05b38ba34e28"
    ),
}

FILES = ["inference.json", "inference.pdiparams", "inference.yml"]


def structure(onnx_file):
    """Digest of the graph of an ONNX model: its nodes, in order, with their inputs and outputs,
    and the names, types and shapes of its weights, not their values.

    Paddle2ONNX folds the constants of the graph with Polygraphy and, when that fails, only logs
    a warning and writes the model unfolded: the digest tells the two apart. Weight values are
    left out because folding may round differently from one CPU architecture to another.
    """
    import onnx

    model = onnx.load(onnx_file)
    digest = hashlib.sha256()
    for node in model.graph.node:
        digest.update(("%s|%s|%s\n" % (node.op_type, ",".join(node.input), ",".join(node.output))).encode())
    for weight in sorted(model.graph.initializer, key=lambda w: w.name):
        digest.update(("%s|%d|%s\n" % (weight.name, weight.data_type, ",".join(map(str, weight.dims)))).encode())
    return digest.hexdigest()


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--model", default="PP-DocLayout-L", help="PaddleX model name (default PP-DocLayout-L)")
    parser.add_argument(
        "--revision", help="Hugging Face revision of PaddlePaddle/<model> (default: the one checked for the model)"
    )
    parser.add_argument("--output", help="output directory (default grobid-home/models/<model>)")
    args = parser.parse_args()

    revision = args.revision or REVISIONS.get(args.model)
    if revision is None:
        sys.exit("No checked revision for %s: give one with --revision" % args.model)
    output = args.output or os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "models", args.model)
    output = os.path.abspath(output)

    from huggingface_hub import snapshot_download
    import paddle2onnx

    with tempfile.TemporaryDirectory() as download:
        snapshot_download(
            repo_id="PaddlePaddle/" + args.model, revision=revision, allow_patterns=FILES, local_dir=download
        )
        missing = [f for f in FILES if not os.path.isfile(os.path.join(download, f))]
        if missing:
            sys.exit("PaddlePaddle/%s@%s has no %s" % (args.model, revision, ", ".join(missing)))

        os.makedirs(output, exist_ok=True)
        target = os.path.join(output, "inference.onnx")
        partial = target + ".partial"
        # written aside then renamed, so that an interrupted export never leaves a truncated model
        paddle2onnx.export(
            os.path.join(download, "inference.json"),
            os.path.join(download, "inference.pdiparams"),
            partial,
            opset_version=7,
        )
        expected = STRUCTURES.get((args.model, revision))
        if expected is not None:
            found = structure(partial)
            if found != expected:
                os.remove(partial)
                sys.exit(
                    "The export of %s@%s is not the checked one (graph %s, expected %s): see the warnings "
                    "of Paddle2ONNX above, and install export_layout_model-requirements.txt"
                    % (args.model, revision, found, expected)
                )
        os.replace(partial, target)
        shutil.copyfile(os.path.join(download, "inference.yml"), os.path.join(output, "inference.yml"))

    print("%s@%s exported to %s" % (args.model, revision, output))


if __name__ == "__main__":
    main()
