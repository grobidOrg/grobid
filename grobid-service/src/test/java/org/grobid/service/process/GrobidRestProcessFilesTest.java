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
package org.grobid.service.process;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;

import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;

import org.grobid.core.document.Document;
import org.grobid.core.document.DocumentSource;
import org.grobid.core.engines.Engine;
import org.grobid.core.factory.GrobidPoolingFactory;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.core.visualization.BlockVisualizer;
import org.grobid.core.visualization.CitationsVisualizer;
import org.grobid.core.visualization.FigureTableVisualizer;
import org.grobid.service.util.GrobidRestUtils;

public class GrobidRestProcessFilesTest {

    private static final byte[] INPUT_BYTES = "%PDF-1.4 not a real PDF".getBytes(StandardCharsets.US_ASCII);

    DocumentSource documentSourceMock;
    GrobidRestProcessFiles target;

    private Engine engine;
    private InputStream input;
    /** The engines given back to the pool during the call, in order. */
    private final List<Engine> returnedEngines = new ArrayList<>();
    /** The temporary copy of the input, as received by the engine. */
    private File originFile;

    @BeforeClass
    public static void initGrobidHome() {
        // the input is written under the temporary path of grobid-home
        GrobidProperties.getInstance();
    }

    @Before
    public void setUp() {
        documentSourceMock = mock(DocumentSource.class);
        target = new GrobidRestProcessFiles();
        engine = mock(Engine.class);
        input = new ByteArrayInputStream(INPUT_BYTES);
    }

    @Test
    public void processPDFAnnotation_annotateThrows_returns500WithMessageAndReturnsEngine() throws Exception {
        GrobidRestProcessFiles spied = spy(target);
        doAnswer(recordOriginFileAndThen(invocation -> {
            throw new IllegalStateException("annotation failed");
        })).when(spied)
                .annotate(
                        any(File.class),
                        eq(GrobidRestUtils.Annotation.CITATION),
                        same(engine),
                        eq(1),
                        eq(2),
                        eq(true),
                        eq(false));

        Response response = callWithPooledEngine(
                () -> spied.processPDFAnnotation(
                        input,
                        "input.pdf",
                        1,
                        2,
                        true,
                        false,
                        GrobidRestUtils.Annotation.CITATION));

        assertThat(response.getStatus(), is(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode()));
        assertThat(response.getEntity(), is("annotation failed"));
        assertThat(response.getHeaderString(HttpHeaders.CONTENT_TYPE), is(nullValue()));
        assertThat(returnedEngines, contains(engine));
        assertThat(originFile.exists(), is(false));
    }

    @Test
    public void processPDFAnnotation_annotateReturnsNull_returns204AndReturnsEngine() throws Exception {
        GrobidRestProcessFiles spied = spy(target);
        doAnswer(recordOriginFileAndThen(invocation -> null)).when(spied)
                .annotate(
                        any(File.class),
                        eq(GrobidRestUtils.Annotation.BLOCK),
                        same(engine),
                        eq(0),
                        eq(0),
                        eq(false),
                        eq(false));

        Response response = callWithPooledEngine(
                () -> spied.processPDFAnnotation(
                        input,
                        "input.pdf",
                        0,
                        0,
                        false,
                        false,
                        GrobidRestUtils.Annotation.BLOCK));

        assertThat(response.getStatus(), is(Response.Status.NO_CONTENT.getStatusCode()));
        assertThat(response.getEntity(), is(nullValue()));
        assertThat(response.getHeaderString(HttpHeaders.CONTENT_TYPE), is(nullValue()));
        assertThat(returnedEngines, contains(engine));
        assertThat(originFile.exists(), is(false));
    }

    /**
     * Runs the call with an engine pool that hands out {@link #engine} and records in
     * {@link #returnedEngines} what is given back to it.
     */
    private Response callWithPooledEngine(Callable<Response> call) throws Exception {
        try (MockedStatic<Engine> engineStatic = Mockito.mockStatic(Engine.class);
                MockedStatic<GrobidPoolingFactory> poolingFactory = Mockito.mockStatic(GrobidPoolingFactory.class)) {
            engineStatic.when(() -> Engine.getEngine(true)).thenReturn(engine);
            poolingFactory.when(() -> GrobidPoolingFactory.returnEngine(any())).thenAnswer(invocation -> {
                returnedEngines.add(invocation.getArgument(0));
                return null;
            });

            return call.call();
        }
    }

    /**
     * Keeps the temporary copy of the input that the process layer hands over (first argument,
     * as a file or as a path), checks that it holds the request body, then answers.
     */
    private <T> Answer<T> recordOriginFileAndThen(Answer<T> answer) {
        return invocation -> {
            Object file = invocation.getArgument(0);
            originFile = file instanceof File ? (File) file : new File((String) file);
            assertThat(Files.readAllBytes(originFile.toPath()), is(INPUT_BYTES));
            return answer.answer(invocation);
        };
    }

    @Test
    public void dispatchProcessing_selectionCitation_shouldWork() throws Exception {
        try (MockedStatic<CitationsVisualizer> citationsVisualizer = Mockito.mockStatic(CitationsVisualizer.class)) {
            citationsVisualizer.when(
                    () -> CitationsVisualizer.annotatePdfWithCitations(
                            nullable(PDDocument.class),
                            nullable(Document.class),
                            nullable(List.class)))
                    .thenReturn(null);

            target.dispatchProcessing(
                    GrobidRestUtils.Annotation.CITATION,
                    null,
                    null,
                    null);

            citationsVisualizer.verify(
                    () -> CitationsVisualizer.annotatePdfWithCitations(
                            nullable(PDDocument.class),
                            nullable(Document.class),
                            nullable(List.class)));
        }
    }

    @Test
    public void dispatchProcessing_selectionBlock_shouldWork() throws Exception {
        try (MockedStatic<BlockVisualizer> blockVisualizer = Mockito.mockStatic(BlockVisualizer.class)) {
            blockVisualizer.when(
                    () -> BlockVisualizer.annotateBlocks(
                            nullable(PDDocument.class),
                            nullable(File.class),
                            nullable(Document.class),
                            anyBoolean(),
                            anyBoolean(),
                            anyBoolean()))
                    .thenReturn(null);

            File fakeFile = File.createTempFile("justForTheTest", "baomiao");
            fakeFile.deleteOnExit();
            when(documentSourceMock.getXmlFile()).thenReturn(fakeFile);

            target.dispatchProcessing(
                    GrobidRestUtils.Annotation.BLOCK,
                    null,
                    documentSourceMock,
                    null);

            blockVisualizer.verify(
                    () -> BlockVisualizer.annotateBlocks(
                            nullable(PDDocument.class),
                            nullable(File.class),
                            nullable(Document.class),
                            anyBoolean(),
                            anyBoolean(),
                            anyBoolean()));
            Mockito.verify(documentSourceMock).getXmlFile();
        }
    }

    @Test
    public void dispatchProcessing_selectionFigure_shouldWork() throws Exception {
        try (MockedStatic<FigureTableVisualizer> figureTableVisualizer = Mockito
                .mockStatic(FigureTableVisualizer.class)) {
            File fakeFile = File.createTempFile("justForTheTest", "baomiao");
            fakeFile.deleteOnExit();
            figureTableVisualizer.when(
                    () -> FigureTableVisualizer.annotateFigureAndTables(
                            nullable(PDDocument.class),
                            nullable(File.class),
                            nullable(Document.class),
                            anyBoolean(),
                            anyBoolean(),
                            anyBoolean(),
                            anyBoolean(),
                            anyBoolean()))
                    .thenReturn(null);
            when(documentSourceMock.getXmlFile()).thenReturn(fakeFile);

            target.dispatchProcessing(
                    GrobidRestUtils.Annotation.FIGURE,
                    null,
                    documentSourceMock,
                    null);

            figureTableVisualizer.verify(
                    () -> FigureTableVisualizer.annotateFigureAndTables(
                            nullable(PDDocument.class),
                            nullable(File.class),
                            nullable(Document.class),
                            anyBoolean(),
                            anyBoolean(),
                            anyBoolean(),
                            anyBoolean(),
                            anyBoolean()));
            Mockito.verify(documentSourceMock).getXmlFile();
        }
    }
}
