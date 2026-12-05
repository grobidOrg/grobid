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

PaddleLayoutDetector executes this file once in its JEP interpreter, then calls
grobid_layout_init() and grobid_layout_detect().

The pages are rendered the way the evaluated pipeline (grobid-alignment, lm-inference
local/paddle_inference.py) rendered them: poppler through pdf2image at 72 dpi, then a JPEG
round trip. The detector is sensitive to it: on PLOS documents this gives the pipeline's
boxes exactly, while pypdfium2 or poppler without JPEG move a large share of the boxes by
a few points. This needs pdf2image and the poppler utilities (pdftoppm).

Only the raw detector boxes are returned: grouping figure and table boxes with their
captions into typed areas is done on the Java side (LayoutRegionGrouper).
"""

import ctypes
import io
import json
import os
import signal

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


_host_signal_handlers = _save_signal_handlers()

import numpy as np  # noqa: E402
from paddleocr import LayoutDetection  # noqa: E402
from pdf2image import convert_from_path  # noqa: E402
from PIL import Image  # noqa: E402

_restore_signal_handlers(_host_signal_handlers)

_grobid_layout_model = None
_grobid_layout_threshold = None


def grobid_layout_init(model_name, model_dir, threshold):
    """Load the detector. model_dir empty: PaddleX resolves model_name in its model cache."""
    global _grobid_layout_model, _grobid_layout_threshold
    kwargs = {"model_name": model_name}
    if model_dir:
        kwargs["model_dir"] = model_dir
    _grobid_layout_model = LayoutDetection(**kwargs)
    _restore_signal_handlers(_host_signal_handlers)
    _grobid_layout_threshold = threshold if threshold and threshold > 0 else None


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


def grobid_layout_detect(pdf_path, dpi, batch_size):
    """Detect the layout regions of every page of pdf_path.

    Returns a JSON list of {page, label, score, x, y, width, height}, page 1-based,
    coordinates in PDF points with the origin at the top-left corner of the page.
    """
    if _grobid_layout_model is None:
        raise RuntimeError("grobid_layout_init() was not called")
    pages = _render_pages(pdf_path, dpi)
    if not pages:
        return "[]"
    options = {"batch_size": batch_size, "layout_nms": True}
    if _grobid_layout_threshold is not None:
        options["threshold"] = _grobid_layout_threshold
    try:
        results = _grobid_layout_model.predict(pages, **options)
    finally:
        _restore_signal_handlers(_host_signal_handlers)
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
