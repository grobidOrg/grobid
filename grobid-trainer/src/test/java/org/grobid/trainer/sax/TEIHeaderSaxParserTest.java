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
import static org.hamcrest.CoreMatchers.nullValue;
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

public class TEIHeaderSaxParserTest {

    private static final String TEI_START = "<tei xml:space=\"preserve\">"
            + "<teiHeader><fileDesc xml:id=\"_sample.pdf\"/></teiHeader>"
            + "<text xml:lang=\"en\"><front>";
    private static final String TEI_END = "</front></text></tei>";

    @Test
    public void getLabeledResult_titlePart_firstTokenGetsTheBeginPrefix() throws Exception {
        List<String> labeled = parseFront("<docTitle><titlePart>Deep learning for parsing</titlePart></docTitle>");

        assertThat(labeled, is(lines("Deep I-<title>", "learning <title>", "for <title>", "parsing <title>")));
    }

    @Test
    public void getLabeledResult_fieldElements_areMappedToTheirLabel() throws Exception {
        Map<String, String> labelByElement = new LinkedHashMap<>();
        labelByElement.put("titlePart", "<title>");
        labelByElement.put("docAuthor", "<author>");
        labelByElement.put("affiliation", "<affiliation>");
        labelByElement.put("address", "<address>");
        labelByElement.put("email", "<email>");
        labelByElement.put("idno", "<pubnum>");
        labelByElement.put("date", "<date>");
        labelByElement.put("keyword", "<keyword>");
        labelByElement.put("keywords", "<keyword>");
        labelByElement.put("reference", "<reference>");
        labelByElement.put("editor", "<editor>");
        labelByElement.put("meeting", "<meeting>");

        for (Map.Entry<String, String> entry : labelByElement.entrySet()) {
            String element = entry.getKey();
            String label = entry.getValue();

            List<String> labeled = parseFront("<" + element + ">alpha beta</" + element + ">");

            assertThat("element " + element, labeled, is(lines("alpha I-" + label, "beta " + label)));
        }
    }

    @Test
    public void getLabeledResult_noteTypes_areMappedToTheirLabel() throws Exception {
        Map<String, String> labelByType = new LinkedHashMap<>();
        labelByType.put("submission", "<submission>");
        labelByType.put("reference", "<reference>");
        labelByType.put("copyright", "<copyright>");
        labelByType.put("funding", "<funding>");
        labelByType.put("conflict", "<conflict>");
        labelByType.put("conflicts", "<conflict>");
        labelByType.put("contribution", "<contribution>");
        labelByType.put("contributions", "<contribution>");
        labelByType.put("document_type", "<doctype>");
        labelByType.put("doctype", "<doctype>");
        labelByType.put("docType", "<doctype>");
        labelByType.put("documentType", "<doctype>");
        labelByType.put("articleType", "<doctype>");
        labelByType.put("group", "<group>");
        labelByType.put("availability", "<availability>");
        labelByType.put("data_availability", "<availability>");
        labelByType.put("data-availability", "<availability>");

        for (Map.Entry<String, String> entry : labelByType.entrySet()) {
            String type = entry.getKey();
            String label = entry.getValue();

            List<String> labeled = parseFront("<note type=\"" + type + "\">alpha beta</note>");

            assertThat("note type " + type, labeled, is(lines("alpha I-" + label, "beta " + label)));
        }
    }

    @Test
    public void getLabeledResult_noteWithUnknownType_isOther() throws Exception {
        List<String> labeled = parseFront("<note type=\"dedication\">alpha beta</note>");

        assertThat(labeled, is(lines("alpha I-<other>", "beta <other>")));
    }

    @Test
    public void getLabeledResult_noteWithoutType_isOther() throws Exception {
        List<String> labeled = parseFront("<note>alpha beta</note>");

        assertThat(labeled, is(lines("alpha I-<other>", "beta <other>")));
    }

    @Test
    public void getLabeledResult_divAbstract_isAbstract() throws Exception {
        List<String> labeled = parseFront("<div type=\"abstract\">We present GROBID</div>");

        assertThat(labeled, is(lines("We I-<abstract>", "present <abstract>", "GROBID <abstract>")));
    }

    @Test
    public void getLabeledResult_divWithAnotherType_isOther() throws Exception {
        List<String> labeled = parseFront("<div type=\"intro\">alpha beta</div>");

        assertThat(labeled, is(lines("alpha I-<other>", "beta <other>")));
    }

    @Test
    public void getLabeledResult_divWithoutType_isOther() throws Exception {
        List<String> labeled = parseFront("<div>alpha beta</div>");

        assertThat(labeled, is(lines("alpha I-<other>", "beta <other>")));
    }

    @Test
    public void getLabeledResult_ptrOfTypeWeb_isWeb() throws Exception {
        List<String> labeled = parseFront("<ptr type=\"web\">example.org</ptr>");

        assertThat(labeled, is(lines("example I-<web>", ". <web>", "org <web>")));
    }

    @Test
    public void getLabeledResult_lineBreak_separatesTokensAndIsNotOutput() throws Exception {
        List<String> labeled = parseFront("<titlePart>Deep learning<lb/>for parsing<lb/></titlePart>");

        assertThat(labeled, is(lines("Deep I-<title>", "learning <title>", "for <title>", "parsing <title>")));
    }

    @Test
    public void getLabeledResult_hyphenationAtLineBreak_keepsTheHyphenAsToken() throws Exception {
        List<String> labeled = parseFront("<div type=\"abstract\">individ-<lb/>ual wearers</div>");

        assertThat(
                labeled,
                is(lines("individ I-<abstract>", "- <abstract>", "ual <abstract>", "wearers <abstract>")));
    }

    @Test
    public void getLabeledResult_textOutsideElements_isOther() throws Exception {
        List<String> labeled = parseFront(
                "Abstract<lb/> <div type=\"abstract\">Some text</div> trailing words");

        assertThat(
                labeled,
                is(
                        lines(
                                "Abstract I-<other>",
                                "Some I-<abstract>",
                                "text <abstract>",
                                "trailing I-<other>",
                                "words <other>")));
    }

    @Test
    public void getLabeledResult_consecutiveFieldsOfTheSameType_eachStartWithTheBeginPrefix() throws Exception {
        List<String> labeled = parseFront("<docAuthor>John Smith</docAuthor><docAuthor>Jane Doe</docAuthor>");

        assertThat(labeled, is(lines("John I-<author>", "Smith <author>", "Jane I-<author>", "Doe <author>")));
    }

    @Test
    public void getLabeledResult_wrapperElements_areTransparent() throws Exception {
        List<String> labeled = parseFront(
                "<docTitle><titlePart>A title</titlePart></docTitle>"
                        + "<byline><docAuthor>John Smith</docAuthor></byline>"
                        + "<byline><affiliation>CNRS</affiliation></byline>");

        assertThat(
                labeled,
                is(
                        lines(
                                "A I-<title>",
                                "title <title>",
                                "John I-<author>",
                                "Smith <author>",
                                "CNRS I-<affiliation>")));
    }

    @Test
    public void getLabeledResult_ignoredElementsBetweenFields_areOther() throws Exception {
        String[] ignoredElements = {"location", "version", "web", "degree", "page", "title", "phone", "publisher"};

        for (String element : ignoredElements) {
            List<String> labeled = parseFront(
                    "<docAuthor>John Smith</docAuthor><" + element + ">alpha beta</" + element + ">");

            assertThat(
                    "element " + element,
                    labeled,
                    is(lines("John I-<author>", "Smith <author>", "alpha I-<other>", "beta <other>")));
        }
    }

    @Test
    public void getLabeledResult_unexpectedElementBetweenFields_isOther() throws Exception {
        List<String> labeled = parseFront("<docAuthor>John Smith</docAuthor><foo>alpha beta</foo>");

        assertThat(labeled, is(lines("John I-<author>", "Smith <author>", "alpha I-<other>", "beta <other>")));
    }

    @Test
    public void getLabeledResult_punctuation_isSplitIntoSeparateTokens() throws Exception {
        List<String> labeled = parseFront("<docAuthor>Kim, H.-S. (1)</docAuthor>");

        assertThat(
                labeled,
                is(
                        lines(
                                "Kim I-<author>",
                                ", <author>",
                                "H <author>",
                                ". <author>",
                                "- <author>",
                                "S <author>",
                                ". <author>",
                                "( <author>",
                                "1 <author>",
                                ") <author>")));
    }

    @Test
    public void getLabeledResult_entities_areResolvedBeforeTokenisation() throws Exception {
        List<String> labeled = parseFront("<titlePart>R&amp;D of O&apos;Neil &lt;draft&gt;</titlePart>");

        assertThat(
                labeled,
                is(
                        lines(
                                "R&D I-<title>",
                                "of <title>",
                                "O <title>",
                                "' <title>",
                                "Neil <title>",
                                "< <title>",
                                "draft <title>",
                                "> <title>")));
    }

    @Test
    public void getLabeledResult_spacesTabsAndNewlines_separateTokensAndAreDropped() throws Exception {
        List<String> labeled = parseFront("<titlePart>\n\tDeep   learning\r\nfor\tparsing \n</titlePart>");

        assertThat(labeled, is(lines("Deep I-<title>", "learning <title>", "for <title>", "parsing <title>")));
    }

    @Test
    public void getLabeledResult_emptyField_producesNothing() throws Exception {
        List<String> labeled = parseFront("<titlePart> \n </titlePart><docAuthor/>");

        assertThat(labeled, is(empty()));
    }

    @Test
    public void getLabeledResult_teiHeaderContent_isSkipped() throws Exception {
        TEIHeaderSaxParser parser = parse(
                "<tei xml:space=\"preserve\">"
                        + "<teiHeader><fileDesc xml:id=\"_sample.pdf\">"
                        + "<titleStmt><title>Title in the header</title></titleStmt>"
                        + "<sourceDesc><bibl><idno>10.1234/abc</idno></bibl></sourceDesc>"
                        + "</fileDesc></teiHeader>"
                        + "<text xml:lang=\"en\"><front><titlePart>Real title</titlePart></front></text></tei>");

        assertThat(parser.getLabeledResult(), is(lines("Real I-<title>", "title <title>")));
    }

    @Test
    public void getPDFName_fileDescIdWithLeadingUnderscore_underscoreIsRemoved() throws Exception {
        TEIHeaderSaxParser parser = parse(TEI_START + "<titlePart>A title</titlePart>" + TEI_END);

        assertThat(parser.getPDFName(), is("sample.pdf"));
    }

    @Test
    public void getPDFName_fileDescIdWithoutUnderscore_isReturnedAsIs() throws Exception {
        TEIHeaderSaxParser parser = parse(
                "<tei><teiHeader><fileDesc xml:id=\"sample.pdf\"/></teiHeader>"
                        + "<text><front><titlePart>A title</titlePart></front></text></tei>");

        assertThat(parser.getPDFName(), is("sample.pdf"));
    }

    @Test
    public void getPDFName_fileDescOutsideTeiHeader_isRead() throws Exception {
        TEIHeaderSaxParser parser = parse(
                "<tei><fileDesc xml:id=\"_sample.pdf\"/>"
                        + "<text><front><titlePart>A title</titlePart></front></text></tei>");

        assertThat(parser.getPDFName(), is("sample.pdf"));
        assertThat(parser.getLabeledResult(), is(lines("A I-<title>", "title <title>")));
    }

    @Test
    public void getPDFName_noFileDescId_isNull() throws Exception {
        TEIHeaderSaxParser parser = parse(
                "<tei><teiHeader><fileDesc/></teiHeader>"
                        + "<text><front><titlePart>A title</titlePart></front></text></tei>");

        assertThat(parser.getPDFName(), is(nullValue()));
    }

    @Test
    public void getLabeledResult_plosOneTrainingFile_startsWithDoctypeTitleAndAuthors() throws Exception {
        TEIHeaderSaxParser parser = parseResource("/10.1371_journal.pone.0210387.training.header.tei.xml");

        List<String> labeled = parser.getLabeledResult();
        assertThat(parser.getPDFName(), is("10.1371_journal.pone.0210387"));
        assertThat(labeled, hasSize(681));
        assertThat(
                labeled.subList(0, 17),
                is(
                        lines(
                                "RESEARCH I-<doctype>",
                                "ARTICLE <doctype>",
                                "Comparison I-<title>",
                                "of <title>",
                                "predicted <title>",
                                "and <title>",
                                "measured <title>",
                                "axial <title>",
                                "length <title>",
                                "for <title>",
                                "ophthalmic <title>",
                                "lens <title>",
                                "design <title>",
                                "Hyeong I-<author>",
                                "- <author>",
                                "Su <author>",
                                "Kim <author>")));
    }

    @Test
    public void getLabeledResult_cavitationTrainingFile_startsWithTitleAndAuthors() throws Exception {
        TEIHeaderSaxParser parser = parseResource("/EJM_CavitationModelsComparison.training.header.tei.xml");

        List<String> labeled = parser.getLabeledResult();
        assertThat(labeled, hasSize(197));
        assertThat(parser.getPDFName(), is("EJM_CavitationModelsComparison"));
        assertThat(labeled.get(0), is("A I-<title>\n"));
        assertThat(labeled.get(1), is("comparative <title>\n"));
        assertThat(labeled.get(9), is("flow <title>\n"));
        assertThat(labeled.get(10), is("Boris I-<author>\n"));
        assertThat(labeled.get(11), is("Charrière <author>\n"));
    }

    private static List<String> parseFront(String frontContent) throws Exception {
        return parse(TEI_START + frontContent + TEI_END).getLabeledResult();
    }

    private static TEIHeaderSaxParser parse(String tei) throws Exception {
        TEIHeaderSaxParser parser = new TEIHeaderSaxParser();
        SAXParserFactory.newInstance()
                .newSAXParser()
                .parse(new ByteArrayInputStream(tei.getBytes(StandardCharsets.UTF_8)), parser);
        return parser;
    }

    private TEIHeaderSaxParser parseResource(String resource) throws Exception {
        TEIHeaderSaxParser parser = new TEIHeaderSaxParser();
        try (InputStream is = this.getClass().getResourceAsStream(resource)) {
            SAXParserFactory.newInstance().newSAXParser().parse(is, parser);
        }
        return parser;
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
