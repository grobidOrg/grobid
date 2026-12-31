# Copyright 2008-2026 GROBID contributors
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#     http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.

"""PP-DocLayout layout detection, run inside GROBID through JEP.

PaddleLayoutDetector executes this file in the JEP interpreter of each of its workers, then
calls grobid_layout_init() and grobid_layout_detect() with the number of the worker. Every
worker has its own model; they all share one Python process (JEP SharedInterpreter), so what
must be shared between them lives in the _grobid_layout_state module.

The pages are rendered the way the evaluated pipeline (grobid-alignment, lm-inference
local/paddle_inference.py) rendered them: poppler through pdf2image at 72 dpi, then a JPEG
round trip. The detector is sensitive to it: on PLOS documents this gives the pipeline's
boxes exactly, while pypdfium2 or poppler without JPEG move a large share of the boxes by
a few points. This needs pdf2image and the poppler utilities (pdftoppm).

The model runs either on ONNX Runtime (default) or on Paddle Inference, both through PaddleX.
They give the same boxes; ONNX Runtime is about 2.5 times faster on CPU. It needs PaddleX's
high-performance inference plugin (`paddlex --install hpi-cpu`) and Paddle2ONNX
(`paddlex --install paddle2onnx`). The Paddle model is converted to ONNX once, next to the
Paddle files (inference.onnx), the first time it is loaded.

Only the raw detector boxes are returned: grouping figure and table boxes with their
captions into typed areas is done on the Java side (LayoutRegionGrouper).
"""

import ctypes
import io
import json
import os
import signal
import sys
import types

# skip PaddleX's check of the model hosting sites at import: a server should not probe the
# network at start-up, and a model already in the cache does not need it
os.environ.setdefault("PADDLE_PDX_DISABLE_MODEL_SOURCE_CHECK", "True")

# Paddle installs its own handlers for these signals. Inside the JVM, they replace the
# handlers of the JVM, which raises SIGSEGV on purpose (implicit null checks, safepoints)
# and then dies on the first one. paddle.disable_signal_handler() does not help: it resets
# the signals to their default action, which kills the JVM as well. So the handlers in place
# before Paddle is loaded are saved, and put back whenever Paddle may have installed its own.
_PADDLE_SIGNALS = (signal.SIGSEGV, signal.SIGBUS, signal.SIGILL, signal.SIGFPE, signal.SIGABRT, signal.SIGTERM)
# opaque copy of a struct sigaction, larger than the struct on every platform
_SIGACTION_SIZE = 1024
_libc = ctypes.CDLL(None, use_errno=True)


def _save_signal_handlers():
    saved = {}
    for sig in _PADDLE_SIGNALS:
        action = ctypes.create_string_buffer(_SIGACTION_SIZE)
        if _libc.sigaction(int(sig), None, action) != 0:
            raise OSError(ctypes.get_errno(), "sigaction failed to read the handler of signal %d" % sig)
        saved[sig] = action
    return saved


def _restore_signal_handlers(saved):
    for sig, action in saved.items():
        if _libc.sigaction(int(sig), action, None) != 0:
            raise OSError(ctypes.get_errno(), "sigaction failed to restore the handler of signal %d" % sig)


# State shared by the workers. The JVM signal handlers are saved by the first worker only:
# the workers are loaded one after the other and restore the handlers after loading Paddle,
# but a later worker could otherwise save the handlers Paddle installs while another worker
# is running a prediction.
_state = sys.modules.get("_grobid_layout_state")
if _state is None:
    _state = types.ModuleType("_grobid_layout_state")
    _state.host_signal_handlers = _save_signal_handlers()
    _state.models = {}
    _state.thresholds = {}
    sys.modules["_grobid_layout_state"] = _state

import numpy as np  # noqa: E402
from paddlex import create_predictor  # noqa: E402
from pdf2image import convert_from_path  # noqa: E402
from PIL import Image  # noqa: E402

_restore_signal_handlers(_state.host_signal_handlers)

_RUNTIMES = ("onnxruntime", "paddle")


def _resolve_model_dir(model_name, model_dir):
    """The model directory: model_dir, or the model_name entry of the PaddleX model cache."""
    if model_dir:
        return model_dir
    from paddlex.inference.utils.official_models import official_models

    return str(official_models[model_name])


def _ensure_onnx_model(model_dir):
    """Convert the Paddle model of model_dir to ONNX (model_dir/inference.onnx) if not done yet.

    PaddleX converts on its own, but by calling the paddlex and paddle2onnx command-line tools,
    which need not be on the PATH of the JVM: the Python API of Paddle2ONNX does the same
    conversion (identical graph and weights).
    """
    from paddlex.inference.utils.model_paths import get_model_paths

    paths = get_model_paths(model_dir)
    if "onnx" in paths:
        return
    if "paddle" not in paths:
        raise RuntimeError("No Paddle inference model (inference.json or .pdmodel, .pdiparams) in %s" % model_dir)
    try:
        import paddle2onnx
    except ImportError as e:
        raise RuntimeError(
            "The onnxruntime layout detection runtime needs Paddle2ONNX to convert the model: "
            "run `paddlex --install paddle2onnx` in the Python environment of GROBID"
        ) from e
    model_file, params_file = paths["paddle"]
    target = os.path.join(model_dir, "inference.onnx")
    partial = target + ".partial"
    # written aside then renamed, so that an interrupted conversion never leaves a truncated model
    paddle2onnx.export(str(model_file), str(params_file), partial, opset_version=7)
    os.replace(partial, target)


def _create_model(model_name, model_dir, runtime, threads):
    if runtime == "paddle":
        # through PaddleOCR, whose CPU defaults (oneDNN, threads) the evaluation was run with
        from paddleocr import LayoutDetection

        return LayoutDetection(model_name=model_name, model_dir=model_dir)
    try:
        import ultra_infer  # noqa: F401
    except ImportError as e:
        raise RuntimeError(
            "The onnxruntime layout detection runtime needs the PaddleX high-performance inference "
            "plugin: run `paddlex --install hpi-cpu` in the Python environment of GROBID, or set "
            "layoutDetection.runtime to paddle"
        ) from e
    model_dir = _resolve_model_dir(model_name, model_dir)
    _ensure_onnx_model(model_dir)
    backend_config = {"cpu_num_threads": threads} if threads > 0 else {}
    return create_predictor(
        model_name=model_name,
        model_dir=model_dir,
        device="cpu",
        use_hpip=True,
        hpi_config={
            "backend": "onnxruntime",
            "backend_config": backend_config,
            "auto_config": False,
            "auto_paddle2onnx": False,
        },
    )


def grobid_layout_init(worker, model_name, model_dir, threshold, runtime, threads):
    """Load the model of a worker.

    model_dir empty: PaddleX resolves model_name in its model cache. runtime: onnxruntime or
    paddle. threads: ONNX Runtime threads of this worker, 0 for the PaddleX default (10).
    Returns the device the model runs on: "cpu" for onnxruntime, the default device of Paddle
    (which PaddleOCR takes, e.g. "cpu" or "gpu:0") for paddle.
    """
    if runtime not in _RUNTIMES:
        raise ValueError("Unknown layout detection runtime %r, expected one of %s" % (runtime, ", ".join(_RUNTIMES)))
    try:
        _state.models[worker] = _create_model(model_name, model_dir or None, runtime, threads)
    finally:
        _restore_signal_handlers(_state.host_signal_handlers)
    _state.thresholds[worker] = threshold if threshold and threshold > 0 else None
    if runtime == "paddle":
        import paddle

        return str(paddle.device.get_device())
    return "cpu"


def grobid_layout_release(worker):
    _state.models.pop(worker, None)


def _render_pages(pdf_path, dpi):
    """Every page of the PDF as a BGR array (the channel order PaddleX expects)."""
    pages = []
    for image in convert_from_path(pdf_path, dpi=dpi):
        buffer = io.BytesIO()
        image.save(buffer, "JPEG")
        buffer.seek(0)
        rgb = np.asarray(Image.open(buffer).convert("RGB"))
        pages.append(np.ascontiguousarray(rgb[:, :, ::-1]))
    return pages


def grobid_layout_detect(worker, pdf_path, dpi, batch_size):
    """Detect the layout regions of every page of pdf_path.

    Returns a JSON list of {page, label, score, x, y, width, height}, page 1-based,
    coordinates in PDF points with the origin at the top-left corner of the page.
    """
    model = _state.models.get(worker)
    if model is None:
        raise RuntimeError("grobid_layout_init() was not called for worker %d" % worker)
    pages = _render_pages(pdf_path, dpi)
    if not pages:
        return "[]"
    options = {"batch_size": batch_size, "layout_nms": True}
    if _state.thresholds[worker] is not None:
        options["threshold"] = _state.thresholds[worker]
    try:
        results = list(model.predict(pages, **options))
    finally:
        _restore_signal_handlers(_state.host_signal_handlers)
    scale = 72.0 / dpi
    regions = []
    for page_number, result in enumerate(results, 1):
        for box in result["boxes"]:
            x1, y1, x2, y2 = (float(v) * scale for v in box["coordinate"])
            regions.append(
                {
                    "page": page_number,
                    "label": box["label"],
                    "score": float(box["score"]),
                    "x": x1,
                    "y": y1,
                    "width": x2 - x1,
                    "height": y2 - y1,
                }
            )
    return json.dumps(regions)
