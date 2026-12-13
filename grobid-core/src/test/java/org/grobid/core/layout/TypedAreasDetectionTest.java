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

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.sameInstance;
import static org.junit.Assert.assertThrows;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.exceptions.GrobidException;
import org.grobid.core.utilities.GrobidProperties;

public class TypedAreasDetectionTest {

    private static final File PDF = new File("document.pdf");

    @BeforeClass
    public static void setInitialContext() {
        GrobidProperties.getInstance();
    }

    @Test
    public void testNotNeededWhenTheRequestHasTypedAreas() {
        GrobidAnalysisConfig config = GrobidAnalysisConfig.builder()
                .typedAreas(List.of(new TypedArea(1, 10, 10, 100, 100, AreaType.FIGURE)))
                .build();

        assertThat(TypedAreasDetection.needed(config), is(false));
        assertThat(TypedAreasDetection.start(PDF, config), is(nullValue()));
    }

    @Test
    public void testNeededFollowsTheConfiguration() {
        GrobidAnalysisConfig config = GrobidAnalysisConfig.defaultInstance();

        assertThat(TypedAreasDetection.needed(config), is(GrobidProperties.isLayoutDetectionEnabled()));
    }

    @Test
    public void testAwaitReturnsTheResult() {
        TypedAreasDetection.Result result = new TypedAreasDetection.Result(List.of(), "onnx; PP-DocLayout-L; cpu");

        assertThat(TypedAreasDetection.await(CompletableFuture.completedFuture(result), PDF), sameInstance(result));
    }

    @Test
    public void testAwaitRethrowsTheFailureOfTheDetection() {
        GrobidException failure = new GrobidException("pdftoppm failed");

        GrobidException thrown = assertThrows(
                GrobidException.class,
                () -> TypedAreasDetection.await(CompletableFuture.failedFuture(failure), PDF));

        assertThat(thrown, sameInstance(failure));
    }

    @Test
    public void testAwaitWrapsACheckedFailure() {
        IOException failure = new IOException("disk full");

        GrobidException thrown = assertThrows(
                GrobidException.class,
                () -> TypedAreasDetection.await(CompletableFuture.failedFuture(failure), PDF));

        assertThat(thrown.getCause(), sameInstance(failure));
    }
}
