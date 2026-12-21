# Typed Areas API Documentation

The `typedAreas` parameter lets you give GROBID the regions of the pages that hold figures, tables, or text to leave out, typically found by a layout detector. GROBID builds one figure or one table from each region, attaches the captions it finds around them, and keeps their text out of the paragraphs.

## Overview

Each area has a type:
- **`figure`** - one figure: its text goes to the figure model, the graphics inside it become the figure graphics
- **`table`** - one table: its text goes to the table model
- **`ignore`** - text left out of the body and the annex
- **`paratext`** - the same as `ignore`, for running headers, footers and page numbers

## Supported Endpoints

The `typedAreas` parameter is accepted by:

- `POST /api/processFulltextDocument`
- `POST /api/processFulltextAssetDocument`
- `POST /api/processHeaderDocument` and `POST /api/processHeaderFundingDocument`: the parameter is accepted, but the header result does not use the areas at the moment

## Request Format

### Parameter Specification

| Parameter | Type | Required | Description |
|-----------|------|----------|-------------|
| `typedAreas` | string (JSON) | No | JSON array of area specifications |

### JSON Structure

```json
[
  {
    "page": 1,
    "x": 100.0,
    "y": 200.0,
    "width": 300.0,
    "height": 150.0,
    "type": "figure"
  },
  {
    "page": 1,
    "x": 450.0,
    "y": 200.0,
    "width": 250.0,
    "height": 200.0,
    "type": "table"
  },
  {
    "page": 1,
    "x": 50.0,
    "y": 500.0,
    "width": 500.0,
    "height": 100.0,
    "type": "ignore"
  }
]
```

### Field Descriptions

- **`page`** (integer, required): Page number (1-based, following PDF convention)
- **`x`** (number, required): X-coordinate of upper-left corner in points
- **`y`** (number, required): Y-coordinate of upper-left corner in points
- **`width`** (number, required): Width of the area in points
- **`height`** (number, required): Height of the area in points
- **`type`** (string, required): Area type - `"figure"`, `"table"`, `"ignore"`, or `"paratext"`

## How Figures and Tables Are Processed

### 1. Text of the areas

The segmentation of the document is unchanged: it still sees every page as a whole. Afterwards, each token is given to the area whose box it intersects; when areas overlap, the first one in the list wins, and the spaces between two tokens of the same area belong to that area. These tokens are taken out of the body and the annex, so the fulltext model never reads them: the text of a figure or a table no longer leaks into the paragraphs. The header and the bibliographical references are not affected.

### 2. One figure per figure area

- The text of the area, if any, is labelled by the figure model: head, label, caption (`figDesc`).
- The graphics of the PDF that intersect the area (bitmaps and vector graphics) become the graphics of the figure. When GROBID extracts no graphic there, the area itself is used as the graphic, so a figure is never lost because its artwork could not be extracted.
- An area without any text gives a figure made of its graphic only, which a caption found outside the area can then complete (see step 4).

### 3. One table per table area

- The text of the area is labelled by the table model: head, label, caption, rows and cells, notes.
- An area is always exactly one table: a row that the model takes for the caption of a new table is kept as a row of this one.
- The table is kept even when the model finds no caption in it.

### 4. Captions found around the areas

The fulltext model still runs on the rest of the body and the annex, and it can find figure and table captions there, typically when the area drawn around a figure or a table does not include its caption. Each such caption is attached to an area of the same kind (figure or table):

1. A caption starting with a label ("Figure 3.", "Table S2:") joins the area directly above or below it that has no caption yet, or has the same label.
2. "Figure 3 continued" joins figure 3, wherever it is.
3. When the labelled captions left are exactly as many as the areas still without a caption, as in a list of figure legends gathered at the end of the article, they are given to those areas in order.
4. A caption without a label joins the area directly below it, or the one above it when that one has no caption. At the top of a page, text as wide as a caption cut at the bottom of the previous page is taken as the end of that caption.
5. A caption that joins no area goes back to the text, as paragraphs: one paragraph per block of text in the PDF.

A figure or table found by the fulltext model across a page break is split there, and each part goes through these steps on its own.

These steps only run for the kinds that have areas: without any `figure` area, the figures found by the fulltext model are kept as usual, and likewise for tables.

Figures that the layout detector missed can still be recovered: a labelled caption can also join a large bitmap of the PDF lying outside every area (step 1), which then becomes a figure. Small images such as logos and icons, and images covering the whole page, are never taken.

When a caption is attached this way, its label is read once: it fills `<head>` and `<label>` and is not repeated in `<figDesc>`. The "Figure N continued on next page" lines printed at the bottom of a page are removed from the captions and the table notes.

### 5. Panels of one figure

A layout detector often gives each panel of a multi-panel figure its own area. Two figure areas on the same page are taken as panels of one figure when they share a graphic, or when they are side by side or one above the other with nothing printed between them: no text and no other figure. Panels are separated by white space only, while two figures are separated by a caption or by text. The panels become one figure, the one holding the caption, with all their graphics. A figure never gets two captions: two captions mean two figures.

### 6. Order and placement

- Each figure and table goes to `<body>` or `<back>` according to where it is printed: before or after the start of the annex.
- Figures and tables are put in reading order and numbered in that order (`fig_0`, `fig_1`, ..., `tab_0`, ...): every one has an `xml:id` that the callouts in the text can point to.
- A captionless figure lying where a captioned figure already is gets dropped as a duplicate.

### Ignore and paratext areas

- Their text is left out of the body and the annex, and is not output anywhere.
- `paratext` behaves exactly like `ignore`; the type only says what the text is (running headers, footers, page numbers, marginalia).

## Coordinate System

The coordinate system follows PDF conventions:

```
(0,0) +----------------------→ X (points)
      |
      |
      ↓ Y (points)
```

- **Origin**: Upper-left corner of the page
- **Units**: Points (1/72 inch ≈ 0.353 mm)
- **Page numbering**: 1-based (first page is page 1)

## Usage Examples

### cURL Examples

**Figures and tables:**
```bash
curl -v -H "Accept: application/xml" \
  --form input=@./document.pdf \
  --form typedAreas='[
    {"page": 1, "x": 100, "y": 200, "width": 300, "height": 150, "type": "figure"},
    {"page": 1, "x": 450, "y": 200, "width": 250, "height": 200, "type": "table"}
  ]' \
  localhost:8070/api/processFulltextDocument
```

**A figure, and a footer left out:**
```bash
curl -v -H "Accept: application/xml" \
  --form input=@./document.pdf \
  --form consolidateHeader=1 \
  --form typedAreas='[
    {"page": 1, "x": 50, "y": 750, "width": 500, "height": 50, "type": "ignore"},
    {"page": 2, "x": 100, "y": 100, "width": 400, "height": 300, "type": "figure"}
  ]' \
  localhost:8070/api/processFulltextDocument
```

### Using a JSON File

For complex area definitions, store them in a JSON file and pass it to curl:

**Create `typed_areas.json`:**
```json
[
  {"page": 1, "x": 100, "y": 200, "width": 300, "height": 150, "type": "figure"},
  {"page": 1, "x": 450, "y": 200, "width": 250, "height": 200, "type": "table"},
  {"page": 1, "x": 50, "y": 750, "width": 500, "height": 30, "type": "ignore"}
]
```

**Pass the file content as the form field value:**
```bash
curl -v -H "Accept: application/xml" \
  --form input=@./document.pdf \
  --form "typedAreas=$(cat typed_areas.json)" \
  localhost:8070/api/processFulltextDocument
```

## Error Handling

### Common Error Scenarios

**Not a JSON array:**
```json
// Invalid - missing quotes around type
{"page": 1, "x": 100, "y": 200, "width": 300, "height": 150, type: figure}
```
**Behavior**: Treated as if `typedAreas` were omitted: the document is processed without typed areas and the error is logged

**Invalid area type:**
```json
// Invalid - unsupported area type
[{"page": 1, "x": 100, "y": 200, "width": 300, "height": 150, "type": "diagram"}]
```
**Behavior**: HTTP 400 listing the rejected entries (e.g. `[0] Unknown area type: diagram`); the other areas are not applied either

**Missing required fields:**
```json
// Invalid - missing type field
[{"page": 1, "x": 100, "y": 200, "width": 300, "height": 150}]
```
**Behavior**: HTTP 400 listing the rejected entries (e.g. `[0] missing required 'type' field`)

**Coordinates outside the page:**
```json
// Accepted - not checked against the page size
[{"page": 1, "x": -100, "y": 200, "width": 300, "height": 150, "type": "figure"}]
```
**Behavior**: The area affects the tokens it intersects; the part outside the page matches nothing

### Response Status Codes

| Status Code | Description |
|-------------|-------------|
| 200 | Successful processing with typed areas |
| 204 | Processing completed but no content extracted |
| 400 | Invalid request: a typed area with an unknown type or a missing field, missing parameters |
| 500 | Internal server error during processing |
| 503 | Service unavailable (all threads in use) |

## Integration with Existing Workflow

### Combining with Other Parameters

Typed areas combine with the other parameters of the endpoint:

```bash
curl -v -H "Accept: application/xml" \
  --form input=@./document.pdf \
  --form typedAreas='[{"page": 1, "x": 100, "y": 200, "width": 300, "height": 150, "type": "figure"}]' \
  --form consolidateHeader=1 \
  --form consolidateCitations=1 \
  --form segmentSentences=1 \
  --form generateIDs=1 \
  --form teiCoordinates=figure,table \
  localhost:8070/api/processFulltextDocument
```

### TEI Output Structure

Figures and tables from typed areas are output like any other figure and table: nothing in the TEI marks that a given figure or table comes from an area.

Where the typed areas of the document come from is written once, at the end of the processing parameters in the TEI header (`teiHeader/encodingDesc/appInfo/application/label[@type="parameters"]`), as `typedAreas=`:

| Value | Meaning |
|---|---|
| `none` | no typed areas in the request, and no layout detection configured |
| `request (5 areas)` | the typed areas given with the request; the layout detection does not run then |
| `detected (onnx; PP-DocLayout-L; cuda; 6 areas)` | the areas found by the [built-in layout detection](#built-in-layout-detection): engine, model, device (`cpu` or `cuda`) and the number of areas |

```xml
<label type="parameters">startPage=-1, endPage=-1, ..., flavor=null, debugLabelingCollector=disabled, typedAreas=detected (onnx; PP-DocLayout-L; cpu; 6 areas)</label>
```

Only the full text processing writes it; the header-only endpoints do not use typed areas.

```xml
<figure xml:id="fig_0" coords="...">
    <head>Figure 1 .</head>
    <label>1</label>
    <figDesc>Relative levels in gill homogenates. The data represent the mean with standard error.</figDesc>
    <graphic coords="6,0.00,23.05,660.60,910.80" type="vector"/>
</figure>

<figure type="table" xml:id="tab_0" coords="...">
    <head>Table 1 .</head>
    <label>1</label>
    <figDesc>Stability of Ag in the exposure media.</figDesc>
    <table coords="...">
        <row><cell>Ag Form</cell><cell>Dissolved Ag 1 h (µg/L)</cell></row>
        <!-- ... -->
    </table>
</figure>
```

## Practical Notes

1. **One area per figure or table**: panels split into several areas are merged back (see above), but two figures in one area stay one figure.
2. **Caption inside or outside**: an area may include the caption or not; when it does not, the caption is attached from the surrounding text.
3. **Overlapping areas**: a token belongs to the first area of the list that contains it.
4. **Cost**: the figure and table models run once per area, on top of the usual processing.

## Built-in Layout Detection

Instead of sending `typedAreas` with each request, GROBID can detect them itself with a
PaddleX layout model (PP-DocLayout). When it is enabled, every fulltext request that carries no
`typedAreas` gets the areas found by the detector; a request that carries `typedAreas` keeps its
own. Two engines run the same model and give the same boxes:

- `onnx` (recommended): the model exported to ONNX, run in Java with ONNX Runtime. No Python;
  the pages are rendered by poppler's `pdftoppm`.
- `paddle`: PaddleX called in the GROBID process through JEP, in the Python environment of DeLFT.

```yaml
grobid:
  layoutDetection:
    engine: "onnx"             # "none" (default) disables it, "paddle" runs PaddleX through JEP
    modelName: "PP-DocLayout-L"
    modelDir:                  # empty: onnx grobid-home/models/<modelName>, paddle the PaddleX cache
    pdftoppm: "pdftoppm"       # engine onnx: poppler's page renderer
    device: "auto"             # engine onnx: "auto", "cpu" or "cuda", see below
    runtime: "onnxruntime"     # engine paddle: "onnxruntime" or "paddle"
    threads: 0                 # ONNX Runtime threads per inference, 0: default
    dpi: 72
    batchSize: 8
    threshold: 0               # 0 keeps the model default
    workers: 1                 # onnx: concurrent inferences; paddle: detector instances
```

The detector boxes become typed areas as follows:

- `image`, `chart` and `figure` boxes are grouped around their nearest `figure_title` or
  `chart_title` box on the same page: all the boxes of a caption and the caption itself make
  one `figure` area. A box with no caption within 400 points stays an area of its own.
- A caption lying mostly inside a figure box is the title of a panel (e.g. "(a) …" under a
  chart): it is not used for grouping, unless the page has no other caption, so the panels
  group with the figure caption below them.
- `table` boxes are grouped the same way around `table_title` boxes into `table` areas.
- Boxes smaller than 3,000 square points, and boxes contained in a larger box of the same
  kind, are dropped before grouping.
- `header`, `header_image`, `footer` and `number` boxes become `paratext` areas. Those on the
  same line are joined when no other box was detected between them, so what separates a
  running header from its page number (e.g. the bullet of "8:2 • H.-T. Lee et al.") is
  excluded too.

Requirements of the `onnx` engine:

- the model directory (`modelDir`, by default `grobid-home/models/PP-DocLayout-L`) with
  PaddleX's `inference.yml` and the model exported to ONNX as `inference.onnx`. The Docker images
  include them. Elsewhere, export them once with Python 3.12 (Python is needed only for this
  step):

  ```shell
  pip install -r grobid-home/scripts/export_layout_model-requirements.txt
  python grobid-home/scripts/export_layout_model.py    # writes grobid-home/models/PP-DocLayout-L
  ```

  The script downloads the model from Hugging Face (PaddlePaddle/PP-DocLayout-L, at the revision
  checked here) and converts it with Paddle2ONNX, as PaddleX does for its ONNX Runtime backend.
- poppler's `pdftoppm` (poppler-utils, included in the Docker images): pages are rendered at `dpi`
  as JPEG, which gives exactly the pixels of the pipeline the detector was evaluated with
  (poppler, then a JPEG round trip). Other renderers move many boxes by a few points.
- the fonts poppler draws the fonts a PDF does not embed with: on Debian and Ubuntu
  `fonts-urw-base35` (Times, Helvetica, Courier, Symbol) and `poppler-data`, both in the Docker
  images. Without them such pages are drawn differently and some boxes change (3 of the 30
  documents below).

- on a GPU (`device`): GROBID depends on the CPU build of ONNX Runtime. Its GPU build has the
  same Java classes and other native libraries, which GROBID uses when it finds them in
  `grobid-home/lib/lin-64/onnxruntime-gpu`: `libonnxruntime.so`, `libonnxruntime4j_jni.so`,
  `libonnxruntime_providers_shared.so` and `libonnxruntime_providers_cuda.so`, from
  `ai/onnxruntime/native/linux-x64/` in the `onnxruntime_gpu` jar of the same version as the
  `onnxruntime` dependency (Linux x86-64 only). The CUDA provider needs the CUDA 12 runtime,
  cuBLAS, cuFFT, cuRAND, NVRTC and cuDNN 9 on `LD_LIBRARY_PATH`, and a GPU of compute capability
  6.0 or more (P100 and newer); cuDNN 9.11 and newer need 7.5 (Turing). The `-full-gpu` Docker
  image on amd64 and the `-full-gpu-cu126` image (pre-Turing GPUs, cuDNN 9.10) have all of it,
  taking the CUDA libraries from their PyTorch.
  With `device: "auto"` (default), the model runs on the GPU when ONNX Runtime has CUDA and an
  NVIDIA GPU is visible (`/dev/nvidia0`..., in Docker only with `--gpus`; not when
  `CUDA_VISIBLE_DEVICES` is empty or -1), on the CPU otherwise; `"cpu"` keeps it on the CPU,
  `"cuda"` fails at start without CUDA or GPU. When the GPU is chosen but ONNX Runtime cannot use
  it (missing CUDA library, unsupported GPU), loading the model fails: it does not go back to the
  CPU. The log line of the model loading says where it runs.

The Java code reproduces PaddleX's resizing (OpenCV's bicubic arithmetic) and post-processing
(score threshold, layout NMS, removal of page-sized images). On the 605 pages below it finds the
same 5,955 boxes as PaddleX, with the same labels; 99.4% are identical, the others move by at
most 0.05 point (from the resize, which differs from OpenCV's on about 3 in a million values).

Requirements of the `paddle` engine, in the Python environment used for DeLFT
(`delft.pythonVirtualEnv`):

- `paddlepaddle` and `paddleocr` (tested with paddlepaddle 3.2.0, paddleocr 3.4.0 and paddlex
  3.4.3, next to DeLFT 1.3.0 and PyTorch 2.11 on CPU)
- for the default `onnxruntime` runtime, PaddleX's high-performance inference plugin and
  Paddle2ONNX: `paddlex --install hpi-cpu` and `paddlex --install paddle2onnx` (tested with
  ultra-infer-python 1.2.0 and paddle2onnx 2.0.2rc3). The first time the model is loaded it is
  converted to ONNX, about a minute, and saved next to the model files as `inference.onnx`, so
  that directory must be writable then. Without these packages, set `runtime: "paddle"`.
- `pdf2image`, and the poppler utilities (`pdftoppm`) on the system.

Measured on 30 PLOS, bioRxiv and eLife papers (605 pages) on 12 cores (24 hardware threads),
detection alone, rendering included:

| engine | runtime     | workers | pages per second | peak memory |
|--------|-------------|---------|------------------|-------------|
| onnx   |             | 1       | 3.0              | 3.3 GB      |
| onnx   |             | 2       | 4.1              | 5.4 GB      |
| onnx   |             | 3       | 4.8              | 8.4 GB      |
| onnx   |             | 4       | 5.0              | 10.1 GB     |
| paddle | onnxruntime | 1       | 2.9              | 2.4 GB      |
| paddle | onnxruntime | 4       | 3.4              | 7.0 GB      |
| paddle | paddle      | 1       | 1.2              | 4.6 GB      |
| paddle | paddle      | 6       | 2.8              | 12.5 GB     |

The detector takes 0.3 s per page with ONNX Runtime and 0.75 to 1 s with Paddle; the model is
loaded at the first request. With the `onnx` engine one model serves all requests and `workers`
inferences run at the same time, each on all the cores by default (fewer threads per inference
are slower). With the `paddle` engine each worker has its own copy of the model and detects one
document at a time; with the `paddle` runtime several workers help up to about half the cores,
while with `onnxruntime` the inference holds the Python lock, so a second worker only overlaps
the page rendering and further ones add nothing.

If the detector is enabled but cannot be loaded, or fails on a document, the request fails: it
is never processed silently without detection.

## Migration from Legacy ignoreAreas

The legacy `ignoreAreas` parameter has been **removed**. The `typedAreas` parameter is now the only supported way to define areas for processing.

**Required format:**
```json
[
  {"page": 1, "x": 100, "y": 200, "width": 300, "height": 150, "type": "figure"},
  {"page": 1, "x": 400, "y": 200, "width": 200, "height": 100, "type": "ignore"}
]
```

If you were previously using `ignoreAreas`, replace it with `typedAreas` and set `"type": "ignore"` for each area.

## Troubleshooting

### Common Issues

1. **Areas not being processed**: a value that is not a JSON array is ignored (the reason is in the server logs); the header endpoints do not use the areas
2. **Incorrect coordinates**: Verify coordinate system and page numbering
3. **Partial extraction**: a token belongs to an area only when its box intersects it: make the area cover the whole figure or table
4. **Performance issues**: Reduce number of areas or make them more precise

### Debugging Tips

1. **Start simple**: Test with a single, well-defined area
2. **Verify coordinates**: Use PDF viewer to confirm area boundaries
3. **Check logs**: Server logs provide detailed error messages for invalid areas
4. **Validate JSON**: Use JSON validator to ensure correct syntax

### Getting Help

- **Documentation**: See [GROBID Service API](Grobid-service.md) for general API usage
- **Issues**: Report bugs or request features via GitHub issues
- **Community**: Join discussions for usage tips and best practices