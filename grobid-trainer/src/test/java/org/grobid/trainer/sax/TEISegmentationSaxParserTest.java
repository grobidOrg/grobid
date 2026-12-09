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
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.parsers.SAXParserFactory;

import org.junit.Test;

/**
 * The segmentation parser outputs one line per line of the document (as delimited by {@code <lb/>}):
 * the first token of the line and the label of the block the line belongs to.
 */
public class TEISegmentationSaxParserTest {

    private static final String TEI_START = "<tei xml:space=\"preserve\">"
            + "<teiHeader><fileDesc xml:id=\"_0\"/></teiHeader>"
            + "<text xml:lang=\"en\">";
    private static final String TEI_END = "</text></tei>";

    @Test
    public void getLabeledResult_front_firstTokenOfEachLineWithHeaderLabel() throws Exception {
        List<String> labeled = parseText(
                "<front>A title of paper<lb/>John Smith<lb/>University of Somewhere<lb/></front>");

        assertThat(labeled, is(lines("A I-<header>", "John <header>", "University <header>")));
    }

    @Test
    public void getLabeledResult_blockElements_areMappedToTheirLabel() throws Exception {
        Map<String, String> labelByElement = new LinkedHashMap<>();
        labelByElement.put("front", "<header>");
        labelByElement.put("body", "<body>");
        labelByElement.put("listBibl", "<references>");
        labelByElement.put("titlePage", "<cover>");
        labelByElement.put("toc", "<toc>");
        labelByElement.put("page", "<page>");
        labelByElement.put("pages", "<page>");

        for (Map.Entry<String, String> entry : labelByElement.entrySet()) {
            String element = entry.getKey();
            String label = entry.getValue();

            List<String> labeled = parseText("<" + element + ">alpha beta<lb/>gamma delta<lb/></" + element + ">");

            assertThat("element " + element, labeled, is(lines("alpha I-" + label, "gamma " + label)));
        }
    }

    @Test
    public void getLabeledResult_notePlaces_areMappedToTheirLabel() throws Exception {
        Map<String, String> labelByPlace = new LinkedHashMap<>();
        labelByPlace.put("footnote", "<footnote>");
        labelByPlace.put("foot", "<footnote>");
        labelByPlace.put("headnote", "<headnote>");
        labelByPlace.put("head", "<headnote>");
        labelByPlace.put("margin", "<marginnote>");

        for (Map.Entry<String, String> entry : labelByPlace.entrySet()) {
            String place = entry.getKey();
            String label = entry.getValue();

            List<String> labeled = parseText("<note place=\"" + place + "\">alpha beta<lb/>gamma delta<lb/></note>");

            assertThat("note place " + place, labeled, is(lines("alpha I-" + label, "gamma " + label)));
        }
    }

    @Test
    public void getLabeledResult_divTypes_areMappedToTheirLabel() throws Exception {
        Map<String, String> labelByType = new LinkedHashMap<>();
        labelByType.put("annex", "<annex>");
        labelByType.put("funding", "<funding>");
        labelByType.put("availability", "<availability>");
        labelByType.put("data_availability", "<availability>");
        labelByType.put("data-availability", "<availability>");
        labelByType.put("acknowledgement", "<acknowledgement>");
        labelByType.put("acknowledgements", "<acknowledgement>");
        labelByType.put("acknowledgment", "<acknowledgement>");
        labelByType.put("acknowledgments", "<acknowledgement>");
        labelByType.put("conflict", "<conflict>");
        labelByType.put("conflicts", "<conflict>");
        labelByType.put("contribution", "<contribution>");
        labelByType.put("contributions", "<contribution>");
        labelByType.put("toc", "<toc>");

        for (Map.Entry<String, String> entry : labelByType.entrySet()) {
            String type = entry.getKey();
            String label = entry.getValue();

            List<String> labeled = parseText("<div type=\"" + type + "\">alpha beta<lb/>gamma delta<lb/></div>");

            assertThat("div type " + type, labeled, is(lines("alpha I-" + label, "gamma " + label)));
        }
    }

    @Test
    public void getLabeledResult_otherElement_isOtherWithoutBeginPrefix() throws Exception {
        List<String> labeled = parseText("<other>alpha beta<lb/>gamma delta<lb/></other>");

        assertThat(labeled, is(lines("alpha <other>", "gamma <other>")));
    }

    @Test
    public void getLabeledResult_textOutsideAnyBlock_isOtherWithoutBeginPrefix() throws Exception {
        List<String> labeled = parseText(
                "stray one<lb/>stray two<lb/>"
                        + "<front>A title<lb/></front>"
                        + "stray three<lb/>"
                        + "<body>Some text<lb/></body>");

        assertThat(
                labeled,
                is(lines("stray <other>", "stray <other>", "A I-<header>", "stray <other>", "Some I-<body>")));
    }

    @Test
    public void getLabeledResult_divWithUnknownTypeBetweenBlocks_isOther() throws Exception {
        List<String> labeled = parseText(
                "<front>A title<lb/></front><div type=\"unknown\">alpha beta<lb/>gamma delta<lb/></div>");

        assertThat(labeled, is(lines("A I-<header>", "alpha <other>", "gamma <other>")));
    }

    @Test
    public void getLabeledResult_noteWithoutPlaceBetweenBlocks_isOther() throws Exception {
        List<String> labeled = parseText("<front>A title<lb/></front><note>alpha beta<lb/>gamma delta<lb/></note>");

        assertThat(labeled, is(lines("A I-<header>", "alpha <other>", "gamma <other>")));
    }

    @Test
    public void getLabeledResult_consecutiveBlocks_eachStartWithTheBeginPrefix() throws Exception {
        List<String> labeled = parseText(
                "<front>A title<lb/></front>"
                        + "<body>First line<lb/>Second line<lb/></body>"
                        + "<body>Third line<lb/></body>"
                        + "<listBibl>References<lb/>[1] Smith<lb/></listBibl>");

        assertThat(
                labeled,
                is(
                        lines(
                                "A I-<header>",
                                "First I-<body>",
                                "Second <body>",
                                "Third I-<body>",
                                "References I-<references>",
                                "[1] <references>")));
    }

    @Test
    public void getLabeledResult_noteInsideBody_bodyResumesWithTheBeginPrefix() throws Exception {
        List<String> labeled = parseText(
                "<body>First line<lb/>Second line<lb/>"
                        + "<note place=\"footnote\">1 A footnote<lb/>on two lines<lb/></note>"
                        + "Third line<lb/>"
                        + "<note place=\"headnote\">Running head<lb/></note>"
                        + "<page>12<lb/></page>"
                        + "Fourth line<lb/></body>");

        assertThat(
                labeled,
                is(
                        lines(
                                "First I-<body>",
                                "Second <body>",
                                "1 I-<footnote>",
                                "on <footnote>",
                                "Third I-<body>",
                                "Running I-<headnote>",
                                "12 I-<page>",
                                "Fourth I-<body>")));
    }

    @Test
    public void getLabeledResult_titlePageInsideFront_frontResumesAfterTheCover() throws Exception {
        List<String> labeled = parseText(
                "<front>Journal of Tests<lb/>"
                        + "<titlePage>My Thesis<lb/>by Me<lb/></titlePage>"
                        + "Abstract here<lb/></front>");

        assertThat(labeled, is(lines("Journal I-<header>", "My I-<cover>", "by <cover>", "Abstract I-<header>")));
    }

    @Test
    public void getLabeledResult_pageBreak_isRemovedFromTheLine() throws Exception {
        List<String> labeled = parseText(
                "<body>last line of the page<lb/><pb/>first line of the next page<lb/></body>");

        assertThat(labeled, is(lines("last I-<body>", "first <body>")));
    }

    @Test
    public void getLabeledResult_lineWithOnlyAPageBreak_isSkipped() throws Exception {
        List<String> labeled = parseText("<body>first line<lb/><pb/><lb/>second line<lb/></body>");

        assertThat(labeled, is(lines("first I-<body>", "second <body>")));
    }

    @Test
    public void getLabeledResult_emptyLines_areSkipped() throws Exception {
        List<String> labeled = parseText("<body><lb/>first line<lb/><lb/> <lb/>second line<lb/><lb/></body>");

        assertThat(labeled, is(lines("first I-<body>", "second <body>")));
    }

    @Test
    public void getLabeledResult_lastLineWithoutLineBreak_isOutput() throws Exception {
        List<String> labeled = parseText("<body>first line<lb/>second line</body>");

        assertThat(labeled, is(lines("first I-<body>", "second <body>")));
    }

    @Test
    public void getLabeledResult_spaceElement_separatesTokens() throws Exception {
        List<String> labeled = parseText("<front>Ti<space/>tle<lb/></front>");

        assertThat(labeled, is(lines("Ti I-<header>")));
    }

    @Test
    public void getLabeledResult_whitespaceOfAnyKind_delimitsTheFirstToken() throws Exception {
        List<String> labeled = parseText(
                "<body>one\ttwo<lb/>three\u00A0four<lb/>five\nsix<lb/>\n\t  seven eight<lb/></body>");

        assertThat(labeled, is(lines("one I-<body>", "three <body>", "five <body>", "seven <body>")));
    }

    @Test
    public void getLabeledResult_punctuation_staysAttachedToTheFirstToken() throws Exception {
        List<String> labeled = parseText("<body>(1) Introduction<lb/>Keywords: parsing<lb/>e.g., this<lb/></body>");

        assertThat(labeled, is(lines("(1) I-<body>", "Keywords: <body>", "e.g., <body>")));
    }

    @Test
    public void getLabeledResult_entities_areResolved() throws Exception {
        List<String> labeled = parseText("<body>R&amp;D costs<lb/>&lt;0.05 was significant<lb/></body>");

        assertThat(labeled, is(lines("R&D I-<body>", "<0.05 <body>")));
    }

    @Test
    public void getLabeledResult_emptyBlock_producesNothing() throws Exception {
        List<String> labeled = parseText("<front></front><body> \n </body>");

        assertThat(labeled, is(empty()));
    }

    @Test
    public void getLabeledResult_teiHeaderContent_isSkipped() throws Exception {
        List<String> labeled = parse(
                "<tei xml:space=\"preserve\">"
                        + "<teiHeader><fileDesc xml:id=\"_0\">"
                        + "<titleStmt><title>Title in the header</title></titleStmt>"
                        + "<sourceDesc><bibl><note place=\"footnote\">A note in the header</note></bibl></sourceDesc>"
                        + "</fileDesc></teiHeader>"
                        + "<text xml:lang=\"en\"><front>A title<lb/></front></text></tei>");

        assertThat(labeled, is(lines("A I-<header>")));
    }

    /** One document going through every element the parser knows, to fence in a refactoring. */
    @Test
    public void getLabeledResult_documentWithEveryKnownElement_fullOutput() throws Exception {
        List<String> labeled = parseText(
                "<titlePage>Cover page<lb/>of the thesis<lb/></titlePage>"
                        + "<front>A title<lb/>John Smith<lb/></front>"
                        + "<note place=\"headnote\">Journal of Tests<lb/></note>"
                        + "<page>1<lb/></page>"
                        + "<div type=\"toc\">Contents<lb/>1 Introduction 2<lb/></div>"
                        + "<toc>2 Method 3<lb/></toc>"
                        + "<body>1 Introduction<lb/>Some text<lb/>"
                        + "<note place=\"foot\">1 A footnote<lb/></note>"
                        + "<note place=\"margin\">arXiv:1234<lb/></note>"
                        + "<pb/>"
                        + "<note place=\"head\">Smith et al.<lb/></note>"
                        + "<pages>2<lb/></pages>"
                        + "more text<lb/></body>"
                        + "<div type=\"acknowledgement\">Acknowledgements<lb/>We thank<lb/></div>"
                        + "<div type=\"funding\">Funding<lb/>Funded by<lb/></div>"
                        + "<div type=\"availability\">Data availability<lb/>On request<lb/></div>"
                        + "<div type=\"conflict\">Competing interests<lb/>None<lb/></div>"
                        + "<div type=\"contribution\">Author contributions<lb/>JS wrote<lb/></div>"
                        + "<listBibl>References<lb/>[1] Smith<lb/>2010<lb/></listBibl>"
                        + "<other>Advertisement<lb/></other>"
                        + "<div type=\"annex\">Appendix A<lb/>Details<lb/></div>");

        assertThat(
                labeled,
                is(
                        lines(
                                "Cover I-<cover>",
                                "of <cover>",
                                "A I-<header>",
                                "John <header>",
                                "Journal I-<headnote>",
                                "1 I-<page>",
                                "Contents I-<toc>",
                                "1 <toc>",
                                "2 I-<toc>",
                                "1 I-<body>",
                                "Some <body>",
                                "1 I-<footnote>",
                                "arXiv:1234 I-<marginnote>",
                                "Smith I-<headnote>",
                                "2 I-<page>",
                                "more I-<body>",
                                "Acknowledgements I-<acknowledgement>",
                                "We <acknowledgement>",
                                "Funding I-<funding>",
                                "Funded <funding>",
                                "Data I-<availability>",
                                "On <availability>",
                                "Competing I-<conflict>",
                                "None <conflict>",
                                "Author I-<contribution>",
                                "JS <contribution>",
                                "References I-<references>",
                                "[1] <references>",
                                "2010 <references>",
                                "Advertisement <other>",
                                "Appendix I-<annex>",
                                "Details <annex>")));
    }

    @Test
    public void getLabeledResult_plosOneTrainingFile_firstTokenOfEachOfItsLines() throws Exception {
        TEISegmentationSaxParser parser = new TEISegmentationSaxParser();
        try (InputStream is = this.getClass()
                .getResourceAsStream("/10.1371_journal.pone.0210128.training.segmentation.tei.xml")) {
            SAXParserFactory.newInstance().newSAXParser().parse(is, parser);
        }

        List<String> labeled = parser.getLabeledResult();
        assertThat(labeled, hasSize(67));
        assertThat(
                labeled.subList(0, 5),
                is(lines("RESEARCH I-<header>", "PLOS <header>", "Thank <header>", "PLOS I-<body>", "tors, <body>")));
        assertThat(
                labeled.subList(62, 67),
                is(
                        lines(
                                "3. I-<references>",
                                "journal.pone.0121093 <references>",
                                "PLOS I-<headnote>",
                                "PLOS I-<footnote>",
                                "2 I-<page>")));
    }

    private static List<String> parseText(String textContent) throws Exception {
        return parse(TEI_START + textContent + TEI_END);
    }

    private static List<String> parse(String tei) throws Exception {
        TEISegmentationSaxParser parser = new TEISegmentationSaxParser();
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
