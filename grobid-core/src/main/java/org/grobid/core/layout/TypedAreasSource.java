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

/**
 * Where the typed areas (figures, tables, zones to ignore) of a full text processing come from,
 * written in the TEI as {@code typedAreas=...} of the parameters label of the application: none,
 * from the request, or detected on the PDF by the layout detection, with the detector that ran.
 * The parts are separated by semicolons, as the parameters themselves are separated by commas.
 */
public final class TypedAreasSource {

    private TypedAreasSource() {
    }

    /** No typed areas in the request and no layout detection configured. */
    public static String none() {
        return "none";
    }

    /** The typed areas given with the request; the layout detection does not run then. */
    public static String request(int areas) {
        return "request (" + areas + " areas)";
    }

    /**
     * The typed areas detected on the PDF.
     *
     * @param detector the detector, see {@link LayoutDetector#describe()}
     */
    public static String detected(String detector, int areas) {
        return "detected (" + detector + "; " + areas + " areas)";
    }
}
