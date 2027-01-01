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
package org.grobid.service;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import jakarta.ws.rs.DefaultValue;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.core.Response;
import org.glassfish.jersey.media.multipart.FormDataBodyPart;
import org.glassfish.jersey.media.multipart.FormDataContentDisposition;
import org.glassfish.jersey.media.multipart.FormDataParam;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.function.ThrowingRunnable;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import org.grobid.core.GrobidModels;
import org.grobid.core.engines.Engine;
import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.engines.tagging.TaggerFactory;
import org.grobid.core.factory.AbstractEngineFactory;
import org.grobid.core.factory.GrobidPoolingFactory;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.service.exceptions.GrobidServiceException;
import org.grobid.service.process.GrobidRestProcessFiles;
import org.grobid.service.process.GrobidRestProcessString;
import org.grobid.service.process.GrobidRestProcessTraining;
import org.grobid.service.util.ExpectedResponseType;
import org.grobid.service.util.GrobidRestUtils;

/**
 * Parameter parsing and routing of the REST resource to the process layer, with the process
 * layer mocked: no engine, no model and no Dropwizard application are involved.
 */
public class GrobidRestServiceParamsTest {

    private static final String POST_FULLTEXT_ASSET = "processFulltextAssetDocument_post";
    private static final String PUT_FULLTEXT_ASSET = "processStatelessFulltextAssetDocument";

    private static GrobidRestService target;

    private GrobidRestProcessFiles restProcessFiles;
    private GrobidRestProcessString restProcessString;
    private GrobidRestProcessTraining restProcessTraining;
    private InputStream input;
    /** What every method of the mocked process layer returns. */
    private Response processLayerResponse;

    /**
     * The constructor of the resource initialises grobid-home and borrows an engine from the pool
     * to preload the models: the static entry points are mocked for the time of the construction.
     */
    @BeforeClass
    public static void createServiceWithoutEngine() {
        GrobidServicePropConfiguration grobidConfiguration = new GrobidServicePropConfiguration();
        grobidConfiguration.setGrobidHome("grobid-home");
        GrobidServiceConfiguration configuration = new GrobidServiceConfiguration();
        configuration.setGrobid(grobidConfiguration);
        Engine engine = mock(Engine.class);

        try (MockedStatic<GrobidProperties> grobidProperties = Mockito.mockStatic(GrobidProperties.class);
                MockedStatic<AbstractEngineFactory> engineFactory = Mockito.mockStatic(AbstractEngineFactory.class);
                MockedStatic<Engine> engineStatic = Mockito.mockStatic(Engine.class);
                MockedStatic<GrobidPoolingFactory> poolingFactory = Mockito.mockStatic(GrobidPoolingFactory.class);
                MockedStatic<TaggerFactory> taggerFactory = Mockito.mockStatic(TaggerFactory.class)) {
            engineStatic.when(() -> Engine.getEngine(false)).thenReturn(engine);
            taggerFactory.when(TaggerFactory::hasFailures).thenReturn(false);

            target = new GrobidRestService(configuration);

            poolingFactory.verify(() -> GrobidPoolingFactory.returnEngine(engine));
        }
    }

    @Before
    public void setUp() throws Exception {
        input = new ByteArrayInputStream(new byte[]{'%', 'P', 'D', 'F'});
        processLayerResponse = Response.ok().build();
        restProcessFiles = processLayerMock(GrobidRestProcessFiles.class);
        restProcessString = processLayerMock(GrobidRestProcessString.class);
        restProcessTraining = processLayerMock(GrobidRestProcessTraining.class);

        target.setRestProcessFiles(restProcessFiles);
        target.setRestProcessString(restProcessString);
        // the training process layer is injected only: the field has no setter
        Field trainingField = GrobidRestService.class.getDeclaredField("restProcessTraining");
        trainingField.setAccessible(true);
        trainingField.set(target, restProcessTraining);
    }

    /**
     * A mock of a process layer class whose methods all answer {@link #processLayerResponse}.
     */
    private <T> T processLayerMock(Class<T> type) {
        return mock(
                type,
                invocation -> Response.class.equals(invocation.getMethod().getReturnType())
                        ? processLayerResponse
                        : Mockito.RETURNS_DEFAULTS.answer(invocation));
    }

    // header + funding

    @Test
    public void processHeaderFundingDocumentReturnXml_post_allParamsSet_routesParsedValues() {
        Response response = target.processHeaderFundingDocumentReturnXml_post(input, "1", "2", "1", "0", "true", null);

        verify(restProcessFiles).processStatelessHeaderFundingDocument(
                same(input),
                eq(1),
                eq(2),
                eq(true),
                eq(false),
                eq(true),
                eq(Collections.emptyList()));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processHeaderFundingDocumentReturnXml_post_complementaryFlags_routesParsedValues() {
        target.processHeaderFundingDocumentReturnXml_post(input, "2", "1", "0", "1", "0", null);

        verify(restProcessFiles).processStatelessHeaderFundingDocument(
                same(input),
                eq(2),
                eq(1),
                eq(false),
                eq(true),
                eq(false),
                eq(Collections.emptyList()));
    }

    @Test
    public void processHeaderFundingDocumentReturnXml_post_defaultValues_routesZeroAndFalse() {
        target.processHeaderFundingDocumentReturnXml_post(input, "0", "0", "0", "0", "0", null);

        verify(restProcessFiles).processStatelessHeaderFundingDocument(
                same(input),
                eq(0),
                eq(0),
                eq(false),
                eq(false),
                eq(false),
                eq(Collections.emptyList()));
    }

    @Test
    public void processHeaderFundingDocumentReturnXml_post_nonIntegerConsolidation_routesZero() {
        target.processHeaderFundingDocumentReturnXml_post(input, "yes", "1.5", "0", "0", "0", null);

        verify(restProcessFiles).processStatelessHeaderFundingDocument(
                same(input),
                eq(0),
                eq(0),
                eq(false),
                eq(false),
                eq(false),
                eq(Collections.emptyList()));
    }

    @Test
    public void processHeaderFundingDocumentReturnXml_post_nullParams_routesZeroAndFalse() {
        target.processHeaderFundingDocumentReturnXml_post(input, null, null, null, null, null, null);

        verify(restProcessFiles).processStatelessHeaderFundingDocument(
                same(input),
                eq(0),
                eq(0),
                eq(false),
                eq(false),
                eq(false),
                eq(Collections.emptyList()));
    }

    @Test
    public void processHeaderFundingDocumentReturnXml_post_declaredDefaults_areZero() {
        String handler = "processHeaderFundingDocumentReturnXml_post";

        assertThat(defaultValueOf(handler, GrobidRestService.CONSOLIDATE_HEADER), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.CONSOLIDATE_FUNDERS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_RAW_AFFILIATIONS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_RAW_COPYRIGHTS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_DISCARDED_TEXT), is("0"));
    }

    // header, PUT variants

    @Test
    public void processStatelessHeaderDocumentReturnXml_allParamsSet_routesParsedValuesAsXml() {
        Response response = target
                .processStatelessHeaderDocumentReturnXml(input, "3", "1", "0", "true", "0", 1, 4, "1", "header", null);

        verify(restProcessFiles).processStatelessHeaderDocument(
                same(input),
                eq(3),
                eq(true),
                eq(false),
                eq(true),
                eq(false),
                eq(1),
                eq(4),
                eq(Collections.emptyList()),
                eq(ExpectedResponseType.XML),
                eq(true),
                eq("header"));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processStatelessHeaderDocumentReturnXml_complementaryFlags_routesParsedValuesAsXml() {
        target.processStatelessHeaderDocumentReturnXml(input, "1", "0", "1", "0", "1", 0, 2, "0", null, null);

        verify(restProcessFiles).processStatelessHeaderDocument(
                same(input),
                eq(1),
                eq(false),
                eq(true),
                eq(false),
                eq(true),
                eq(0),
                eq(2),
                eq(Collections.emptyList()),
                eq(ExpectedResponseType.XML),
                eq(false),
                isNull());
    }

    @Test
    public void processStatelessHeaderDocumentReturnXml_declaredDefaults_areFirstPagesAndNoOption() {
        String handler = "processStatelessHeaderDocumentReturnXml";

        assertThat(defaultValueOf(handler, "start"), is("0"));
        assertThat(defaultValueOf(handler, "end"), is("2"));
        assertThat(defaultValueOf(handler, GrobidRestService.CONSOLIDATE_HEADER), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_RAW_AFFILIATIONS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_RAW_COPYRIGHTS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_DISCARDED_TEXT), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.DEBUG_MODE), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.MODELS), is(nullValue()));
    }

    @Test
    public void processStatelessHeaderDocumentReturnBibTeX_allParamsSet_routesParsedValuesAsBibTeX() {
        Response response = target
                .processStatelessHeaderDocumentReturnBibTeX(
                        input,
                        "2",
                        "0",
                        "1",
                        1,
                        3,
                        "true",
                        "header,name-header",
                        null);

        // the BibTeX variant has no includeDiscardedText parameter
        verify(restProcessFiles).processStatelessHeaderDocument(
                same(input),
                eq(2),
                eq(false),
                eq(true),
                eq(false),
                eq(false),
                eq(1),
                eq(3),
                eq(Collections.emptyList()),
                eq(ExpectedResponseType.BIBTEX),
                eq(true),
                eq("header,name-header"));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processStatelessHeaderDocumentReturnBibTeX_declaredDefaults_areFirstPagesAndNoOption() {
        String handler = "processStatelessHeaderDocumentReturnBibTeX";

        assertThat(defaultValueOf(handler, "start"), is("0"));
        assertThat(defaultValueOf(handler, "end"), is("2"));
        assertThat(defaultValueOf(handler, GrobidRestService.CONSOLIDATE_HEADER), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.DEBUG_MODE), is("0"));
    }

    // full text, POST and PUT

    @Test
    public void processFulltextDocument_post_allParamsSet_routesParsedValues() throws Exception {
        List<FormDataBodyPart> coordinates = Arrays.asList(coordinatePart("ref"), coordinatePart("biblStruct"));

        Response response = target.processFulltextDocument_post(
                input,
                "article/light",
                "1",
                "2",
                "3",
                "1",
                "0",
                "1",
                "0",
                2,
                7,
                "1",
                "0",
                "0",
                coordinates,
                "1",
                "fulltext",
                null);

        verify(restProcessFiles).processFulltextDocument(
                same(input),
                eq(GrobidModels.Flavor.ARTICLE_LIGHT),
                eq(1),
                eq(2),
                eq(3),
                eq(true),
                eq(true),
                eq(false),
                eq(false),
                eq(2),
                eq(7),
                eq(true),
                eq(false),
                eq(false),
                eq(Arrays.asList("ref", "biblStruct")),
                eq(true),
                eq("fulltext"),
                eq(Collections.emptyList()));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextDocument_put_allParamsSet_routesParsedValues() throws Exception {
        List<FormDataBodyPart> coordinates = Arrays.asList(coordinatePart("ref"), coordinatePart("biblStruct"));

        Response response = target.processFulltextDocument(
                input,
                "article/light",
                "1",
                "2",
                "3",
                "1",
                "0",
                "1",
                "0",
                2,
                7,
                "1",
                "0",
                "0",
                coordinates,
                "1",
                "fulltext",
                null);

        verify(restProcessFiles).processFulltextDocument(
                same(input),
                eq(GrobidModels.Flavor.ARTICLE_LIGHT),
                eq(1),
                eq(2),
                eq(3),
                eq(true),
                eq(true),
                eq(false),
                eq(false),
                eq(2),
                eq(7),
                eq(true),
                eq(false),
                eq(false),
                eq(Arrays.asList("ref", "biblStruct")),
                eq(true),
                eq("fulltext"),
                eq(Collections.emptyList()));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextDocument_put_complementaryFlags_routesParsedValues() throws Exception {
        target.processFulltextDocument(
                input,
                null,
                "3",
                "1",
                "2",
                "0",
                "1",
                "0",
                "1",
                -1,
                -1,
                "0",
                "true",
                "1",
                null,
                "0",
                null,
                null);

        verify(restProcessFiles).processFulltextDocument(
                same(input),
                isNull(),
                eq(3),
                eq(1),
                eq(2),
                eq(false),
                eq(false),
                eq(true),
                eq(true),
                eq(-1),
                eq(-1),
                eq(false),
                eq(true),
                eq(true),
                eq(Collections.emptyList()),
                eq(false),
                isNull(),
                eq(Collections.emptyList()));
    }

    @Test
    public void processFulltextDocument_put_blankFlavor_routesToBlankProcessingWithThePageRange() throws Exception {
        Response response = target.processFulltextDocument(
                input,
                "blank",
                "1",
                "1",
                "1",
                "1",
                "1",
                "1",
                "1",
                2,
                7,
                "0",
                "0",
                "0",
                null,
                "0",
                null,
                null);

        verify(restProcessFiles)
                .processFulltextDocumentBlank(same(input), eq(2), eq(7), anyBoolean(), anyBoolean(), anyList());
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextDocument_put_declaredDefaults_areAllPagesAndNoOption() {
        String handler = "processFulltextDocument";

        assertThat(defaultValueOf(handler, "start"), is("-1"));
        assertThat(defaultValueOf(handler, "end"), is("-1"));
        assertThat(defaultValueOf(handler, GrobidRestService.FLAVOR), is(nullValue()));
        assertThat(defaultValueOf(handler, GrobidRestService.CONSOLIDATE_HEADER), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.CONSOLIDATE_CITATIONS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.CONSOLIDATE_FUNDERS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_RAW_AFFILIATIONS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_RAW_CITATIONS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_RAW_COPYRIGHTS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_DISCARDED_TEXT), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.DEBUG_MODE), is("0"));
    }

    // full text with assets, POST and PUT

    @Test
    public void processFulltextAssetDocument_post_includeRawCitationsOnly_passesCitationsAndNotCopyrights()
            throws Exception {
        Response response = fulltextAssetWithRawFlags(POST_FULLTEXT_ASSET, "0", "1");

        verifyFulltextAssetRawFlags(true, false);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextAssetDocument_post_includeRawCopyrightsOnly_passesCopyrightsAndNotCitations()
            throws Exception {
        Response response = fulltextAssetWithRawFlags(POST_FULLTEXT_ASSET, "1", "0");

        verifyFulltextAssetRawFlags(false, true);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextAssetDocument_put_includeRawCitationsOnly_passesCitationsAndNotCopyrights()
            throws Exception {
        Response response = fulltextAssetWithRawFlags(PUT_FULLTEXT_ASSET, "0", "1");

        verifyFulltextAssetRawFlags(true, false);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextAssetDocument_put_includeRawCopyrightsOnly_passesCopyrightsAndNotCitations()
            throws Exception {
        Response response = fulltextAssetWithRawFlags(PUT_FULLTEXT_ASSET, "1", "0");

        verifyFulltextAssetRawFlags(false, true);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextAssetDocument_post_allParamsSet_routesParsedValues() throws Exception {
        List<FormDataBodyPart> coordinates = Arrays.asList(coordinatePart("figure"), coordinatePart("ref"));

        Response response = target.processFulltextAssetDocument_post(
                input,
                "sdo/ietf",
                "1",
                "2",
                "3",
                "1",
                "0",
                "0",
                2,
                7,
                "1",
                "0",
                "0",
                coordinates,
                "1",
                "segmentation,fulltext",
                null);

        verify(restProcessFiles).processStatelessFulltextAssetDocument(
                same(input),
                eq(GrobidModels.Flavor.IETF),
                eq(1),
                eq(2),
                eq(3),
                eq(true),
                eq(false),
                eq(false),
                eq(2),
                eq(7),
                eq(true),
                eq(false),
                eq(false),
                eq(Arrays.asList("figure", "ref")),
                eq(true),
                eq("segmentation,fulltext"),
                eq(Collections.emptyList()));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextAssetDocument_put_allParamsSet_routesParsedValues() throws Exception {
        List<FormDataBodyPart> coordinates = Arrays.asList(coordinatePart("figure"), coordinatePart("ref"));

        Response response = target.processStatelessFulltextAssetDocument(
                input,
                "sdo/ietf",
                "1",
                "2",
                "3",
                "1",
                "0",
                "0",
                2,
                7,
                "1",
                "0",
                "0",
                coordinates,
                "1",
                "segmentation,fulltext",
                null);

        verify(restProcessFiles).processStatelessFulltextAssetDocument(
                same(input),
                eq(GrobidModels.Flavor.IETF),
                eq(1),
                eq(2),
                eq(3),
                eq(true),
                eq(false),
                eq(false),
                eq(2),
                eq(7),
                eq(true),
                eq(false),
                eq(false),
                eq(Arrays.asList("figure", "ref")),
                eq(true),
                eq("segmentation,fulltext"),
                eq(Collections.emptyList()));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextAssetDocument_post_complementaryParams_routesParsedValues() throws Exception {
        target.processFulltextAssetDocument_post(
                input,
                null,
                "3",
                "1",
                "2",
                "0",
                "true",
                "true",
                7,
                2,
                "0",
                "true",
                "0",
                null,
                "0",
                null,
                null);

        verify(restProcessFiles).processStatelessFulltextAssetDocument(
                same(input),
                isNull(),
                eq(3),
                eq(1),
                eq(2),
                eq(false),
                eq(true),
                eq(true),
                eq(7),
                eq(2),
                eq(false),
                eq(true),
                eq(false),
                eq(Collections.emptyList()),
                eq(false),
                isNull(),
                eq(Collections.emptyList()));
    }

    @Test
    public void processFulltextAssetDocument_put_complementaryParams_routesParsedValues() throws Exception {
        target.processStatelessFulltextAssetDocument(
                input,
                null,
                "3",
                "1",
                "2",
                "0",
                "true",
                "true",
                7,
                2,
                "0",
                "true",
                "0",
                null,
                "0",
                null,
                null);

        verify(restProcessFiles).processStatelessFulltextAssetDocument(
                same(input),
                isNull(),
                eq(3),
                eq(1),
                eq(2),
                eq(false),
                eq(true),
                eq(true),
                eq(7),
                eq(2),
                eq(false),
                eq(true),
                eq(false),
                eq(Collections.emptyList()),
                eq(false),
                isNull(),
                eq(Collections.emptyList()));
    }

    @Test
    public void processFulltextAssetDocument_post_nonIntegerConsolidation_routesZero() throws Exception {
        target.processFulltextAssetDocument_post(
                input,
                null,
                "true",
                "",
                " 1",
                "0",
                "0",
                "0",
                -1,
                -1,
                null,
                null,
                "0",
                null,
                "0",
                null,
                null);

        verifyFulltextAssetConsolidation(0, 0, 0);
    }

    @Test
    public void processFulltextAssetDocument_post_nullConsolidation_routesZero() throws Exception {
        target.processFulltextAssetDocument_post(
                input,
                null,
                null,
                null,
                null,
                "0",
                "0",
                "0",
                -1,
                -1,
                null,
                null,
                "0",
                null,
                "0",
                null,
                null);

        verifyFulltextAssetConsolidation(0, 0, 0);
    }

    @Test
    public void processFulltextAssetDocument_put_nonIntegerConsolidation_routesZero() throws Exception {
        target.processStatelessFulltextAssetDocument(
                input,
                null,
                "x",
                "2",
                "one",
                "0",
                "0",
                "0",
                -1,
                -1,
                null,
                null,
                "0",
                null,
                "0",
                null,
                null);

        verifyFulltextAssetConsolidation(0, 2, 0);
    }

    @Test
    public void processFulltextAssetDocument_includeTextStyles_isPassed() throws Exception {
        target.processFulltextAssetDocument_post(
                input,
                null,
                "0",
                "0",
                "0",
                "0",
                "0",
                "0",
                -1,
                -1,
                null,
                null,
                "1",
                null,
                "0",
                null,
                null);

        verify(restProcessFiles).processStatelessFulltextAssetDocument(
                same(input),
                isNull(),
                eq(0),
                eq(0),
                eq(0),
                eq(false),
                eq(false),
                eq(false),
                eq(-1),
                eq(-1),
                eq(false),
                eq(false),
                eq(true),
                eq(Collections.emptyList()),
                eq(false),
                isNull(),
                eq(Collections.emptyList()));
        assertThat(defaultValueOf(POST_FULLTEXT_ASSET, GrobidRestService.INCLUDE_TEXT_STYLES), is("0"));
        assertThat(defaultValueOf(PUT_FULLTEXT_ASSET, GrobidRestService.INCLUDE_TEXT_STYLES), is("0"));
    }

    @Test
    public void processFulltextAssetDocument_post_knownFlavorLabels_routeTheFlavor() throws Exception {
        assertThat(fulltextAssetFlavorFor(POST_FULLTEXT_ASSET, "article/light"), is(GrobidModels.Flavor.ARTICLE_LIGHT));
        assertThat(
                fulltextAssetFlavorFor(POST_FULLTEXT_ASSET, "article/light-ref"),
                is(GrobidModels.Flavor.ARTICLE_LIGHT_WITH_REFERENCES));
        assertThat(fulltextAssetFlavorFor(POST_FULLTEXT_ASSET, "sdo/3gpp"), is(GrobidModels.Flavor._3GPP));
        assertThat(fulltextAssetFlavorFor(POST_FULLTEXT_ASSET, "sdo/ietf"), is(GrobidModels.Flavor.IETF));
    }

    @Test
    public void processFulltextAssetDocument_post_flavorLabelInOtherCase_routesTheFlavor() throws Exception {
        assertThat(fulltextAssetFlavorFor(POST_FULLTEXT_ASSET, "Article/LIGHT"), is(GrobidModels.Flavor.ARTICLE_LIGHT));
    }

    @Test
    public void processFulltextAssetDocument_post_noFlavor_routesNullFlavor() throws Exception {
        assertThat(fulltextAssetFlavorFor(POST_FULLTEXT_ASSET, null), is(nullValue()));
    }

    @Test
    public void processFulltextAssetDocument_post_emptyFlavor_routesNullFlavor() throws Exception {
        // the console sends an empty value for "No flavor"
        assertThat(fulltextAssetFlavorFor(POST_FULLTEXT_ASSET, ""), is(nullValue()));
        assertThat(fulltextAssetFlavorFor(POST_FULLTEXT_ASSET, " "), is(nullValue()));
    }

    @Test
    public void unknownFlavor_isRejectedWithTheKnownLabels() {
        assertUnknownFlavor("article/heavy", () -> fulltextAssetFlavorFor(POST_FULLTEXT_ASSET, "article/heavy"));
        assertUnknownFlavor("article/heavy", () -> fulltextAssetFlavorFor(PUT_FULLTEXT_ASSET, "article/heavy"));
        // the enum constant name is not a label
        assertUnknownFlavor("ARTICLE_LIGHT", () -> fulltextAssetFlavorFor(POST_FULLTEXT_ASSET, "ARTICLE_LIGHT"));
        assertUnknownFlavor(
                "article/heavy",
                () -> target.processStatelessReferencesDocumentReturnXml_post(
                        input,
                        "article/heavy",
                        "0",
                        "0",
                        "0",
                        null));
        assertUnknownFlavor(
                "article/heavy",
                () -> target.processStatelessReferencesDocumentReturnBibTeX_post(
                        input,
                        "article/heavy",
                        "0",
                        "0",
                        "0",
                        null));
        assertUnknownFlavor(
                "article/heavy",
                () -> target.createTraining_post(input, filePart("paper.pdf"), "article/heavy"));
        verifyNoMoreInteractions(restProcessFiles, restProcessTraining);
    }

    @Test
    public void processFulltextAssetDocument_put_knownFlavor_routesTheFlavor() throws Exception {
        assertThat(
                fulltextAssetFlavorFor(PUT_FULLTEXT_ASSET, "article/light-ref"),
                is(GrobidModels.Flavor.ARTICLE_LIGHT_WITH_REFERENCES));
    }

    @Test
    public void processFulltextAssetDocument_post_generateIDsAndSegmentSentences_areTrueForOneAndTrueOnly()
            throws Exception {
        assertThat(fulltextAssetGenerateAndSegmentFor(POST_FULLTEXT_ASSET, "1", "true"), is(new boolean[]{true, true}));
        assertThat(
                fulltextAssetGenerateAndSegmentFor(POST_FULLTEXT_ASSET, "true", "0"),
                is(new boolean[]{true, false}));
        assertThat(fulltextAssetGenerateAndSegmentFor(POST_FULLTEXT_ASSET, "0", "1"), is(new boolean[]{false, true}));
        assertThat(
                fulltextAssetGenerateAndSegmentFor(POST_FULLTEXT_ASSET, null, null),
                is(new boolean[]{false, false}));
        assertThat(
                fulltextAssetGenerateAndSegmentFor(POST_FULLTEXT_ASSET, "false", ""),
                is(new boolean[]{false, false}));
        assertThat(
                fulltextAssetGenerateAndSegmentFor(POST_FULLTEXT_ASSET, "2", "yes"),
                is(new boolean[]{false, false}));
    }

    @Test
    public void processFulltextAssetDocument_put_generateIDsAndSegmentSentences_areTrueForOneAndTrueOnly()
            throws Exception {
        assertThat(fulltextAssetGenerateAndSegmentFor(PUT_FULLTEXT_ASSET, "1", "0"), is(new boolean[]{true, false}));
        assertThat(
                fulltextAssetGenerateAndSegmentFor(PUT_FULLTEXT_ASSET, null, "true"),
                is(new boolean[]{false, true}));
    }

    @Test
    public void processFulltextAssetDocument_post_noTeiCoordinates_routesEmptyList() throws Exception {
        assertThat(fulltextAssetCoordinatesFor(POST_FULLTEXT_ASSET, null), is(Collections.emptyList()));
        assertThat(
                fulltextAssetCoordinatesFor(POST_FULLTEXT_ASSET, Collections.emptyList()),
                is(Collections.emptyList()));
    }

    @Test
    public void processFulltextAssetDocument_post_severalTeiCoordinates_routesTheirValuesInOrder() throws Exception {
        List<FormDataBodyPart> coordinates = Arrays
                .asList(
                        coordinatePart("persName"),
                        coordinatePart("figure"),
                        coordinatePart("ref"),
                        coordinatePart("ref"));

        assertThat(
                fulltextAssetCoordinatesFor(POST_FULLTEXT_ASSET, coordinates),
                is(Arrays.asList("persName", "figure", "ref", "ref")));
    }

    @Test
    public void processFulltextAssetDocument_put_severalTeiCoordinates_routesTheirValuesInOrder() throws Exception {
        List<FormDataBodyPart> coordinates = Arrays.asList(coordinatePart("s"), coordinatePart("biblStruct"));

        assertThat(fulltextAssetCoordinatesFor(PUT_FULLTEXT_ASSET, coordinates), is(Arrays.asList("s", "biblStruct")));
    }

    @Test
    public void processFulltextAssetDocument_post_declaredDefaults_areAllPagesAndNoOption() {
        assertFulltextAssetDeclaredDefaults(POST_FULLTEXT_ASSET);
    }

    @Test
    public void processFulltextAssetDocument_put_declaredDefaults_areAllPagesAndNoOption() {
        assertFulltextAssetDeclaredDefaults(PUT_FULLTEXT_ASSET);
    }

    // patent citations

    @Test
    public void processCitationPatentPDF_allParamsSet_routesParsedValues() throws Exception {
        Response response = target.processCitationPatentPDF(input, "2", "1");

        verify(restProcessFiles).processCitationPatentPDF(same(input), eq(2), eq(true));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processCitationPatentPDF_defaultAndInvalidValues_routesZeroAndFalse() throws Exception {
        target.processCitationPatentPDF(input, "none", "0");

        verify(restProcessFiles).processCitationPatentPDF(same(input), eq(0), eq(false));
    }

    @Test
    public void processCitationPatentPDF_declaredDefaults_areZero() {
        assertThat(defaultValueOf("processCitationPatentPDF", GrobidRestService.CONSOLIDATE_CITATIONS), is("0"));
        assertThat(defaultValueOf("processCitationPatentPDF", GrobidRestService.INCLUDE_RAW_CITATIONS), is("0"));
    }

    @Test
    public void processCitationPatentTXT_post_allParamsSet_routesParsedValues() {
        Response response = target.processCitationPatentTXT_post("as described in EP 1 234 567 A1", "1", "true");

        verify(restProcessString).processCitationPatentTXT("as described in EP 1 234 567 A1", 1, true);
        verifyNoMoreInteractions(restProcessString);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processCitationPatentTXT_post_defaultAndInvalidValues_routesZeroAndFalse() {
        target.processCitationPatentTXT_post("some text", "1,5", "0");

        verify(restProcessString).processCitationPatentTXT("some text", 0, false);
    }

    @Test
    public void processCitationPatentTXT_post_declaredDefaults_areZero() {
        assertThat(defaultValueOf("processCitationPatentTXT_post", GrobidRestService.CONSOLIDATE_CITATIONS), is("0"));
        assertThat(defaultValueOf("processCitationPatentTXT_post", GrobidRestService.INCLUDE_RAW_CITATIONS), is("0"));
    }

    @Test
    public void processCitationPatentST36_plainInput_routesTheSameContentAndParsedValues() throws Exception {
        byte[] st36 = "<patent-document/>".getBytes(StandardCharsets.UTF_8);

        Response response = target.processCitationPatentST36(new ByteArrayInputStream(st36), "1", "1");

        ArgumentCaptor<InputStream> routed = ArgumentCaptor.forClass(InputStream.class);
        verify(restProcessFiles).processCitationPatentST36(routed.capture(), eq(1), eq(true));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(routed.getValue().readAllBytes(), is(st36));
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processCitationPatentST36_gzipInput_routesTheDecompressedContent() throws Exception {
        byte[] st36 = "<patent-document/>".getBytes(StandardCharsets.UTF_8);

        target.processCitationPatentST36(new ByteArrayInputStream(gzip(st36)), "0", "0");

        ArgumentCaptor<InputStream> routed = ArgumentCaptor.forClass(InputStream.class);
        verify(restProcessFiles).processCitationPatentST36(routed.capture(), eq(0), eq(false));
        assertThat(routed.getValue().readAllBytes(), is(st36));
    }

    @Test
    public void processCitationPatentST36_declaredDefaults_areZero() {
        assertThat(defaultValueOf("processCitationPatentST36", GrobidRestService.CONSOLIDATE_CITATIONS), is("0"));
        assertThat(defaultValueOf("processCitationPatentST36", GrobidRestService.INCLUDE_RAW_CITATIONS), is("0"));
    }

    @Test
    public void annotatePDFPatentCitation_allParamsSet_routesParsedValues() throws Exception {
        Response response = target.annotatePDFPatentCitation(input, "2", "true");

        verify(restProcessFiles).annotateCitationPatentPDF(same(input), eq(2), eq(true));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void annotatePDFPatentCitation_defaultAndInvalidValues_routesZeroAndFalse() throws Exception {
        target.annotatePDFPatentCitation(input, null, "no");

        verify(restProcessFiles).annotateCitationPatentPDF(same(input), eq(0), eq(false));
    }

    @Test
    public void annotatePDFPatentCitation_declaredDefaults_areZero() {
        assertThat(defaultValueOf("annotatePDFPatentCitation", GrobidRestService.CONSOLIDATE_CITATIONS), is("0"));
        assertThat(defaultValueOf("annotatePDFPatentCitation", GrobidRestService.INCLUDE_RAW_CITATIONS), is("0"));
    }

    // PDF annotations

    @Test
    public void processAnnotatePDF_typeZero_routesCitationAnnotationWithTheUploadedFileName() throws Exception {
        Response response = target.processAnnotatePDF(input, filePart("paper.pdf"), "1", "2", "1", "0", 0);

        verify(restProcessFiles).processPDFAnnotation(
                same(input),
                eq("paper.pdf"),
                eq(1),
                eq(2),
                eq(true),
                eq(false),
                eq(GrobidRestUtils.Annotation.CITATION));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processAnnotatePDF_typeOne_routesBlockAnnotation() throws Exception {
        target.processAnnotatePDF(input, filePart("paper.pdf"), "2", "1", "0", "1", 1);

        verify(restProcessFiles).processPDFAnnotation(
                same(input),
                eq("paper.pdf"),
                eq(2),
                eq(1),
                eq(false),
                eq(true),
                eq(GrobidRestUtils.Annotation.BLOCK));
    }

    @Test
    public void processAnnotatePDF_typeTwo_routesFigureAnnotation() throws Exception {
        target.processAnnotatePDF(input, filePart("other name.pdf"), "0", "0", "0", "0", 2);

        verify(restProcessFiles).processPDFAnnotation(
                same(input),
                eq("other name.pdf"),
                eq(0),
                eq(0),
                eq(false),
                eq(false),
                eq(GrobidRestUtils.Annotation.FIGURE));
    }

    @Test
    public void processPDFReferenceAnnotation_allParamsSet_routesParsedValues() throws Exception {
        Response response = target.processPDFReferenceAnnotation(input, "1", "2", "1", "0");

        verify(restProcessFiles).processPDFReferenceAnnotation(same(input), eq(1), eq(2), eq(true), eq(false));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processPDFReferenceAnnotation_complementaryFlags_routesParsedValues() throws Exception {
        target.processPDFReferenceAnnotation(input, "2", "1", "0", "true");

        verify(restProcessFiles).processPDFReferenceAnnotation(same(input), eq(2), eq(1), eq(false), eq(true));
    }

    // references, PUT variants

    @Test
    public void processStatelessReferencesDocumentReturnXml_allParamsSet_routesParsedValuesAsXml() {
        Response response = target.processStatelessReferencesDocumentReturnXml(
                input,
                "article/light-ref",
                "1",
                "1",
                "1",
                "citation");

        verify(restProcessFiles).processStatelessReferencesDocument(
                same(input),
                eq(GrobidModels.Flavor.ARTICLE_LIGHT_WITH_REFERENCES),
                eq(1),
                eq(true),
                eq(ExpectedResponseType.XML),
                eq(true),
                eq("citation"));
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processStatelessReferencesDocumentReturnBibTeX_allParamsSet_routesParsedValuesAsBibTeX() {
        Response response = target.processStatelessReferencesDocumentReturnBibTeX(input, null, "2", "0", "0", null);

        verify(restProcessFiles).processStatelessReferencesDocument(
                same(input),
                isNull(),
                eq(2),
                eq(false),
                eq(ExpectedResponseType.BIBTEX),
                eq(false),
                isNull());
        verifyNoMoreInteractions(restProcessFiles);
        assertThat(response, sameInstance(processLayerResponse));
    }

    // text services, PUT variants

    @Test
    public void processDate_put_routesTheDate() {
        Response response = target.processDate("November 14 1999");

        verify(restProcessString).processDate("November 14 1999");
        verifyNoMoreInteractions(restProcessString);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processNamesHeader_put_routesTheNames() {
        Response response = target.processNamesHeader("John Doe and Jane Smith");

        verify(restProcessString).processNamesHeader("John Doe and Jane Smith");
        verifyNoMoreInteractions(restProcessString);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processNamesCitation_put_routesTheNames() {
        Response response = target.processNamesCitation("J. Doe, J. Smith");

        verify(restProcessString).processNamesCitation("J. Doe, J. Smith");
        verifyNoMoreInteractions(restProcessString);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processAffiliations_put_routesTheAffiliations() {
        Response response = target.processAffiliations("Stanford University, CA, USA");

        verify(restProcessString).processAffiliations("Stanford University, CA, USA");
        verifyNoMoreInteractions(restProcessString);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processCitationReturnXml_put_allParamsSet_routesConfigAsXml() {
        Response response = target.processCitationReturnXml("Graff, Expert. Opin. (2002)", "2", "1");

        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(restProcessString)
                .processCitation(eq("Graff, Expert. Opin. (2002)"), config.capture(), eq(ExpectedResponseType.XML));
        verifyNoMoreInteractions(restProcessString);
        assertThat(config.getValue().getConsolidateCitations(), is(2));
        assertThat(config.getValue().getIncludeRawCitations(), is(true));
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processCitationReturnXml_put_defaultAndInvalidValues_routesZeroAndFalse() {
        target.processCitationReturnXml("Graff, Expert. Opin. (2002)", "two", "0");

        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(restProcessString)
                .processCitation(eq("Graff, Expert. Opin. (2002)"), config.capture(), eq(ExpectedResponseType.XML));
        assertThat(config.getValue().getConsolidateCitations(), is(0));
        assertThat(config.getValue().getIncludeRawCitations(), is(false));
    }

    @Test
    public void processCitationReturnBibTeX_put_allParamsSet_routesConfigAsBibTeX() {
        Response response = target.processCitationReturnBibTeX("Graff, Expert. Opin. (2002)", "1", "true");

        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(restProcessString)
                .processCitation(eq("Graff, Expert. Opin. (2002)"), config.capture(), eq(ExpectedResponseType.BIBTEX));
        verifyNoMoreInteractions(restProcessString);
        assertThat(config.getValue().getConsolidateCitations(), is(1));
        assertThat(config.getValue().getIncludeRawCitations(), is(true));
        assertThat(response, sameInstance(processLayerResponse));
    }

    // citation list

    @Test
    public void processCitationListReturnXml_post_allParamsSet_routesTheListAndConfigAsXml() {
        List<String> citations = Arrays.asList("Graff (2002)", "", "Doe (2010)");

        Response response = target.processCitationListReturnXml_post(citations, "1", "1");

        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(restProcessString)
                .processCitationList(same(citations), config.capture(), eq(ExpectedResponseType.XML));
        verifyNoMoreInteractions(restProcessString);
        assertThat(config.getValue().getConsolidateCitations(), is(1));
        assertThat(config.getValue().getIncludeRawCitations(), is(true));
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processCitationListReturnXml_post_defaultAndInvalidValues_routesZeroAndFalse() {
        List<String> citations = Collections.singletonList("Graff (2002)");

        target.processCitationListReturnXml_post(citations, "many", "0");

        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(restProcessString)
                .processCitationList(same(citations), config.capture(), eq(ExpectedResponseType.XML));
        assertThat(config.getValue().getConsolidateCitations(), is(0));
        assertThat(config.getValue().getIncludeRawCitations(), is(false));
    }

    @Test
    public void processCitationListReturnBibTeX_post_allParamsSet_routesTheListAndConfigAsBibTeX() {
        List<String> citations = Arrays.asList("Graff (2002)", "Doe (2010)");

        Response response = target.processCitationListReturnBibTeX_post(citations, "2", "true");

        ArgumentCaptor<GrobidAnalysisConfig> config = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(restProcessString)
                .processCitationList(same(citations), config.capture(), eq(ExpectedResponseType.BIBTEX));
        verifyNoMoreInteractions(restProcessString);
        assertThat(config.getValue().getConsolidateCitations(), is(2));
        assertThat(config.getValue().getIncludeRawCitations(), is(true));
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processCitationList_declaredDefaults_areZero() {
        for (String handler : Arrays
                .asList("processCitationListReturnXml_post", "processCitationListReturnBibTeX_post")) {
            assertThat(defaultValueOf(handler, GrobidRestService.CONSOLIDATE_CITATIONS), is("0"));
            assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_RAW_CITATIONS), is("0"));
        }
    }

    // funding and acknowledgement

    @Test
    public void processFundingAcknowledgementPost_generateIDsOnly_routesParsedValues() {
        Response response = target.processFundingAcknowledgementPost("Funded by ANR grant 42.", "1", "0");

        verify(restProcessString).processFundingAcknowledgement("Funded by ANR grant 42.", true, false);
        verifyNoMoreInteractions(restProcessString);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFundingAcknowledgementPost_segmentSentencesOnly_routesParsedValues() {
        target.processFundingAcknowledgementPost("Funded by ANR grant 42.", "0", "true");

        verify(restProcessString).processFundingAcknowledgement("Funded by ANR grant 42.", false, true);
    }

    @Test
    public void processFundingAcknowledgementPost_nullOrOtherValues_routesFalse() {
        target.processFundingAcknowledgementPost("Funded by ANR grant 42.", null, "yes");

        verify(restProcessString).processFundingAcknowledgement("Funded by ANR grant 42.", false, false);
    }

    @Test
    public void processFundingAcknowledgementPost_declaredDefaults_areZero() {
        assertThat(defaultValueOf("processFundingAcknowledgementPost", "generateIDs"), is("0"));
        assertThat(defaultValueOf("processFundingAcknowledgementPost", "segmentSentences"), is("0"));
    }

    // training

    @Test
    public void trainModel_incrementalSet_routesParsedValues() {
        Response response = target.trainModel("header", "BidLSTM_CRF", "full", 0.8, 5, "1");

        verify(restProcessTraining).trainModel("header", "BidLSTM_CRF", "full", 0.8, 5, true);
        verifyNoMoreInteractions(restProcessTraining);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void trainModel_incrementalNotSet_routesFalse() {
        target.trainModel("date", "crf", "split", 0.9, 10, "0");

        verify(restProcessTraining).trainModel("date", "crf", "split", 0.9, 10, false);
    }

    @Test
    public void trainModel_declaredDefaults_areCrfSplitAtNinetyPercent() {
        assertThat(defaultValueOf("trainModel", "architecture"), is("crf"));
        assertThat(defaultValueOf("trainModel", "type"), is("split"));
        assertThat(defaultValueOf("trainModel", "ratio"), is("0.9"));
        assertThat(defaultValueOf("trainModel", "n"), is("10"));
        assertThat(defaultValueOf("trainModel", "incremental"), is("0"));
        assertThat(defaultValueOf("trainModel", "model"), is(nullValue()));
    }

    @Test
    public void resultTraining_routesTheToken() {
        Response response = target.resultTraining("token-1");

        verify(restProcessTraining).resultTraining("token-1");
        verifyNoMoreInteractions(restProcessTraining);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void allTraining_routesToTheTrainingLayer() {
        Response response = target.allTraining();

        verify(restProcessTraining).allTraining();
        verifyNoMoreInteractions(restProcessTraining);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void killTraining_routesTheToken() {
        Response response = target.killTraining("token-2");

        verify(restProcessTraining).killTraining("token-2");
        verifyNoMoreInteractions(restProcessTraining);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void getModel_get_routesModelAndArchitecture() {
        Response response = target.getModel("header", "BidLSTM_CRF");

        verify(restProcessTraining).getModel("header", "BidLSTM_CRF");
        verifyNoMoreInteractions(restProcessTraining);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void getModel_post_routesModelAndArchitecture() {
        Response response = target.getModel_post("citation", null);

        verify(restProcessTraining).getModel("citation", null);
        verifyNoMoreInteractions(restProcessTraining);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void createTraining_post_knownFlavor_routesFileNameAndFlavor() {
        Response response = target.createTraining_post(input, filePart("paper.pdf"), "article/light-ref");

        verify(restProcessTraining)
                .createTraining(same(input), eq("paper.pdf"), eq(GrobidModels.Flavor.ARTICLE_LIGHT_WITH_REFERENCES));
        verifyNoMoreInteractions(restProcessTraining);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void createTraining_post_noFlavor_routesNullFlavor() {
        target.createTraining_post(input, filePart("paper.pdf"), null);

        verify(restProcessTraining).createTraining(same(input), eq("paper.pdf"), isNull());
    }

    // helpers

    private static void assertUnknownFlavor(String flavor, ThrowingRunnable call) {
        GrobidServiceException exception = assertThrows(GrobidServiceException.class, call);
        assertThat(exception.getResponseCode(), is(Response.Status.BAD_REQUEST));
        assertThat(
                exception.getMessage(),
                is(
                        "[GENERAL] Unknown flavor: "
                                + flavor
                                + ". Known flavors: blank, article/light, article/light-ref, sdo/3gpp, sdo/ietf"));
    }

    private static FormDataBodyPart coordinatePart(String value) {
        FormDataBodyPart part = mock(FormDataBodyPart.class);
        when(part.getValueAs(String.class)).thenReturn(value);
        return part;
    }

    private static FormDataBodyPart filePart(String fileName) {
        FormDataContentDisposition contentDisposition = mock(FormDataContentDisposition.class);
        when(contentDisposition.getFileName()).thenReturn(fileName);
        FormDataBodyPart part = mock(FormDataBodyPart.class);
        when(part.getFormDataContentDisposition()).thenReturn(contentDisposition);
        return part;
    }

    private static byte[] gzip(byte[] content) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(content);
        }
        return bytes.toByteArray();
    }

    /**
     * The value of the {@link DefaultValue} declared on the form parameter of a handler, which
     * Jersey applies when the client does not send the parameter; null when there is none.
     */
    private static String defaultValueOf(String handlerName, String parameterName) {
        for (Method method : GrobidRestService.class.getMethods()) {
            if (!method.getName().equals(handlerName)) {
                continue;
            }
            for (Annotation[] annotations : method.getParameterAnnotations()) {
                String name = null;
                String defaultValue = null;
                for (Annotation annotation : annotations) {
                    if (annotation instanceof FormDataParam) {
                        name = ((FormDataParam) annotation).value();
                    } else if (annotation instanceof FormParam) {
                        name = ((FormParam) annotation).value();
                    } else if (annotation instanceof DefaultValue) {
                        defaultValue = ((DefaultValue) annotation).value();
                    }
                }
                if (parameterName.equals(name)) {
                    return defaultValue;
                }
            }
        }
        throw new AssertionError("No form parameter '" + parameterName + "' on handler " + handlerName);
    }

    private void assertFulltextAssetDeclaredDefaults(String handler) {
        assertThat(defaultValueOf(handler, "start"), is("-1"));
        assertThat(defaultValueOf(handler, "end"), is("-1"));
        assertThat(defaultValueOf(handler, GrobidRestService.FLAVOR), is(nullValue()));
        assertThat(defaultValueOf(handler, GrobidRestService.CONSOLIDATE_HEADER), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.CONSOLIDATE_CITATIONS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.CONSOLIDATE_FUNDERS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_RAW_AFFILIATIONS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_RAW_CITATIONS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.INCLUDE_RAW_COPYRIGHTS), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.DEBUG_MODE), is("0"));
        assertThat(defaultValueOf(handler, GrobidRestService.MODELS), is(nullValue()));
        assertThat(defaultValueOf(handler, "generateIDs"), is(nullValue()));
        assertThat(defaultValueOf(handler, "segmentSentences"), is(nullValue()));
        assertThat(defaultValueOf(handler, "teiCoordinates"), is(nullValue()));
    }

    /**
     * Calls the POST or the PUT handler of the full text with assets, everything at its default
     * value except what is given.
     */
    private Response fulltextAsset(
            String handler,
            String flavor,
            String includeRawCopyrights,
            String includeRawCitations,
            String generateIDs,
            String segmentSentences,
            List<FormDataBodyPart> coordinates) throws Exception {
        if (POST_FULLTEXT_ASSET.equals(handler)) {
            return target.processFulltextAssetDocument_post(
                    input,
                    flavor,
                    "0",
                    "0",
                    "0",
                    "0",
                    includeRawCopyrights,
                    includeRawCitations,
                    -1,
                    -1,
                    generateIDs,
                    segmentSentences,
                    "0",
                    coordinates,
                    "0",
                    null,
                    null);
        }
        return target.processStatelessFulltextAssetDocument(
                input,
                flavor,
                "0",
                "0",
                "0",
                "0",
                includeRawCopyrights,
                includeRawCitations,
                -1,
                -1,
                generateIDs,
                segmentSentences,
                "0",
                coordinates,
                "0",
                null,
                null);
    }

    private Response fulltextAssetWithRawFlags(String handler, String includeRawCopyrights, String includeRawCitations)
            throws Exception {
        return fulltextAsset(handler, null, includeRawCopyrights, includeRawCitations, null, null, null);
    }

    private void verifyFulltextAssetRawFlags(boolean includeRawCitations, boolean includeRawCopyrights)
            throws Exception {
        verify(restProcessFiles).processStatelessFulltextAssetDocument(
                same(input),
                isNull(),
                eq(0),
                eq(0),
                eq(0),
                eq(false),
                eq(includeRawCitations),
                eq(includeRawCopyrights),
                eq(-1),
                eq(-1),
                eq(false),
                eq(false),
                eq(false),
                eq(Collections.emptyList()),
                eq(false),
                isNull(),
                eq(Collections.emptyList()));
        verifyNoMoreInteractions(restProcessFiles);
    }

    private void verifyFulltextAssetConsolidation(int header, int citations, int funders) throws Exception {
        verify(restProcessFiles).processStatelessFulltextAssetDocument(
                same(input),
                isNull(),
                eq(header),
                eq(citations),
                eq(funders),
                eq(false),
                eq(false),
                eq(false),
                eq(-1),
                eq(-1),
                eq(false),
                eq(false),
                eq(false),
                eq(Collections.emptyList()),
                eq(false),
                isNull(),
                eq(Collections.emptyList()));
        verifyNoMoreInteractions(restProcessFiles);
    }

    /**
     * The flavor routed to the process layer for the given value of the flavor parameter.
     */
    private GrobidModels.Flavor fulltextAssetFlavorFor(String handler, String flavor) throws Exception {
        Mockito.clearInvocations(restProcessFiles);
        fulltextAsset(handler, flavor, "0", "0", null, null, null);

        ArgumentCaptor<GrobidModels.Flavor> routed = ArgumentCaptor.forClass(GrobidModels.Flavor.class);
        verify(restProcessFiles).processStatelessFulltextAssetDocument(
                same(input),
                routed.capture(),
                anyInt(),
                anyInt(),
                anyInt(),
                anyBoolean(),
                anyBoolean(),
                anyBoolean(),
                anyInt(),
                anyInt(),
                anyBoolean(),
                anyBoolean(),
                eq(false),
                anyList(),
                anyBoolean(),
                any(),
                eq(Collections.emptyList()));
        return routed.getValue();
    }

    /**
     * The generateIDs and segmentSentences values routed to the process layer, in this order.
     */
    private boolean[] fulltextAssetGenerateAndSegmentFor(String handler, String generateIDs, String segmentSentences)
            throws Exception {
        Mockito.clearInvocations(restProcessFiles);
        fulltextAsset(handler, null, "0", "0", generateIDs, segmentSentences, null);

        ArgumentCaptor<Boolean> generate = ArgumentCaptor.forClass(Boolean.class);
        ArgumentCaptor<Boolean> segment = ArgumentCaptor.forClass(Boolean.class);
        verify(restProcessFiles).processStatelessFulltextAssetDocument(
                same(input),
                any(),
                anyInt(),
                anyInt(),
                anyInt(),
                anyBoolean(),
                anyBoolean(),
                anyBoolean(),
                anyInt(),
                anyInt(),
                generate.capture(),
                segment.capture(),
                eq(false),
                anyList(),
                anyBoolean(),
                any(),
                eq(Collections.emptyList()));
        return new boolean[]{generate.getValue(), segment.getValue()};
    }

    /**
     * The TEI coordinates routed to the process layer for the given multipart values.
     */
    @SuppressWarnings("unchecked")
    private List<String> fulltextAssetCoordinatesFor(String handler, List<FormDataBodyPart> coordinates)
            throws Exception {
        Mockito.clearInvocations(restProcessFiles);
        fulltextAsset(handler, null, "0", "0", null, null, coordinates);

        ArgumentCaptor<List<String>> routed = ArgumentCaptor.forClass(List.class);
        verify(restProcessFiles).processStatelessFulltextAssetDocument(
                same(input),
                any(),
                anyInt(),
                anyInt(),
                anyInt(),
                anyBoolean(),
                anyBoolean(),
                anyBoolean(),
                anyInt(),
                anyInt(),
                anyBoolean(),
                anyBoolean(),
                eq(false),
                routed.capture(),
                anyBoolean(),
                any(),
                eq(Collections.emptyList()));
        return routed.getValue();
    }
}
