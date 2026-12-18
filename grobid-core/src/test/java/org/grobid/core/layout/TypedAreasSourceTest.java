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

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

import org.junit.Test;

public class TypedAreasSourceTest {

    @Test
    public void testNone() {
        assertThat(TypedAreasSource.none(), is("none"));
    }

    @Test
    public void testRequest() {
        assertThat(TypedAreasSource.request(3), is("request (3 areas)"));
    }

    @Test
    public void testDetected() {
        assertThat(
                TypedAreasSource.detected("onnx; PP-DocLayout-L; cuda", 12),
                is("detected (onnx; PP-DocLayout-L; cuda; 12 areas)"));
    }
}
