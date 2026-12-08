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
package org.grobid.trainer.sax;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.SAXParserFactory;

import org.junit.Test;

/**
 * Runs the inputs of {@link TEIFulltextSaxParserTest} through the light parser: the two parsers are near-copies, so
 * the same documents go through both and the complete output of each is asserted. Compared to the full parser, the
 * figures and tables are mapped to {@code <paragraph>}, and an upper-case {@code <TEI>} root is not recognised.
 */
public class TEIFulltextArticleLightSaxParserTest {

    @Test
    public void getLabeledResult_paragraphWithMarkers_eachMarkerTypeHasItsLabel() throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.PARAGRAPH_WITH_MARKERS),
                is(
                        lines(
                                "We I-<paragraph>",
                                "use <paragraph>",
                                "CRF <paragraph>",
                                "[ I-<citation_marker>",
                                "1 <citation_marker>",
                                "] <citation_marker>",
                                "as I-<paragraph>",
                                "in <paragraph>",
                                "Fig I-<figure_marker>",
                                ". <figure_marker>",
                                "2 <figure_marker>",
                                ", I-<paragraph>",
                                "Table I-<table_marker>",
                                "1 <table_marker>",
                                "and I-<paragraph>",
                                "( I-<equation_marker>",
                                "3 <equation_marker>",
                                ") <equation_marker>",
                                "or I-<paragraph>",
                                "Eq I-<equation_marker>",
                                ". <equation_marker>",
                                "4 <equation_marker>",
                                ", I-<paragraph>",
                                "see <paragraph>",
                                "Section I-<section_marker>",
                                "2 <section_marker>",
                                ". I-<paragraph>")));
    }

    @Test
    public void getLabeledResult_sectionsAndParagraphs_eachStartsWithTheBeginPrefix() throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.SECTIONS_AND_PARAGRAPHS),
                is(
                        lines(
                                "1 I-<section>",
                                ". <section>",
                                "Introduction <section>",
                                "First I-<paragraph>",
                                "paragraph <paragraph>",
                                ". <paragraph>",
                                "Second I-<paragraph>",
                                "one <paragraph>",
                                ". <paragraph>",
                                "2 I-<section>",
                                "Method <section>",
                                "[ I-<citation_marker>",
                                "4 <citation_marker>",
                                "] <citation_marker>")));
    }

    @Test
    public void getLabeledResult_formulaWithLabel_equationAndEquationLabel() throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.FORMULA_WITH_LABEL),
                is(
                        lines(
                                "as I-<paragraph>",
                                "follows <paragraph>",
                                ": <paragraph>",
                                "E I-<equation>",
                                "= <equation>",
                                "mc <equation>",
                                "2 <equation>",
                                "( I-<equation_label>",
                                "1 <equation_label>",
                                ") <equation_label>",
                                "where I-<paragraph>",
                                "E <paragraph>",
                                "is <paragraph>",
                                "energy <paragraph>",
                                ". <paragraph>")));
    }

    @Test
    public void getLabeledResult_listItems_areParagraphs() throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.LIST_ITEMS),
                is(
                        lines(
                                "Two I-<paragraph>",
                                "cases <paragraph>",
                                ": <paragraph>",
                                "first I-<paragraph>",
                                "case <paragraph>",
                                "; <paragraph>",
                                "second I-<paragraph>",
                                "[ I-<citation_marker>",
                                "2 <citation_marker>",
                                "] <citation_marker>",
                                "case I-<paragraph>",
                                ". <paragraph>")));
    }

    @Test
    public void getLabeledResult_figuresAndTables_areParagraphs() throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.FIGURES_AND_TABLES),
                is(
                        lines(
                                "Before I-<paragraph>",
                                ". <paragraph>",
                                "Figure I-<paragraph>",
                                "1 <paragraph>",
                                ": <paragraph>",
                                "Overview <paragraph>",
                                "of <paragraph>",
                                "the <paragraph>",
                                "system <paragraph>",
                                ". <paragraph>",
                                "Table I-<paragraph>",
                                "1 <paragraph>",
                                ": <paragraph>",
                                "Results <paragraph>",
                                "CRF <paragraph>",
                                "87 <paragraph>",
                                ". <paragraph>",
                                "5 <paragraph>",
                                "Method I-<paragraph>",
                                "F1 <paragraph>",
                                "BiLSTM <paragraph>",
                                "90 <paragraph>",
                                "After I-<paragraph>",
                                ". <paragraph>")));
    }

    @Test
    public void getLabeledResult_figuresWithNestedElements_everythingIsParagraph() throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.FIGURES_WITH_NESTED_ELEMENTS),
                is(
                        lines(
                                "Figure I-<paragraph>",
                                "2 <paragraph>",
                                ". <paragraph>",
                                "Results I-<paragraph>",
                                "from <paragraph>",
                                "[ I-<paragraph>",
                                "3 <paragraph>",
                                "] <paragraph>",
                                "again I-<paragraph>",
                                "Table I-<paragraph>",
                                "2 <paragraph>",
                                "Scores I-<paragraph>",
                                "Table I-<paragraph>",
                                "1 <paragraph>",
                                "After I-<paragraph>",
                                ". <paragraph>")));
    }

    @Test
    public void getLabeledResult_otherAndTextOutsideElements_areOther() throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.OTHER_AND_TEXT_OUTSIDE_ELEMENTS),
                is(
                        lines(
                                "Stray I-<other>",
                                "text <other>",
                                "Running I-<other>",
                                "head <other>",
                                "12 <other>",
                                "A I-<paragraph>",
                                "paragraph <paragraph>",
                                ". <paragraph>",
                                "more I-<other>",
                                "stray <other>",
                                "Title I-<section>",
                                "Old I-<paragraph>",
                                "style <paragraph>",
                                "paragraph <paragraph>")));
    }

    @Test
    public void getLabeledResult_entitiesWhitespaceAndPunctuation_tokens() throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.ENTITIES_WHITESPACE_AND_PUNCTUATION),
                is(
                        lines(
                                "R&D I-<paragraph>",
                                "costs <paragraph>",
                                "< <paragraph>",
                                "5 <paragraph>",
                                "% <paragraph>",
                                "in <paragraph>",
                                "O <paragraph>",
                                "' <paragraph>",
                                "Neil <paragraph>",
                                "et <paragraph>",
                                "al <paragraph>",
                                ". <paragraph>",
                                "( <paragraph>",
                                "2010 <paragraph>",
                                ") <paragraph>",
                                "; <paragraph>",
                                "Ti <paragraph>",
                                "tle <paragraph>",
                                "e <paragraph>",
                                "- <paragraph>",
                                "mail <paragraph>")));
    }

    @Test
    public void getLabeledResult_contentInTeiHeader_isSkipped() throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.CONTENT_IN_TEI_HEADER),
                is(lines("Kept I-<paragraph>", ". <paragraph>")));
    }

    @Test
    public void getLabeledResult_upperCaseRoot_sameLabelsAsWithALowerCaseRoot() throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.UPPER_CASE_ROOT),
                is(
                        lines(
                                "Stray I-<other>",
                                "One I-<paragraph>",
                                ". <paragraph>",
                                "stray I-<other>",
                                "Figure I-<paragraph>",
                                "1 <paragraph>")));
    }

    @Test
    public void getLabeledResult_upperCaseRootWithoutTextElement_textBetweenParagraphsIsOther()
            throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.UPPER_CASE_ROOT_WITHOUT_TEXT_ELEMENT),
                is(
                        lines(
                                "One I-<paragraph>",
                                ". <paragraph>",
                                "stray I-<other>",
                                "Two I-<paragraph>",
                                ". <paragraph>")));
    }

    @Test
    public void getLabeledResult_lowerCaseRootWithoutTextElement_textBetweenParagraphsKeepsTheParagraphLabel()
            throws Exception {
        assertThat(
                parse(TEIFulltextSaxParserTest.LOWER_CASE_ROOT_WITHOUT_TEXT_ELEMENT),
                is(
                        lines(
                                "One I-<paragraph>",
                                ". <paragraph>",
                                "stray I-<paragraph>",
                                "Two I-<paragraph>",
                                ". <paragraph>")));
    }

    private static List<String> parse(String tei) throws Exception {
        TEIFulltextArticleLightSaxParser parser = new TEIFulltextArticleLightSaxParser();
        SAXParserFactory.newInstance()
                .newSAXParser()
                .parse(new ByteArrayInputStream(tei.getBytes(StandardCharsets.UTF_8)), parser);
        return parser.getLabeledResult();
    }

    /** The labelled lines as the parser produces them: one "token label" pair per line. */
    private static List<String> lines(String... tokenAndLabels) {
        List<String> result = new ArrayList<>();
        for (String tokenAndLabel : tokenAndLabels) {
            result.add(tokenAndLabel + "\n");
        }
        return result;
    }
}
