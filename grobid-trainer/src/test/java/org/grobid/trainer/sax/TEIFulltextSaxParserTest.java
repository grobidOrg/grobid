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
 * The inputs below are shared with {@link TEIFulltextArticleLightSaxParserTest}: the two parsers are near-copies, so
 * the same documents go through both and the complete output of each is asserted. The outputs only differ for the
 * figures and tables (mapped to {@code <paragraph>} by the light parser) and for an upper-case {@code <TEI>} root
 * (not recognised by the light parser).
 */
public class TEIFulltextSaxParserTest {

    static final String TEI_START = "<tei xml:space=\"preserve\">"
            + "<teiHeader><fileDesc xml:id=\"_0\"/></teiHeader>"
            + "<text xml:lang=\"en\">";
    static final String TEI_END = "</text></tei>";

    static final String PARAGRAPH_WITH_MARKERS = TEI_START
            + "<p>We use CRF <ref type=\"biblio\">[1]</ref> as in <ref type=\"figure\">Fig. 2</ref>,<lb/> "
            + "<ref type=\"table\">Table 1</ref> and <ref type=\"formula\">(3)</ref> or "
            + "<ref type=\"equation\">Eq. 4</ref>, see <ref type=\"section\">Section 2</ref>.</p>"
            + TEI_END;

    static final String SECTIONS_AND_PARAGRAPHS = TEI_START
            + "<head>1. Introduction</head>"
            + "<p>First paragraph.</p>"
            + "<p>Second<lb/> one.</p>"
            + "<head>2 Method <ref type=\"biblio\">[4]</ref></head>"
            + TEI_END;

    static final String FORMULA_WITH_LABEL = TEI_START
            + "<p>as follows:</p>"
            + "<formula>E = mc 2 <label>(1)</label></formula>"
            + "<p>where E is energy.</p>"
            + TEI_END;

    static final String LIST_ITEMS = TEI_START
            + "<p>Two cases:</p>"
            + "<list><item>first case;</item><item>second <ref type=\"biblio\">[2]</ref> case.</item></list>"
            + TEI_END;

    static final String FIGURES_AND_TABLES = TEI_START
            + "<p>Before.</p>"
            + "<figure>Figure 1: Overview<lb/> of the system.</figure>"
            + "<figure type=\"table\">Table 1: Results<lb/> CRF 87.5</figure>"
            + "<table>Method F1<lb/> BiLSTM 90</table>"
            + "<p>After.</p>"
            + TEI_END;

    static final String FIGURES_WITH_NESTED_ELEMENTS = TEI_START
            + "<figure><head>Figure 2.</head> Results from <ref type=\"biblio\">[3]</ref> again</figure>"
            + "<figure type=\"table\"><head>Table 2</head> Scores <ref type=\"table\">Table 1</ref></figure>"
            + "<p>After.</p>"
            + TEI_END;

    static final String OTHER_AND_TEXT_OUTSIDE_ELEMENTS = TEI_START
            + "Stray text <other>Running head 12</other>"
            + "<p>A paragraph.</p> more stray <head>Title</head>"
            + "<div type=\"paragraph\">Old style paragraph</div>"
            + TEI_END;

    static final String ENTITIES_WHITESPACE_AND_PUNCTUATION = TEI_START
            + "<p>R&amp;D costs &lt; 5 %\n\tin O&apos;Neil et al. (2010);   Ti<space/>tle e-<lb/>mail</p>"
            + TEI_END;

    static final String CONTENT_IN_TEI_HEADER = "<tei xml:space=\"preserve\">"
            + "<teiHeader><fileDesc xml:id=\"_0\">"
            + "<titleStmt><title>Title in the header</title></titleStmt>"
            + "<sourceDesc><bibl><ref type=\"biblio\">A reference in the header</ref></bibl></sourceDesc>"
            + "</fileDesc></teiHeader>"
            + "<text xml:lang=\"en\"><p>Kept.</p></text></tei>";

    static final String UPPER_CASE_ROOT = "<TEI xml:space=\"preserve\">"
            + "<teiHeader><fileDesc xml:id=\"_0\"/></teiHeader>"
            + "<text xml:lang=\"en\">Stray <p>One.</p> stray <figure>Figure 1</figure></text></TEI>";

    /**
     * Without a {@code <text>} element, the label of the text between the two paragraphs depends on whether the root
     * element has been recognised: this is where {@code equals("tei")} and {@code equalsIgnoreCase("tei")} show.
     */
    static final String UPPER_CASE_ROOT_WITHOUT_TEXT_ELEMENT = "<TEI><p>One.</p> stray <p>Two.</p></TEI>";

    static final String LOWER_CASE_ROOT_WITHOUT_TEXT_ELEMENT = "<tei><p>One.</p> stray <p>Two.</p></tei>";

    @Test
    public void getLabeledResult_paragraphWithMarkers_eachMarkerTypeHasItsLabel() throws Exception {
        assertThat(
                parse(PARAGRAPH_WITH_MARKERS),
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
                parse(SECTIONS_AND_PARAGRAPHS),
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
                parse(FORMULA_WITH_LABEL),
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
                parse(LIST_ITEMS),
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
    public void getLabeledResult_figuresAndTables_figureAndTableLabels() throws Exception {
        assertThat(
                parse(FIGURES_AND_TABLES),
                is(
                        lines(
                                "Before I-<paragraph>",
                                ". <paragraph>",
                                "Figure I-<figure>",
                                "1 <figure>",
                                ": <figure>",
                                "Overview <figure>",
                                "of <figure>",
                                "the <figure>",
                                "system <figure>",
                                ". <figure>",
                                "Table I-<table>",
                                "1 <table>",
                                ": <table>",
                                "Results <table>",
                                "CRF <table>",
                                "87 <table>",
                                ". <table>",
                                "5 <table>",
                                "Method I-<table>",
                                "F1 <table>",
                                "BiLSTM <table>",
                                "90 <table>",
                                "After I-<paragraph>",
                                ". <paragraph>")));
    }

    @Test
    public void getLabeledResult_figuresWithNestedElements_everythingIsFigureOrTable() throws Exception {
        assertThat(
                parse(FIGURES_WITH_NESTED_ELEMENTS),
                is(
                        lines(
                                "Figure I-<figure>",
                                "2 <figure>",
                                ". <figure>",
                                "Results I-<figure>",
                                "from <figure>",
                                "[ I-<figure>",
                                "3 <figure>",
                                "] <figure>",
                                "again I-<figure>",
                                "Table I-<table>",
                                "2 <table>",
                                "Scores I-<table>",
                                "Table I-<table>",
                                "1 <table>",
                                "After I-<paragraph>",
                                ". <paragraph>")));
    }

    @Test
    public void getLabeledResult_otherAndTextOutsideElements_areOther() throws Exception {
        assertThat(
                parse(OTHER_AND_TEXT_OUTSIDE_ELEMENTS),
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
                parse(ENTITIES_WHITESPACE_AND_PUNCTUATION),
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
        assertThat(parse(CONTENT_IN_TEI_HEADER), is(lines("Kept I-<paragraph>", ". <paragraph>")));
    }

    @Test
    public void getLabeledResult_upperCaseRoot_sameLabelsAsWithALowerCaseRoot() throws Exception {
        assertThat(
                parse(UPPER_CASE_ROOT),
                is(
                        lines(
                                "Stray I-<other>",
                                "One I-<paragraph>",
                                ". <paragraph>",
                                "stray I-<other>",
                                "Figure I-<figure>",
                                "1 <figure>")));
    }

    @Test
    public void getLabeledResult_upperCaseRootWithoutTextElement_textBetweenParagraphsKeepsTheParagraphLabel()
            throws Exception {
        assertThat(
                parse(UPPER_CASE_ROOT_WITHOUT_TEXT_ELEMENT),
                is(
                        lines(
                                "One I-<paragraph>",
                                ". <paragraph>",
                                "stray I-<paragraph>",
                                "Two I-<paragraph>",
                                ". <paragraph>")));
    }

    @Test
    public void getLabeledResult_lowerCaseRootWithoutTextElement_textBetweenParagraphsKeepsTheParagraphLabel()
            throws Exception {
        assertThat(
                parse(LOWER_CASE_ROOT_WITHOUT_TEXT_ELEMENT),
                is(
                        lines(
                                "One I-<paragraph>",
                                ". <paragraph>",
                                "stray I-<paragraph>",
                                "Two I-<paragraph>",
                                ". <paragraph>")));
    }

    private static List<String> parse(String tei) throws Exception {
        TEIFulltextSaxParser parser = new TEIFulltextSaxParser();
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
