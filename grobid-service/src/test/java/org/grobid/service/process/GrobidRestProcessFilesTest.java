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

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.Callable;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import org.apache.commons.io.FileUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.After;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.mockito.stubbing.Answer;
import org.mockito.stubbing.OngoingStubbing;

import org.grobid.core.GrobidModels;
import org.grobid.core.data.BibDataSet;
import org.grobid.core.data.BiblioItem;
import org.grobid.core.document.Document;
import org.grobid.core.document.DocumentSource;
import org.grobid.core.engines.Engine;
import org.grobid.core.engines.config.DebugCaptureContext;
import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.factory.GrobidPoolingFactory;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.core.utilities.IOUtilities;
import org.grobid.core.visualization.BlockVisualizer;
import org.grobid.core.visualization.CitationsVisualizer;
import org.grobid.core.visualization.FigureTableVisualizer;
import org.grobid.service.exceptions.GrobidServiceException;
import org.grobid.service.util.ExpectedResponseType;
import org.grobid.service.util.GrobidRestUtils;

public class GrobidRestProcessFilesTest {

    private static final byte[] INPUT_BYTES = "%PDF-1.4 not a real PDF".getBytes(StandardCharsets.US_ASCII);
    private static final String INPUT_MD5 = md5InUpperCaseHex(INPUT_BYTES);
    private static final List<String> COORDINATES = Arrays.asList("ref", "biblStruct");
    private static final String TEI = "<TEI xmlns=\"http://www.tei-c.org/ns/1.0\"/>";
    private static final String XML_CONTENT_TYPE = "application/xml; charset=UTF-8";
    private static final String BIBTEX_CONTENT_TYPE = "application/x-bibtex; charset=UTF-8";
    private static final String JSON_CONTENT_TYPE = "application/json; charset=UTF-8";
    private static final String TEXT_CONTENT_TYPE = "text/plain; charset=UTF-8";

    DocumentSource documentSourceMock;
    GrobidRestProcessFiles target;

    private Engine engine;
    private InputStream input;
    /** How many times an engine was asked to the pool during the call. */
    private int engineRequests;
    /** The engines given back to the pool during the call, in order. */
    private final List<Engine> returnedEngines = new ArrayList<>();
    /** The temporary copy of the input, as received by the engine. */
    private File originFile;
    /** The directory of the assets given to the engine, when the test fills it. */
    private File assetDirectory;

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

    @After
    public void tearDown() throws IOException {
        if (assetDirectory != null) {
            FileUtils.deleteDirectory(assetDirectory);
        }
    }

    // header

    @Test
    public void processStatelessHeaderDocument_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> header(ExpectedResponseType.XML, false, null));

        assertPoolExhausted(response);
    }

    @Test
    public void processStatelessHeaderDocument_engineThrows_returns500WithMessage() throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndThrow(new IllegalStateException("header failed")));

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.XML, false, null));

        assertInternalServerError(response, "header failed");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessHeaderDocument_xmlExpected_returns200WithTeiAsXml() throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndReturn(TEI));

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.XML, false, null));

        assertOk(response, TEI, XML_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(engine).processHeader(anyString(), eq(INPUT_MD5), config.capture(), any(BiblioItem.class));
        assertThat(config.getValue().getStartPage(), is(1));
        assertThat(config.getValue().getEndPage(), is(3));
        assertThat(config.getValue().getConsolidateHeader(), is(2));
        assertThat(config.getValue().getIncludeRawAffiliations(), is(true));
        assertThat(config.getValue().getIncludeRawCopyrights(), is(false));
        assertThat(config.getValue().isIncludeDiscardedText(), is(true));
        assertThat(config.getValue().getDebugLabelingCollector(), is(nullValue()));
    }

    @Test
    public void processStatelessHeaderDocument_bibtexExpected_returns200WithBibTeXOfTheExtractedItem()
            throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndThen(invocation -> {
            BiblioItem extracted = invocation.getArgument(3);
            extracted.setTitle("A title");
            return TEI;
        }));
        BiblioItem expected = new BiblioItem();
        expected.setTitle("A title");

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.BIBTEX, false, null));

        assertOk(response, expected.toBibTeX(expected.generateBibTeXKey()), BIBTEX_CONTENT_TYPE);
        assertThat((String) response.getEntity(), containsString("A title"));
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessHeaderDocument_blankResult_returns204() throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndReturn(" \n"));

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.XML, false, null));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessHeaderDocument_nullResultAndBibtexExpected_returns204() throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndReturn(null));

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.BIBTEX, false, null));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessHeaderDocument_inputCannotBeWritten_returns500AndReturnsEngine() throws Exception {
        Response response = callWithPooledEngine(() -> {
            try (MockedStatic<IOUtilities> ioUtilities = Mockito.mockStatic(IOUtilities.class)) {
                ioUtilities.when(() -> IOUtilities.writeInputFile(any(InputStream.class))).thenReturn(null);

                Response result = header(ExpectedResponseType.XML, false, null);

                ioUtilities.verify(() -> IOUtilities.removeTempFile(any()), never());
                return result;
            }
        });

        assertThat(response.getStatus(), is(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode()));
        assertThat((String) response.getEntity(), containsString("The input file cannot be written."));
        assertThat(response.getHeaderString(HttpHeaders.CONTENT_TYPE), is(nullValue()));
        assertEngineBorrowedAndReturnedOnce();
        verifyNoInteractions(engine);
    }

    @Test
    public void processStatelessHeaderDocument_debugMode_returns200WithRawLabellingAsText() throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndThen(invocation -> {
            assertThat(DebugCaptureContext.isActive(), is(true));
            GrobidAnalysisConfig config = invocation.getArgument(2);
            config.getDebugLabelingCollector().record(GrobidModels.HEADER, "Title title I-<title>\n");
            return TEI;
        }));

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.XML, true, null));

        assertOk(response, "=== model: header ===\nTitle title I-<title>\n", TEXT_CONTENT_TYPE);
        assertThat(DebugCaptureContext.isActive(), is(false));
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessHeaderDocument_debugModeAndBibtexExpected_returns200WithRawLabellingAsText()
            throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndThen(invocation -> {
            GrobidAnalysisConfig config = invocation.getArgument(2);
            config.getDebugLabelingCollector().record(GrobidModels.HEADER, "Title title I-<title>\n");
            return TEI;
        }));

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.BIBTEX, true, null));

        assertOk(response, "=== model: header ===\nTitle title I-<title>\n", TEXT_CONTENT_TYPE);
    }

    @Test
    public void processStatelessHeaderDocument_debugModeWithModelsFilter_returnsOnlyTheRequestedModels()
            throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndThen(invocation -> {
            GrobidAnalysisConfig config = invocation.getArgument(2);
            config.getDebugLabelingCollector().record(GrobidModels.SEGMENTATION, "segmentation output\n");
            config.getDebugLabelingCollector().record(GrobidModels.HEADER, "header output\n");
            return TEI;
        }));

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.XML, true, " Header "));

        assertOk(response, "=== model: header ===\nheader output\n", TEXT_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessHeaderDocument_debugModeNothingCaptured_returns204() throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndReturn(TEI));

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.XML, true, null));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertThat(DebugCaptureContext.isActive(), is(false));
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessHeaderDocument_debugModeFilterExcludesAllCaptured_returns204() throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndThen(invocation -> {
            GrobidAnalysisConfig config = invocation.getArgument(2);
            config.getDebugLabelingCollector().record(GrobidModels.HEADER, "header output\n");
            return TEI;
        }));

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.XML, true, "citation"));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessHeaderDocument_debugModeEngineThrows_returns500AndStopsCapturing() throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndThrow(new IllegalStateException("header failed")));

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.XML, true, null));

        assertInternalServerError(response, "header failed");
        assertThat(DebugCaptureContext.isActive(), is(false));
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessHeaderDocument_debugModeUnknownModel_throwsBadRequestWithoutBorrowingAnEngine() {
        GrobidServiceException thrown = assertThrows(
                GrobidServiceException.class,
                () -> callWithPooledEngine(() -> header(ExpectedResponseType.XML, true, "header,notamodel")));

        assertThat(thrown.getResponseCode(), is(Response.Status.BAD_REQUEST));
        assertThat(thrown.getMessage(), containsString("notamodel"));
        assertThat(engineRequests, is(0));
        assertThat(returnedEngines, is(empty()));
    }

    @Test
    public void processStatelessHeaderDocument_unknownModelWithoutDebugMode_isIgnored() throws Exception {
        whenHeaderIsProcessed().thenAnswer(recordOriginFileAndReturn(TEI));

        Response response = callWithPooledEngine(() -> header(ExpectedResponseType.XML, false, "notamodel"));

        assertOk(response, TEI, XML_CONTENT_TYPE);
    }

    // header + funding

    @Test
    public void processStatelessHeaderFundingDocument_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(this::headerFunding);

        assertPoolExhausted(response);
    }

    @Test
    public void processStatelessHeaderFundingDocument_engineThrows_returns500WithMessage() throws Exception {
        whenHeaderFundingIsProcessed()
                .thenAnswer(recordOriginFileAndThrow(new IllegalStateException("funding failed")));

        Response response = callWithPooledEngine(this::headerFunding);

        assertInternalServerError(response, "funding failed");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessHeaderFundingDocument_result_returns200WithTeiAsXml() throws Exception {
        whenHeaderFundingIsProcessed().thenAnswer(recordOriginFileAndReturn(TEI));

        Response response = callWithPooledEngine(this::headerFunding);

        assertOk(response, TEI, XML_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessHeaderFundingDocument_blankResult_returns204() throws Exception {
        whenHeaderFundingIsProcessed().thenAnswer(recordOriginFileAndReturn(""));

        Response response = callWithPooledEngine(this::headerFunding);

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    // full text

    @Test
    public void processFulltextDocument_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> fulltext(false, null));

        assertPoolExhausted(response);
    }

    @Test
    public void processFulltextDocument_engineThrows_returns500WithMessage() throws Exception {
        whenFulltextIsProcessed().thenAnswer(recordOriginFileAndThrow(new IllegalStateException("fulltext failed")));

        Response response = callWithPooledEngine(() -> fulltext(false, null));

        assertInternalServerError(response, "fulltext failed");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processFulltextDocument_result_returns200WithTeiAsXml() throws Exception {
        whenFulltextIsProcessed().thenAnswer(recordOriginFileAndReturn(TEI));

        Response response = callWithPooledEngine(() -> fulltext(false, null));

        assertOk(response, TEI, XML_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(engine).fullTextToTEI(
                any(File.class),
                eq(GrobidModels.Flavor.ARTICLE_LIGHT),
                eq(INPUT_MD5),
                config.capture());
        assertThat(config.getValue().getConsolidateHeader(), is(1));
        assertThat(config.getValue().getConsolidateCitations(), is(2));
        assertThat(config.getValue().getConsolidateFunders(), is(3));
        assertThat(config.getValue().getIncludeRawAffiliations(), is(true));
        assertThat(config.getValue().getIncludeRawCitations(), is(false));
        assertThat(config.getValue().getIncludeRawCopyrights(), is(true));
        assertThat(config.getValue().isIncludeDiscardedText(), is(false));
        assertThat(config.getValue().getStartPage(), is(2));
        assertThat(config.getValue().getEndPage(), is(7));
        assertThat(config.getValue().isGenerateTeiIds(), is(true));
        assertThat(config.getValue().isWithSentenceSegmentation(), is(false));
        assertThat(config.getValue().getGenerateTeiCoordinates(), is(COORDINATES));
        assertThat(config.getValue().getFlavor(), is("article/light"));
        assertThat(config.getValue().getPdfAssetPath(), is(nullValue()));
        assertThat(config.getValue().getDebugLabelingCollector(), is(nullValue()));
    }

    @Test
    public void processFulltextDocument_blankResult_returns204() throws Exception {
        whenFulltextIsProcessed().thenAnswer(recordOriginFileAndReturn("\n"));

        Response response = callWithPooledEngine(() -> fulltext(false, null));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processFulltextDocument_debugMode_returns200WithRawLabellingAsText() throws Exception {
        whenFulltextIsProcessed().thenAnswer(recordOriginFileAndThen(invocation -> {
            assertThat(DebugCaptureContext.isActive(), is(true));
            GrobidAnalysisConfig config = invocation.getArgument(3);
            config.getDebugLabelingCollector().record(GrobidModels.SEGMENTATION, "segmentation output\n");
            config.getDebugLabelingCollector().record(GrobidModels.CITATION, "first citation\n");
            config.getDebugLabelingCollector().record(GrobidModels.CITATION, "second citation\n");
            return TEI;
        }));

        Response response = callWithPooledEngine(() -> fulltext(true, "segmentation,citation"));

        assertOk(
                response,
                "=== model: segmentation ===\nsegmentation output\n"
                        + "\n=== model: citation (occurrence 1 of 2) ===\nfirst citation\n"
                        + "\n=== model: citation (occurrence 2 of 2) ===\nsecond citation\n",
                TEXT_CONTENT_TYPE);
        assertThat(DebugCaptureContext.isActive(), is(false));
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processFulltextDocument_debugModeUnknownModel_throwsBadRequestWithoutBorrowingAnEngine() {
        GrobidServiceException thrown = assertThrows(
                GrobidServiceException.class,
                () -> callWithPooledEngine(() -> fulltext(true, "notamodel")));

        assertThat(thrown.getResponseCode(), is(Response.Status.BAD_REQUEST));
        assertThat(engineRequests, is(0));
        assertThat(returnedEngines, is(empty()));
    }

    // full text, blank flavor

    @Test
    public void processFulltextDocumentBlank_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(this::fulltextBlank);

        assertPoolExhausted(response);
    }

    @Test
    public void processFulltextDocumentBlank_engineThrows_returns500WithMessage() throws Exception {
        whenFulltextBlankIsProcessed().thenAnswer(recordOriginFileAndThrow(new IllegalStateException("blank failed")));

        Response response = callWithPooledEngine(this::fulltextBlank);

        assertInternalServerError(response, "blank failed");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processFulltextDocumentBlank_result_returns200WithTeiAsXml() throws Exception {
        whenFulltextBlankIsProcessed().thenAnswer(recordOriginFileAndReturn(TEI));

        Response response = callWithPooledEngine(this::fulltextBlank);

        assertOk(response, TEI, XML_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(engine).fullTextToBlank(any(File.class), eq(INPUT_MD5), config.capture());
        assertThat(config.getValue().getStartPage(), is(2));
        assertThat(config.getValue().getEndPage(), is(7));
        assertThat(config.getValue().isGenerateTeiIds(), is(true));
        assertThat(config.getValue().isWithSentenceSegmentation(), is(false));
        assertThat(config.getValue().getGenerateTeiCoordinates(), is(COORDINATES));
    }

    @Test
    public void processFulltextDocumentBlank_blankResult_returns204() throws Exception {
        whenFulltextBlankIsProcessed().thenAnswer(recordOriginFileAndReturn(null));

        Response response = callWithPooledEngine(this::fulltextBlank);

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    // full text with assets

    @Test
    public void processStatelessFulltextAssetDocument_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> fulltextAsset(false, null));

        assertPoolExhausted(response);
    }

    @Test
    public void processStatelessFulltextAssetDocument_engineThrows_returns500WithMessage() throws Exception {
        whenFulltextIsProcessed().thenAnswer(recordOriginFileAndThrow(new IllegalStateException("fulltext failed")));

        Response response = callWithPooledEngine(() -> fulltextAsset(false, null));

        assertInternalServerError(response, "fulltext failed");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessFulltextAssetDocument_resultWithoutAsset_returns200WithZipOfTheTei() throws Exception {
        File[] emptyAssetDirectory = new File[1];
        whenFulltextIsProcessed().thenAnswer(recordOriginFileAndThen(invocation -> {
            GrobidAnalysisConfig config = invocation.getArgument(3);
            emptyAssetDirectory[0] = config.getPdfAssetPath();
            assertThat(emptyAssetDirectory[0].mkdirs(), is(true));
            return TEI;
        }));

        Response response = callWithPooledEngine(() -> fulltextAsset(false, null));

        assertThat(response.getStatus(), is(Response.Status.OK.getStatusCode()));
        assertThat(response.getHeaderString(HttpHeaders.CONTENT_TYPE), is("application/zip"));
        assertThat(response.getHeaderString("Content-Disposition"), is("attachment; filename=\"result.zip\""));
        assertThat(unzip((byte[]) response.getEntity()), is(Collections.singletonMap("tei.xml", TEI)));
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
        assertThat(emptyAssetDirectory[0].exists(), is(false));
        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(engine).fullTextToTEI(
                any(File.class),
                eq(GrobidModels.Flavor.ARTICLE_LIGHT),
                eq(INPUT_MD5),
                config.capture());
        assertThat(config.getValue().getConsolidateHeader(), is(1));
        assertThat(config.getValue().getConsolidateCitations(), is(2));
        assertThat(config.getValue().getConsolidateFunders(), is(3));
        assertThat(config.getValue().getIncludeRawAffiliations(), is(true));
        assertThat(config.getValue().getIncludeRawCitations(), is(false));
        assertThat(config.getValue().getIncludeRawCopyrights(), is(true));
        assertThat(config.getValue().getStartPage(), is(2));
        assertThat(config.getValue().getEndPage(), is(7));
        assertThat(config.getValue().isGenerateTeiIds(), is(true));
        assertThat(config.getValue().isWithSentenceSegmentation(), is(false));
        assertThat(config.getValue().getGenerateTeiCoordinates(), is(COORDINATES));
        assertThat(config.getValue().getFlavor(), is("article/light"));
        assertThat(config.getValue().getPdfAssetPath().getParentFile(), is(GrobidProperties.getTempPath()));
    }

    @Test
    public void processStatelessFulltextAssetDocument_resultWithAssets_returns200WithZipOfTheTeiAndTheImages()
            throws Exception {
        whenFulltextIsProcessed().thenAnswer(recordOriginFileAndThen(invocation -> {
            GrobidAnalysisConfig config = invocation.getArgument(3);
            assetDirectory = config.getPdfAssetPath();
            assertThat(assetDirectory.mkdirs(), is(true));
            writeAsset("image-1.png", "png content");
            writeAsset("image-2.JPG", "jpg content");
            writeAsset("image-3.svg", "svg content");
            return TEI;
        }));

        Response response = callWithPooledEngine(() -> fulltextAsset(false, null));

        Map<String, String> expectedEntries = new HashMap<>();
        expectedEntries.put("tei.xml", TEI);
        expectedEntries.put("image-1.png", "png content");
        expectedEntries.put("image-2.JPG", "jpg content");
        assertThat(response.getStatus(), is(Response.Status.OK.getStatusCode()));
        assertThat(response.getHeaderString(HttpHeaders.CONTENT_TYPE), is("application/zip"));
        assertThat(response.getHeaderString("Content-Disposition"), is("attachment; filename=\"result.zip\""));
        assertThat(unzip((byte[]) response.getEntity()), is(expectedEntries));
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessFulltextAssetDocument_blankResult_returns204() throws Exception {
        whenFulltextIsProcessed().thenAnswer(recordOriginFileAndReturn("  "));

        Response response = callWithPooledEngine(() -> fulltextAsset(false, null));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessFulltextAssetDocument_debugMode_returns200WithRawLabellingAsText() throws Exception {
        whenFulltextIsProcessed().thenAnswer(recordOriginFileAndThen(invocation -> {
            assertThat(DebugCaptureContext.isActive(), is(true));
            GrobidAnalysisConfig config = invocation.getArgument(3);
            config.getDebugLabelingCollector().record(GrobidModels.FULLTEXT, "fulltext output\n");
            return TEI;
        }));

        Response response = callWithPooledEngine(() -> fulltextAsset(true, null));

        assertOk(response, "=== model: fulltext ===\nfulltext output\n", TEXT_CONTENT_TYPE);
        assertThat(DebugCaptureContext.isActive(), is(false));
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessFulltextAssetDocument_debugModeUnknownModel_throwsBadRequestWithoutBorrowingAnEngine() {
        GrobidServiceException thrown = assertThrows(
                GrobidServiceException.class,
                () -> callWithPooledEngine(() -> fulltextAsset(true, "notamodel")));

        assertThat(thrown.getResponseCode(), is(Response.Status.BAD_REQUEST));
        assertThat(engineRequests, is(0));
        assertThat(returnedEngines, is(empty()));
    }

    // patent citations

    @Test
    public void processCitationPatentPDF_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> target.processCitationPatentPDF(input, 1, true));

        assertPoolExhausted(response);
    }

    @Test
    public void processCitationPatentPDF_engineThrows_returns500WithMessage() throws Exception {
        when(engine.processAllCitationsInPDFPatent(anyString(), anyList(), anyList(), eq(1), eq(true)))
                .thenAnswer(recordOriginFileAndThrow(new IllegalStateException("patent failed")));

        Response response = callWithPooledEngine(() -> target.processCitationPatentPDF(input, 1, true));

        assertInternalServerError(response, "patent failed");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processCitationPatentPDF_result_returns200WithTeiAsXml() throws Exception {
        when(engine.processAllCitationsInPDFPatent(anyString(), anyList(), anyList(), eq(1), eq(true)))
                .thenAnswer(recordOriginFileAndReturn(TEI));

        Response response = callWithPooledEngine(() -> target.processCitationPatentPDF(input, 1, true));

        assertOk(response, TEI, XML_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processCitationPatentPDF_blankResult_returns204() throws Exception {
        when(engine.processAllCitationsInPDFPatent(anyString(), anyList(), anyList(), eq(1), eq(true)))
                .thenAnswer(recordOriginFileAndReturn(null));

        Response response = callWithPooledEngine(() -> target.processCitationPatentPDF(input, 1, true));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processCitationPatentST36_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> target.processCitationPatentST36(input, 2, false));

        assertPoolExhausted(response);
    }

    @Test
    public void processCitationPatentST36_engineThrows_returns500WithMessage() throws Exception {
        when(engine.processAllCitationsInXMLPatent(anyString(), anyList(), anyList(), eq(2), eq(false)))
                .thenAnswer(recordOriginFileAndThrow(new IllegalStateException("patent failed")));

        Response response = callWithPooledEngine(() -> target.processCitationPatentST36(input, 2, false));

        assertInternalServerError(response, "patent failed");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processCitationPatentST36_result_returns200WithTeiAsXml() throws Exception {
        when(engine.processAllCitationsInXMLPatent(anyString(), anyList(), anyList(), eq(2), eq(false)))
                .thenAnswer(recordOriginFileAndReturn(TEI));

        Response response = callWithPooledEngine(() -> target.processCitationPatentST36(input, 2, false));

        assertOk(response, TEI, XML_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processCitationPatentST36_blankResult_returns204() throws Exception {
        when(engine.processAllCitationsInXMLPatent(anyString(), anyList(), anyList(), eq(2), eq(false)))
                .thenAnswer(recordOriginFileAndReturn(" "));

        Response response = callWithPooledEngine(() -> target.processCitationPatentST36(input, 2, false));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void annotateCitationPatentPDF_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> target.annotateCitationPatentPDF(input, 1, true));

        assertPoolExhausted(response);
    }

    @Test
    public void annotateCitationPatentPDF_engineThrows_returns500WithMessage() throws Exception {
        when(engine.annotateAllCitationsInPDFPatent(anyString(), eq(1), eq(true)))
                .thenAnswer(recordOriginFileAndThrow(new IllegalStateException("annotation failed")));

        Response response = callWithPooledEngine(() -> target.annotateCitationPatentPDF(input, 1, true));

        assertInternalServerError(response, "annotation failed");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void annotateCitationPatentPDF_result_returns200WithJson() throws Exception {
        when(engine.annotateAllCitationsInPDFPatent(anyString(), eq(1), eq(true)))
                .thenAnswer(recordOriginFileAndReturn("{\"patents\":[]}"));

        Response response = callWithPooledEngine(() -> target.annotateCitationPatentPDF(input, 1, true));

        assertOk(response, "{\"patents\":[]}", JSON_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void annotateCitationPatentPDF_blankResult_returns204() throws Exception {
        when(engine.annotateAllCitationsInPDFPatent(anyString(), eq(1), eq(true)))
                .thenAnswer(recordOriginFileAndReturn(null));

        Response response = callWithPooledEngine(() -> target.annotateCitationPatentPDF(input, 1, true));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    // references

    @Test
    public void processStatelessReferencesDocument_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> references(ExpectedResponseType.XML, true, false, null));

        assertPoolExhausted(response);
    }

    @Test
    public void processStatelessReferencesDocument_engineThrows_returns500WithMessage() throws Exception {
        whenReferencesAreProcessed()
                .thenAnswer(recordOriginFileAndThrow(new IllegalStateException("references failed")));

        Response response = callWithPooledEngine(() -> references(ExpectedResponseType.XML, true, false, null));

        assertInternalServerError(response, "references failed");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessReferencesDocument_xmlExpected_returns200WithTeiListOfTheReferences()
            throws Exception {
        BibDataSet first = mock(BibDataSet.class);
        when(first.toTEI(0, true)).thenReturn("<biblStruct xml:id=\"b0\"/>");
        BibDataSet second = mock(BibDataSet.class);
        when(second.toTEI(1, true)).thenReturn("<biblStruct xml:id=\"b1\"/>");
        whenReferencesAreProcessed().thenAnswer(recordOriginFileAndReturn(Arrays.asList(first, second)));

        Response response = callWithPooledEngine(() -> references(ExpectedResponseType.XML, true, false, null));

        assertOk(
                response,
                "<TEI xmlns=\"http://www.tei-c.org/ns/1.0\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" "
                        + "\n xmlns:mml=\"http://www.w3.org/1998/Math/MathML\">\n"
                        + "\t<teiHeader/>\n\t<text>\n\t\t<front/>\n\t\t<body/>\n\t\t<back>\n\t\t\t<div>\n"
                        + "\t\t\t\t<listBibl>\n"
                        + "<biblStruct xml:id=\"b0\"/>\n"
                        + "<biblStruct xml:id=\"b1\"/>\n"
                        + "\t\t\t\t</listBibl>\n\t\t\t</div>\n\t\t</back>\n\t</text>\n</TEI>\n",
                XML_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
        // no analysis configuration is given to the engine outside of the debug mode
        verify(engine).processReferences(
                any(File.class),
                eq(GrobidModels.Flavor.ARTICLE_LIGHT),
                eq(INPUT_MD5),
                eq(1),
                isNull());
    }

    @Test
    public void processStatelessReferencesDocument_footnotesRefsFlavor_writesTheFootnoteNumber() throws Exception {
        assertThat(
                referencesOfFootnote("12.", GrobidModels.Flavor.ARTICLE_FOOTNOTES_REFS),
                containsString("xml:id=\"b0\" n=\"12\""));
    }

    @Test
    public void processStatelessReferencesDocument_otherFlavors_doNotWriteTheReferenceLabel() throws Exception {
        assertThat(
                referencesOfFootnote("12.", GrobidModels.Flavor.ARTICLE_LIGHT_WITH_REFERENCES),
                not(containsString(" n=\"")));
    }

    private String referencesOfFootnote(String footnoteNumber, GrobidModels.Flavor flavor) throws Exception {
        BiblioItem biblio = new BiblioItem();
        biblio.setTitle("A title");
        BibDataSet reference = new BibDataSet();
        reference.setResBib(biblio);
        reference.setRefSymbol(footnoteNumber);
        when(engine.processReferences(any(File.class), eq(flavor), eq(INPUT_MD5), eq(0), isNull()))
                .thenAnswer(recordOriginFileAndReturn(Arrays.asList(reference)));

        Response response = callWithPooledEngine(
                () -> target.processStatelessReferencesDocument(
                        input,
                        flavor,
                        0,
                        false,
                        ExpectedResponseType.XML,
                        false,
                        null));

        assertThat(response.getStatus(), is(Response.Status.OK.getStatusCode()));
        return (String) response.getEntity();
    }

    @Test
    public void processStatelessReferencesDocument_bibtexExpected_returns200WithOneBibTeXEntryPerReference()
            throws Exception {
        BibDataSet first = bibDataSetWithBibTeX("b0", "@article{b0,\n}\n");
        BibDataSet second = bibDataSetWithBibTeX("b1", "@article{b1,\n}\n");
        whenReferencesAreProcessed().thenAnswer(recordOriginFileAndReturn(Arrays.asList(first, second)));

        Response response = callWithPooledEngine(() -> references(ExpectedResponseType.BIBTEX, true, false, null));

        assertOk(response, "@article{b0,\n}\n\n@article{b1,\n}\n\n", BIBTEX_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(first.getResBib()).toBibTeX(eq("b0"), config.capture());
        assertThat(config.getValue().getIncludeRawCitations(), is(true));
    }

    @Test
    public void processStatelessReferencesDocument_noReference_returns204() throws Exception {
        whenReferencesAreProcessed().thenAnswer(recordOriginFileAndReturn(Collections.emptyList()));

        Response response = callWithPooledEngine(() -> references(ExpectedResponseType.XML, true, false, null));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessReferencesDocument_debugMode_returns200WithRawLabellingAsText() throws Exception {
        whenReferencesAreProcessed().thenAnswer(recordOriginFileAndThen(invocation -> {
            assertThat(DebugCaptureContext.isActive(), is(true));
            GrobidAnalysisConfig config = invocation.getArgument(4);
            config.getDebugLabelingCollector().record(GrobidModels.REFERENCE_SEGMENTER, "segmenter output\n");
            config.getDebugLabelingCollector().record(GrobidModels.CITATION, "citation output\n");
            return Collections.<BibDataSet>emptyList();
        }));

        Response response = callWithPooledEngine(() -> references(ExpectedResponseType.XML, true, true, null));

        assertOk(
                response,
                "=== model: reference-segmenter ===\nsegmenter output\n\n=== model: citation ===\ncitation output\n",
                TEXT_CONTENT_TYPE);
        assertThat(DebugCaptureContext.isActive(), is(false));
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processStatelessReferencesDocument_debugModeUnknownModel_throwsBadRequestWithoutBorrowingAnEngine() {
        GrobidServiceException thrown = assertThrows(
                GrobidServiceException.class,
                () -> callWithPooledEngine(() -> references(ExpectedResponseType.XML, true, true, "notamodel")));

        assertThat(thrown.getResponseCode(), is(Response.Status.BAD_REQUEST));
        assertThat(engineRequests, is(0));
        assertThat(returnedEngines, is(empty()));
    }

    // PDF annotations

    @Test
    public void processPDFAnnotation_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(
                () -> target.processPDFAnnotation(
                        input,
                        "input.pdf",
                        1,
                        2,
                        true,
                        false,
                        GrobidRestUtils.Annotation.CITATION));

        assertPoolExhausted(response);
    }

    @Test
    public void processPDFAnnotation_annotateThrows_returns500WithMessageAndReturnsEngine() throws Exception {
        GrobidRestProcessFiles spied = spy(target);
        doAnswer(recordOriginFileAndThrow(new IllegalStateException("annotation failed"))).when(spied)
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

        assertInternalServerError(response, "annotation failed");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processPDFAnnotation_annotateReturnsNull_returns204AndReturnsEngine() throws Exception {
        GrobidRestProcessFiles spied = spy(target);
        doAnswer(recordOriginFileAndReturn(null)).when(spied)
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

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processPDFAnnotation_annotatedDocument_returns200WithPdfNamedAsTheInput() throws Exception {
        byte[] annotatedPdf = "%PDF-1.4 annotated".getBytes(StandardCharsets.US_ASCII);
        PDDocument annotated = mock(PDDocument.class);
        doAnswer(invocation -> {
            OutputStream output = invocation.getArgument(0);
            output.write(annotatedPdf);
            return null;
        }).when(annotated).save(any(OutputStream.class));
        GrobidRestProcessFiles spied = spy(target);
        doAnswer(recordOriginFileAndReturn(annotated)).when(spied)
                .annotate(
                        any(File.class),
                        eq(GrobidRestUtils.Annotation.FIGURE),
                        same(engine),
                        eq(1),
                        eq(2),
                        eq(false),
                        eq(true));

        Response response = callWithPooledEngine(
                () -> spied.processPDFAnnotation(
                        input,
                        "my paper.pdf",
                        1,
                        2,
                        false,
                        true,
                        GrobidRestUtils.Annotation.FIGURE));

        assertThat(response.getStatus(), is(Response.Status.OK.getStatusCode()));
        assertThat((byte[]) response.getEntity(), is(annotatedPdf));
        assertThat(response.getHeaderString(HttpHeaders.CONTENT_TYPE), is("application/pdf"));
        assertThat(response.getHeaderString("Content-Disposition"), is("attachment; filename=\"my paper.pdf\""));
        verify(annotated).close();
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processPDFAnnotation_annotatedDocumentCannotBeClosed_returns500WithMessageAndReturnsEngine()
            throws Exception {
        PDDocument annotated = mock(PDDocument.class);
        doThrow(new IOException("cannot close")).when(annotated).close();
        GrobidRestProcessFiles spied = spy(target);
        doAnswer(recordOriginFileAndReturn(annotated)).when(spied)
                .annotate(
                        any(File.class),
                        eq(GrobidRestUtils.Annotation.CITATION),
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
                        GrobidRestUtils.Annotation.CITATION));

        assertInternalServerError(response, "cannot close");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processPDFReferenceAnnotation_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(
                () -> target.processPDFReferenceAnnotation(input, 1, 2, true, false));

        assertPoolExhausted(response);
    }

    @Test
    public void processPDFReferenceAnnotation_engineThrows_returns500WithMessage() throws Exception {
        when(engine.fullTextToTEIDoc(any(File.class), any(GrobidAnalysisConfig.class)))
                .thenAnswer(recordOriginFileAndThrow(new IllegalStateException("fulltext failed")));

        Response response = callWithPooledEngine(() -> target.processPDFReferenceAnnotation(input, 1, 2, true, false));

        assertInternalServerError(response, "fulltext failed");
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    @Test
    public void processPDFReferenceAnnotation_annotations_returns200WithJson() throws Exception {
        Document teiDocument = mock(Document.class);
        when(engine.fullTextToTEIDoc(any(File.class), any(GrobidAnalysisConfig.class)))
                .thenAnswer(recordOriginFileAndReturn(teiDocument));

        Response response = callWithPooledEngine(() -> {
            try (MockedStatic<CitationsVisualizer> visualizer = Mockito.mockStatic(CitationsVisualizer.class)) {
                visualizer.when(() -> CitationsVisualizer.getJsonAnnotations(same(teiDocument), isNull(), eq(true)))
                        .thenReturn("{\"refBibs\":[]}");
                return target.processPDFReferenceAnnotation(input, 1, 2, true, true);
            }
        });

        assertOk(response, "{\"refBibs\":[]}", JSON_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(engine).fullTextToTEIDoc(any(File.class), config.capture());
        assertThat(config.getValue().getGenerateTeiCoordinates(), is(Arrays.asList("ref", "biblStruct")));
        assertThat(config.getValue().getConsolidateHeader(), is(1));
        assertThat(config.getValue().getConsolidateCitations(), is(2));
        assertThat(config.getValue().getIncludeRawCitations(), is(true));
    }

    @Test
    public void processPDFReferenceAnnotation_noAnnotation_returns204() throws Exception {
        Document teiDocument = mock(Document.class);
        when(engine.fullTextToTEIDoc(any(File.class), any(GrobidAnalysisConfig.class)))
                .thenAnswer(recordOriginFileAndReturn(teiDocument));

        Response response = callWithPooledEngine(() -> {
            try (MockedStatic<CitationsVisualizer> visualizer = Mockito.mockStatic(CitationsVisualizer.class)) {
                visualizer.when(() -> CitationsVisualizer.getJsonAnnotations(same(teiDocument), isNull(), eq(false)))
                        .thenReturn(null);
                return target.processPDFReferenceAnnotation(input, 1, 2, true, false);
            }
        });

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
        assertTempFileRemoved();
    }

    // calls of the methods under test, with fixed values

    private Response header(ExpectedResponseType expectedResponseType, boolean debugMode, String models) {
        return target
                .processStatelessHeaderDocument(
                        input,
                        2,
                        true,
                        false,
                        true,
                        1,
                        3,
                        Collections.emptyList(),
                        expectedResponseType,
                        debugMode,
                        models);
    }

    private Response headerFunding() {
        return target.processStatelessHeaderFundingDocument(input, 1, 2, true, false, true, Collections.emptyList());
    }

    private Response fulltext(boolean debugMode, String models) throws Exception {
        return target.processFulltextDocument(
                input,
                GrobidModels.Flavor.ARTICLE_LIGHT,
                1,
                2,
                3,
                true,
                false,
                true,
                false,
                2,
                7,
                true,
                false,
                COORDINATES,
                debugMode,
                models,
                Collections.emptyList());
    }

    private Response fulltextBlank() throws Exception {
        return target.processFulltextDocumentBlank(input, 2, 7, true, false, COORDINATES);
    }

    private Response fulltextAsset(boolean debugMode, String models) throws Exception {
        return target.processStatelessFulltextAssetDocument(
                input,
                GrobidModels.Flavor.ARTICLE_LIGHT,
                1,
                2,
                3,
                true,
                false,
                true,
                2,
                7,
                true,
                false,
                COORDINATES,
                debugMode,
                models,
                Collections.emptyList());
    }

    private Response references(
            ExpectedResponseType expectedResponseType,
            boolean includeRawCitations,
            boolean debugMode,
            String models) {
        return target
                .processStatelessReferencesDocument(
                        input,
                        GrobidModels.Flavor.ARTICLE_LIGHT,
                        1,
                        includeRawCitations,
                        expectedResponseType,
                        debugMode,
                        models);
    }

    // stubbing of the engine for these calls

    private OngoingStubbing<String> whenHeaderIsProcessed() {
        return when(
                engine.processHeader(
                        anyString(),
                        eq(INPUT_MD5),
                        any(GrobidAnalysisConfig.class),
                        any(BiblioItem.class)));
    }

    private OngoingStubbing<String> whenHeaderFundingIsProcessed() throws Exception {
        return when(
                engine.processHeaderFunding(
                        any(File.class),
                        eq(INPUT_MD5),
                        argThat(
                                (GrobidAnalysisConfig config) -> config.getConsolidateHeader() == 1
                                        && config.getConsolidateFunders() == 2
                                        && config.getIncludeRawAffiliations()
                                        && !config.getIncludeRawCopyrights()
                                        && config.isIncludeDiscardedText()
                                        && config.getTypedAreas().isEmpty())));
    }

    private OngoingStubbing<String> whenFulltextIsProcessed() throws Exception {
        return when(
                engine.fullTextToTEI(
                        any(File.class),
                        eq(GrobidModels.Flavor.ARTICLE_LIGHT),
                        eq(INPUT_MD5),
                        any(GrobidAnalysisConfig.class)));
    }

    private OngoingStubbing<String> whenFulltextBlankIsProcessed() throws Exception {
        return when(engine.fullTextToBlank(any(File.class), eq(INPUT_MD5), any(GrobidAnalysisConfig.class)));
    }

    private OngoingStubbing<List<BibDataSet>> whenReferencesAreProcessed() {
        return when(
                engine.processReferences(
                        any(File.class),
                        eq(GrobidModels.Flavor.ARTICLE_LIGHT),
                        eq(INPUT_MD5),
                        eq(1),
                        nullable(GrobidAnalysisConfig.class)));
    }

    private static BibDataSet bibDataSetWithBibTeX(String key, String bibTeX) {
        BiblioItem item = mock(BiblioItem.class);
        when(item.generateBibTeXKey()).thenReturn(key);
        when(item.toBibTeX(eq(key), any(GrobidAnalysisConfig.class))).thenReturn(bibTeX);
        BibDataSet bibDataSet = mock(BibDataSet.class);
        when(bibDataSet.getResBib()).thenReturn(item);
        return bibDataSet;
    }

    // engine pool

    /**
     * Runs the call with an engine pool that hands out {@link #engine} and records in
     * {@link #returnedEngines} what is given back to it.
     */
    private Response callWithPooledEngine(Callable<Response> call) throws Exception {
        return callWithPool(call, false);
    }

    /**
     * Runs the call with an engine pool that has no engine left within the configured time.
     */
    private Response callWithExhaustedPool(Callable<Response> call) throws Exception {
        return callWithPool(call, true);
    }

    private Response callWithPool(Callable<Response> call, boolean exhausted) throws Exception {
        try (MockedStatic<Engine> engineStatic = Mockito.mockStatic(Engine.class);
                MockedStatic<GrobidPoolingFactory> poolingFactory = Mockito.mockStatic(GrobidPoolingFactory.class)) {
            engineStatic.when(() -> Engine.getEngine(true)).thenAnswer(invocation -> {
                engineRequests++;
                if (exhausted) {
                    throw new NoSuchElementException();
                }
                return engine;
            });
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

    private <T> Answer<T> recordOriginFileAndReturn(T result) {
        return recordOriginFileAndThen(invocation -> result);
    }

    private <T> Answer<T> recordOriginFileAndThrow(RuntimeException exception) {
        return recordOriginFileAndThen(invocation -> {
            throw exception;
        });
    }

    private void writeAsset(String name, String content) throws IOException {
        Files.write(new File(assetDirectory, name).toPath(), content.getBytes(StandardCharsets.UTF_8));
    }

    // assertions

    private static void assertOk(Response response, String entity, String contentType) {
        assertThat(response.getStatus(), is(Response.Status.OK.getStatusCode()));
        assertThat(response.getEntity(), is(entity));
        assertThat(response.getHeaderString(HttpHeaders.CONTENT_TYPE), is(contentType));
    }

    private static void assertResponseWithoutEntity(Response response, Response.Status status) {
        assertThat(response.getStatus(), is(status.getStatusCode()));
        assertThat(response.getEntity(), is(nullValue()));
        assertThat(response.getHeaderString(HttpHeaders.CONTENT_TYPE), is(nullValue()));
    }

    /**
     * A 500 whose entity is the message of the exception, with no content type of its own.
     */
    private static void assertInternalServerError(Response response, String message) {
        assertThat(response.getStatus(), is(Response.Status.INTERNAL_SERVER_ERROR.getStatusCode()));
        assertThat(response.getEntity(), is(message));
        assertThat(response.getHeaderString(HttpHeaders.CONTENT_TYPE), is(nullValue()));
    }

    /**
     * A 503 without entity: no engine was obtained, so none is given back, and the input was
     * neither read nor copied.
     */
    private void assertPoolExhausted(Response response) throws IOException {
        assertResponseWithoutEntity(response, Response.Status.SERVICE_UNAVAILABLE);
        assertThat(engineRequests, is(1));
        assertThat(returnedEngines, is(empty()));
        assertThat(input.available(), is(INPUT_BYTES.length));
        verifyNoInteractions(engine);
    }

    private void assertEngineBorrowedAndReturnedOnce() {
        assertThat(engineRequests, is(1));
        assertThat(returnedEngines, contains(engine));
    }

    private void assertTempFileRemoved() {
        assertThat(originFile, is(notNullValue()));
        assertThat(originFile.exists(), is(false));
    }

    private static Map<String, String> unzip(byte[] zip) throws IOException {
        Map<String, String> entries = new HashMap<>();
        try (ZipInputStream zipStream = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry entry;
            while ((entry = zipStream.getNextEntry()) != null) {
                entries.put(entry.getName(), new String(zipStream.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return entries;
    }

    private static String md5InUpperCaseHex(byte[] content) {
        try {
            return String.format("%032X", new BigInteger(1, MessageDigest.getInstance("MD5").digest(content)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    // dispatch of the PDF annotation types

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
