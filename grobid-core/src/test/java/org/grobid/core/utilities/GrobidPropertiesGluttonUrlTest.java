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
package org.grobid.core.utilities;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * The biblio-glutton base URL is returned without trailing slash, the paths of the service
 * being appended to it.
 */
public class GrobidPropertiesGluttonUrlTest {

    private String configuredUrl;

    @Before
    public void setUp() {
        GrobidProperties.getInstance();
        configuredUrl = GrobidProperties.getGluttonUrl();
    }

    @After
    public void tearDown() {
        GrobidProperties.setGluttonUrl(configuredUrl);
    }

    @Test
    public void testGetGluttonUrl_withoutTrailingSlash_shouldBeUnchanged() {
        GrobidProperties.setGluttonUrl("http://localhost:8080");
        assertThat(GrobidProperties.getGluttonUrl(), is("http://localhost:8080"));
    }

    @Test
    public void testGetGluttonUrl_trailingSlash_shouldBeRemoved() {
        GrobidProperties.setGluttonUrl("https://sciencialab-biblio-glutton.hf.space/");
        assertThat(GrobidProperties.getGluttonUrl(), is("https://sciencialab-biblio-glutton.hf.space"));
    }

    @Test
    public void testGetGluttonUrl_pathAndTrailingSlashes_shouldKeepThePath() {
        GrobidProperties.setGluttonUrl(" https://cloud.science-miner.com/glutton// ");
        assertThat(GrobidProperties.getGluttonUrl(), is("https://cloud.science-miner.com/glutton"));
    }

    @Test
    public void testGetGluttonUrl_notSet_shouldBeNull() {
        GrobidProperties.setGluttonUrl(null);
        assertThat(GrobidProperties.getGluttonUrl(), is(nullValue()));

        GrobidProperties.setGluttonUrl("/");
        assertThat(GrobidProperties.getGluttonUrl(), is(nullValue()));
    }
}
