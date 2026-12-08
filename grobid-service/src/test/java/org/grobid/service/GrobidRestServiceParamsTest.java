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

import static org.hamcrest.CoreMatchers.sameInstance;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.InputStream;

import jakarta.ws.rs.core.Response;
import org.junit.Before;
import org.junit.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import org.grobid.core.engines.Engine;
import org.grobid.core.engines.tagging.TaggerFactory;
import org.grobid.core.factory.AbstractEngineFactory;
import org.grobid.core.factory.GrobidPoolingFactory;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.service.process.GrobidRestProcessFiles;

/**
 * Parameter parsing and routing of the REST resource to the process layer, with the process
 * layer mocked: no engine, no model and no Dropwizard application are involved.
 */
public class GrobidRestServiceParamsTest {

    private GrobidRestProcessFiles restProcessFiles;
    private GrobidRestService target;
    private InputStream input;
    private Response processLayerResponse;

    @Before
    public void setUp() throws Exception {
        restProcessFiles = mock(GrobidRestProcessFiles.class);
        input = new ByteArrayInputStream(new byte[]{'%', 'P', 'D', 'F'});
        processLayerResponse = Response.ok().build();

        target = newServiceWithoutEngine();
        target.setRestProcessFiles(restProcessFiles);
    }

    /**
     * The constructor of the resource initialises grobid-home and borrows an engine from the pool
     * to preload the models: the static entry points are mocked for the time of the construction.
     */
    private static GrobidRestService newServiceWithoutEngine() {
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

            GrobidRestService service = new GrobidRestService(configuration);

            poolingFactory.verify(() -> GrobidPoolingFactory.returnEngine(engine));
            return service;
        }
    }

    @Test
    public void processFulltextAssetDocument_post_includeRawCitationsOnly_passesCitationsAndNotCopyrights()
            throws Exception {
        stubFulltextAsset();

        Response response = postFulltextAsset("0", "1");

        verifyFulltextAssetRawFlags(true, false);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextAssetDocument_post_includeRawCopyrightsOnly_passesCopyrightsAndNotCitations()
            throws Exception {
        stubFulltextAsset();

        Response response = postFulltextAsset("1", "0");

        verifyFulltextAssetRawFlags(false, true);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextAssetDocument_put_includeRawCitationsOnly_passesCitationsAndNotCopyrights()
            throws Exception {
        stubFulltextAsset();

        Response response = putFulltextAsset("0", "1");

        verifyFulltextAssetRawFlags(true, false);
        assertThat(response, sameInstance(processLayerResponse));
    }

    @Test
    public void processFulltextAssetDocument_put_includeRawCopyrightsOnly_passesCopyrightsAndNotCitations()
            throws Exception {
        stubFulltextAsset();

        Response response = putFulltextAsset("1", "0");

        verifyFulltextAssetRawFlags(false, true);
        assertThat(response, sameInstance(processLayerResponse));
    }

    private void stubFulltextAsset() throws Exception {
        when(
                restProcessFiles.processStatelessFulltextAssetDocument(
                        any(),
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
                        anyList(),
                        anyBoolean(),
                        any()))
                .thenReturn(processLayerResponse);
    }

    private Response postFulltextAsset(String includeRawCopyrights, String includeRawCitations) throws Exception {
        return target.processFulltextAssetDocument_post(
                input,
                null,
                "0",
                "0",
                "0",
                "0",
                includeRawCopyrights,
                includeRawCitations,
                -1,
                -1,
                null,
                null,
                null,
                "0",
                null);
    }

    private Response putFulltextAsset(String includeRawCopyrights, String includeRawCitations) throws Exception {
        return target.processStatelessFulltextAssetDocument(
                input,
                null,
                "0",
                "0",
                "0",
                "0",
                includeRawCopyrights,
                includeRawCitations,
                -1,
                -1,
                null,
                null,
                null,
                "0",
                null);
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
                anyList(),
                eq(false),
                isNull());
    }
}
