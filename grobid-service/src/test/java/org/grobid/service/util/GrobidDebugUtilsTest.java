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
package org.grobid.service.util;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.junit.Assert.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

import jakarta.ws.rs.core.Response;
import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.GrobidModels;
import org.grobid.core.engines.config.DebugLabelingCollector;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.service.exceptions.GrobidServiceException;

public class GrobidDebugUtilsTest {

    @BeforeClass
    public static void initGrobidHome() {
        // GrobidModels resolves the path of each model from the configuration when it is loaded
        GrobidProperties.getInstance();
    }

    @Test
    public void parseModelsFilter_null_returnsNull() {
        assertThat(GrobidDebugUtils.parseModelsFilter(null), is(nullValue()));
    }

    @Test
    public void parseModelsFilter_empty_returnsNull() {
        assertThat(GrobidDebugUtils.parseModelsFilter(""), is(nullValue()));
    }

    @Test
    public void parseModelsFilter_whitespaceOnly_returnsNull() {
        assertThat(GrobidDebugUtils.parseModelsFilter(" \t "), is(nullValue()));
    }

    @Test
    public void parseModelsFilter_singleKnownName_returnsIt() {
        assertThat(GrobidDebugUtils.parseModelsFilter("header"), contains("header"));
    }

    @Test
    public void parseModelsFilter_severalKnownNames_returnsThemInRequestOrder() {
        assertThat(
                GrobidDebugUtils.parseModelsFilter("segmentation,header,citation"),
                contains("segmentation", "header", "citation"));
    }

    @Test
    public void parseModelsFilter_mixedCaseAndSpaces_returnsNormalizedNames() {
        assertThat(
                GrobidDebugUtils.parseModelsFilter("  Header , CITATION,\tFullText "),
                contains("header", "citation", "fulltext"));
    }

    @Test
    public void parseModelsFilter_hyphenatedModelNames_areKnown() {
        assertThat(
                GrobidDebugUtils.parseModelsFilter("name-header,reference-segmenter,header-article-light"),
                contains("name-header", "reference-segmenter", "header-article-light"));
    }

    @Test
    public void parseModelsFilter_folderNameWithSlash_throwsBadRequest() {
        // the allowlist holds the model names ("name-header"), not the folder names ("name/header")
        GrobidServiceException thrown = assertThrows(
                GrobidServiceException.class,
                () -> GrobidDebugUtils.parseModelsFilter("name/header"));

        assertThat(thrown.getResponseCode(), is(Response.Status.BAD_REQUEST));
        assertThat(thrown.getMessage(), containsString("name/header"));
    }

    @Test
    public void parseModelsFilter_emptyTokensBetweenCommas_areSkipped() {
        assertThat(GrobidDebugUtils.parseModelsFilter(",header,, ,citation,"), contains("header", "citation"));
    }

    @Test
    public void parseModelsFilter_sameNameTwice_returnsItOnce() {
        assertThat(GrobidDebugUtils.parseModelsFilter("header,HEADER,citation"), contains("header", "citation"));
    }

    @Test
    public void parseModelsFilter_unknownName_throwsBadRequestNamingIt() {
        GrobidServiceException thrown = assertThrows(
                GrobidServiceException.class,
                () -> GrobidDebugUtils.parseModelsFilter("notamodel"));

        assertThat(thrown.getResponseCode(), is(Response.Status.BAD_REQUEST));
        assertThat(thrown.getMessage(), containsString("Unknown model name(s) in 'models' parameter: notamodel"));
    }

    @Test
    public void parseModelsFilter_severalUnknownNamesAmongKnown_throwsBadRequestNamingAllUnknownAsTyped() {
        GrobidServiceException thrown = assertThrows(
                GrobidServiceException.class,
                () -> GrobidDebugUtils.parseModelsFilter("header, Foo ,citation,BAR"));

        assertThat(thrown.getResponseCode(), is(Response.Status.BAD_REQUEST));
        assertThat(thrown.getMessage(), containsString("Unknown model name(s) in 'models' parameter: Foo, BAR"));
    }

    @Test
    public void formatResponseBody_emptyCollector_returnsEmptyString() {
        assertThat(GrobidDebugUtils.formatResponseBody(new DebugLabelingCollector(), null), is(""));
    }

    @Test
    public void formatResponseBody_singleOccurrence_usesPlainHeader() {
        DebugLabelingCollector collector = new DebugLabelingCollector();
        collector.record(GrobidModels.HEADER, "Title title I-<title>\n");

        String body = GrobidDebugUtils.formatResponseBody(collector, null);

        assertThat(body, is("=== model: header ===\nTitle title I-<title>\n"));
    }

    @Test
    public void formatResponseBody_outputWithoutTrailingNewline_getsOne() {
        DebugLabelingCollector collector = new DebugLabelingCollector();
        collector.record(GrobidModels.HEADER, "Title title I-<title>");

        String body = GrobidDebugUtils.formatResponseBody(collector, null);

        assertThat(body, is("=== model: header ===\nTitle title I-<title>\n"));
    }

    @Test
    public void formatResponseBody_severalOccurrences_numbersEachOne() {
        DebugLabelingCollector collector = new DebugLabelingCollector();
        collector.record(GrobidModels.CITATION, "first\n");
        collector.record(GrobidModels.CITATION, "second\n");
        collector.record(GrobidModels.CITATION, "third");

        String body = GrobidDebugUtils.formatResponseBody(collector, null);

        assertThat(
                body,
                is(
                        "=== model: citation (occurrence 1 of 3) ===\nfirst\n"
                                + "\n=== model: citation (occurrence 2 of 3) ===\nsecond\n"
                                + "\n=== model: citation (occurrence 3 of 3) ===\nthird\n"));
    }

    @Test
    public void formatResponseBody_severalModels_keepsRecordingOrderWithBlankLineBetweenSections() {
        DebugLabelingCollector collector = new DebugLabelingCollector();
        collector.record(GrobidModels.SEGMENTATION, "seg\n");
        collector.record(GrobidModels.HEADER, "head\n");
        collector.record(GrobidModels.NAMES_HEADER, "names\n");

        String body = GrobidDebugUtils.formatResponseBody(collector, null);

        assertThat(
                body,
                is(
                        "=== model: segmentation ===\nseg\n"
                                + "\n=== model: header ===\nhead\n"
                                + "\n=== model: name-header ===\nnames\n"));
    }

    @Test
    public void formatResponseBody_occurrencesOfAModelInterleavedWithAnother_areGroupedUnderTheFirstOne() {
        DebugLabelingCollector collector = new DebugLabelingCollector();
        collector.record(GrobidModels.CITATION, "citation 1\n");
        collector.record(GrobidModels.NAMES_CITATION, "names\n");
        collector.record(GrobidModels.CITATION, "citation 2\n");

        String body = GrobidDebugUtils.formatResponseBody(collector, null);

        assertThat(
                body,
                is(
                        "=== model: citation (occurrence 1 of 2) ===\ncitation 1\n"
                                + "\n=== model: citation (occurrence 2 of 2) ===\ncitation 2\n"
                                + "\n=== model: name-citation ===\nnames\n"));
    }

    @Test
    public void formatResponseBody_withFilter_keepsOnlyRequestedModels() {
        DebugLabelingCollector collector = new DebugLabelingCollector();
        collector.record(GrobidModels.SEGMENTATION, "seg\n");
        collector.record(GrobidModels.HEADER, "head\n");
        collector.record(GrobidModels.CITATION, "cit 1\n");
        collector.record(GrobidModels.CITATION, "cit 2\n");
        Set<String> filter = new LinkedHashSet<>(Arrays.asList("citation", "segmentation"));

        String body = GrobidDebugUtils.formatResponseBody(collector, filter);

        // the order is the recording order, not the order of the filter
        assertThat(
                body,
                is(
                        "=== model: segmentation ===\nseg\n"
                                + "\n=== model: citation (occurrence 1 of 2) ===\ncit 1\n"
                                + "\n=== model: citation (occurrence 2 of 2) ===\ncit 2\n"));
    }

    @Test
    public void formatResponseBody_filterMatchingNothingRecorded_returnsEmptyString() {
        DebugLabelingCollector collector = new DebugLabelingCollector();
        collector.record(GrobidModels.HEADER, "head\n");

        String body = GrobidDebugUtils.formatResponseBody(collector, Collections.singleton("citation"));

        assertThat(body, is(""));
    }

    @Test
    public void testFormatResponseBody_filterOnBaseName_shouldSelectFlavoredModel() {
        // A flavored run records under the hyphenated flavor name, e.g.
        // "segmentation-article-footnotes-refs"; asking for "segmentation" must still match.
        DebugLabelingCollector collector = new DebugLabelingCollector();
        collector.record(
                GrobidModels.modelFor("segmentation/article/footnotes-refs"),
                "the\tsegmentation\toutput");
        collector.record(
                GrobidModels.modelFor("reference-segmenter/article/footnotes-refs"),
                "the\treference\toutput");
        collector.record(GrobidModels.CITATION, "the\tcitation\toutput");

        String body = GrobidDebugUtils.formatResponseBody(
                collector,
                Set.of("segmentation", "reference-segmenter"));

        assertThat(body, containsString("=== model: segmentation-article-footnotes-refs ==="));
        assertThat(body, containsString("=== model: reference-segmenter-article-footnotes-refs ==="));
        assertThat(body, not(containsString("=== model: citation ===")));
    }

    @Test
    public void testFormatResponseBody_filterOnFlavoredName_shouldSelectOnlyThatFlavor() {
        DebugLabelingCollector collector = new DebugLabelingCollector();
        collector.record(GrobidModels.SEGMENTATION, "the\tbase\toutput");
        collector.record(
                GrobidModels.modelFor("segmentation/article/light"),
                "the\tflavored\toutput");

        String body = GrobidDebugUtils.formatResponseBody(collector, Set.of("segmentation-article-light"));

        assertThat(body, containsString("=== model: segmentation-article-light ==="));
        assertThat(body, not(containsString("=== model: segmentation ===")));
    }

    @Test
    public void formatResponseBody_filterBuiltByParseModelsFilter_matchesRecordedModelNames() {
        DebugLabelingCollector collector = new DebugLabelingCollector();
        collector.record(GrobidModels.NAMES_HEADER, "names\n");
        collector.record(GrobidModels.HEADER, "head\n");

        String body = GrobidDebugUtils
                .formatResponseBody(collector, GrobidDebugUtils.parseModelsFilter(" Name-Header "));

        assertThat(body, is("=== model: name-header ===\nnames\n"));
    }

    @Test
    public void isTruthy_one_returnsTrue() {
        assertThat(GrobidDebugUtils.isTruthy("1"), is(true));
    }

    @Test
    public void isTruthy_trueInAnyCase_returnsTrue() {
        assertThat(GrobidDebugUtils.isTruthy("true"), is(true));
        assertThat(GrobidDebugUtils.isTruthy("TRUE"), is(true));
        assertThat(GrobidDebugUtils.isTruthy("True"), is(true));
    }

    @Test
    public void isTruthy_null_returnsFalse() {
        assertThat(GrobidDebugUtils.isTruthy(null), is(false));
    }

    @Test
    public void isTruthy_otherValues_returnFalse() {
        assertThat(GrobidDebugUtils.isTruthy(""), is(false));
        assertThat(GrobidDebugUtils.isTruthy("0"), is(false));
        assertThat(GrobidDebugUtils.isTruthy("false"), is(false));
        assertThat(GrobidDebugUtils.isTruthy("2"), is(false));
        assertThat(GrobidDebugUtils.isTruthy("yes"), is(false));
        assertThat(GrobidDebugUtils.isTruthy(" 1"), is(false));
        assertThat(GrobidDebugUtils.isTruthy("true "), is(false));
    }
}
