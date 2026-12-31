/*
 * Copyright 2008-2026 GROBID contributors
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.grobid.core.layout;

import java.io.File;
import java.util.List;

/**
 * A layout detector run on a PDF: it returns the regions (figures, tables, captions, page
 * headers...) it finds on every page.
 */
public interface LayoutDetector {

    /**
     * Detect the layout regions of every page of the PDF.
     *
     * @return the detector boxes, page 1-based, in PDF points from the top-left page corner
     */
    List<LayoutRegion> detect(File pdfFile);

    /**
     * The engine, model and device of the detector, separated by semicolons, e.g.
     * {@code onnx; PP-DocLayout-L; cuda}: written in the TEI, see {@link TypedAreasSource}.
     */
    String describe();
}
