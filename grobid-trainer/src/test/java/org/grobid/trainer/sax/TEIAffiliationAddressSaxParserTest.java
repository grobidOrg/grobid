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
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.xml.parsers.SAXParserFactory;

import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.layout.LayoutToken;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.core.utilities.OffsetPosition;

/**
 * The lines of this parser are "token label" pairs without a trailing line feed; the sequence of each author is
 * closed by {@link #END_OF_AUTHOR}.
 */
public class TEIAffiliationAddressSaxParserTest {

    private static final String TEI_START = "<tei xmlns=\"http://www.tei-c.org/ns/1.0\">"
            + "<teiHeader><fileDesc><sourceDesc><biblStruct><analytic>";
    private static final String TEI_END = "</analytic></biblStruct></sourceDesc></fileDesc></teiHeader></tei>";

    private static final String END_OF_AUTHOR = "\n \n";
    private static final String NEW_LINE = "@newline";

    @BeforeClass
    public static void setUpClass() throws Exception {
        // the parser looks up the place and country names in the Lexicon, which is loaded from grobid-home
        GrobidProperties.getInstance();
    }

    @Test
    public void getLabeledResult_indentedTrainingFile_institutionAndSettlement() throws Exception {
        // from the training corpus, 01198988.affiliation.tei.xml
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "\n\t\t\t\t\t\t<author>\n\n"
                        + "\t\t\t\t\t\t<affiliation>\n"
                        + "\t\t\t\t\t\t\t<orgName type=\"institution\">University of Tarbiat-Modem</orgName>,\n"
                        + "\t\t\t\t\t\t\t<address>\n"
                        + "\t\t\t\t\t\t\t\t<settlement>Tehran</settlement>\n"
                        + "\t\t\t\t\t\t\t\t<lb/>\n"
                        + "\t\t\t\t\t\t\t</address>\n"
                        + "\t\t\t\t\t\t</affiliation>\n\n"
                        + "\t\t\t\t\t\t</author>\n\t\t\t\t\t");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "University I-<institution>",
                        "of <institution>",
                        "Tarbiat <institution>",
                        "- <institution>",
                        "Modem <institution>",
                        ", I-<other>",
                        "Tehran I-<settlement>",
                        END_OF_AUTHOR));
        assertThat(parser.n, is(1));
    }

    @Test
    public void getLabeledResult_fullAffiliation_everyFieldHasItsLabel() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "<author><affiliation>"
                        + "<marker>1</marker> "
                        + "<orgName type=\"department\">Dept. of Physics</orgName>, "
                        + "<orgName type=\"laboratory\">LPNHE</orgName>, "
                        + "<orgName type=\"institution\">Sorbonne Université</orgName>, "
                        + "<address><addrLine>4 place Jussieu</addrLine>, "
                        + "<postBox>BP 12</postBox>, "
                        + "<postCode>75005</postCode> <settlement>Paris</settlement>, "
                        + "<region>Île-de-France</region>, "
                        + "<country>France</country></address>"
                        + "</affiliation></author>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "1 I-<marker>",
                        "Dept I-<department>",
                        ". <department>",
                        "of <department>",
                        "Physics <department>",
                        ", I-<other>",
                        "LPNHE I-<laboratory>",
                        ", I-<other>",
                        "Sorbonne I-<institution>",
                        "Université <institution>",
                        ", I-<other>",
                        "4 I-<addrLine>",
                        "place <addrLine>",
                        "Jussieu <addrLine>",
                        ", I-<other>",
                        "BP I-<postBox>",
                        "12 <postBox>",
                        ", I-<other>",
                        "75005 I-<postCode>",
                        "Paris I-<settlement>",
                        ", I-<other>",
                        "Île I-<region>",
                        "- <region>",
                        "de <region>",
                        "- <region>",
                        "France <region>",
                        ", I-<other>",
                        "France I-<country>",
                        END_OF_AUTHOR));
    }

    @Test
    public void getLabeledResult_addressElements_areMappedToTheirLabel() throws Exception {
        Map<String, String> labelByElement = new LinkedHashMap<>();
        labelByElement.put("marker", "<marker>");
        labelByElement.put("addrLine", "<addrLine>");
        labelByElement.put("settlement", "<settlement>");
        labelByElement.put("region", "<region>");
        labelByElement.put("postCode", "<postCode>");
        labelByElement.put("postBox", "<postBox>");
        labelByElement.put("country", "<country>");

        for (Map.Entry<String, String> entry : labelByElement.entrySet()) {
            String element = entry.getKey();
            String label = entry.getValue();

            TEIAffiliationAddressSaxParser parser = parseAnalytic(
                    "<author><affiliation><" + element + ">alpha beta</" + element + "></affiliation></author>");

            assertThat(
                    "element " + element,
                    parser.getLabeledResult(),
                    contains("alpha I-" + label, "beta " + label, END_OF_AUTHOR));
        }
    }

    @Test
    public void getLabeledResult_orgNameTypes_areMappedToTheirLabel() throws Exception {
        Map<String, String> labelByType = new LinkedHashMap<>();
        labelByType.put("department", "<department>");
        labelByType.put("departement", "<department>");
        labelByType.put("DEPARTMENT", "<department>");
        labelByType.put("institution", "<institution>");
        labelByType.put("institute", "<institution>");
        labelByType.put("Institution", "<institution>");
        labelByType.put("consortium", "<institution>");
        labelByType.put("laboratory", "<laboratory>");

        for (Map.Entry<String, String> entry : labelByType.entrySet()) {
            String type = entry.getKey();
            String label = entry.getValue();

            TEIAffiliationAddressSaxParser parser = parseAnalytic(
                    "<author><affiliation><orgName type=\"" + type + "\">alpha beta</orgName></affiliation></author>");

            assertThat(
                    "orgName type " + type,
                    parser.getLabeledResult(),
                    contains("alpha I-" + label, "beta " + label, END_OF_AUTHOR));
        }
    }

    @Test
    public void getLabeledResult_textOutsideTheFields_isOther() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "<author><affiliation>From the <orgName type=\"institution\">MIT</orgName>; and the "
                        + "<orgName type=\"institution\">CERN</orgName> (visiting)</affiliation> and others</author>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "From I-<other>",
                        "the <other>",
                        "MIT I-<institution>",
                        "; I-<other>",
                        "and <other>",
                        "the <other>",
                        "CERN I-<institution>",
                        "( I-<other>",
                        "visiting <other>",
                        ") <other>",
                        "and I-<other>",
                        "others <other>",
                        END_OF_AUTHOR));
    }

    @Test
    public void getLabeledResult_severalAffiliationsAndAuthors_oneSequencePerAuthor() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "<author>"
                        + "<affiliation><orgName type=\"institution\">MIT</orgName></affiliation>"
                        + "<affiliation><orgName type=\"institution\">ETH</orgName>, "
                        + "<address><settlement>Zurich</settlement></address></affiliation>"
                        + "</author>\n"
                        + "<author><affiliation><orgName type=\"laboratory\">LORIA</orgName></affiliation></author>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "MIT I-<institution>",
                        "ETH I-<institution>",
                        ", I-<other>",
                        "Zurich I-<settlement>",
                        END_OF_AUTHOR,
                        "LORIA I-<laboratory>",
                        END_OF_AUTHOR));
        assertThat(parser.n, is(3));
        assertThat(parser.getAllTokens(), hasSize(2));
        assertThat(parser.getPlacesPositions(), hasSize(2));
        assertThat(parser.getCountriesPositions(), hasSize(2));
    }

    @Test
    public void getLabeledResult_lineBreakInsideAField_isNewLine() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "<author><affiliation><orgName type=\"institution\">University of<lb/>Somewhere</orgName>"
                        + "</affiliation></author>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "University I-<institution>",
                        "of <institution>",
                        NEW_LINE,
                        "Somewhere <institution>",
                        END_OF_AUTHOR));
    }

    @Test
    public void getLabeledResult_lineBreakBetweenFields_isNotOutput() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "<author><affiliation><orgName type=\"institution\">MIT</orgName>,<lb/> "
                        + "<address><settlement>Cambridge</settlement><lb/></address></affiliation></author>");

        assertThat(
                parser.getLabeledResult(),
                contains("MIT I-<institution>", ", I-<other>", "Cambridge I-<settlement>", END_OF_AUTHOR));
    }

    @Test
    public void getLabeledResult_punctuation_isSplitIntoSeparateTokens() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "<author><affiliation><orgName type=\"institution\">St. John's College (Oxford)</orgName>"
                        + "</affiliation></author>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "St I-<institution>",
                        ". <institution>",
                        "John <institution>",
                        "' <institution>",
                        "s <institution>",
                        "College <institution>",
                        "( <institution>",
                        "Oxford <institution>",
                        ") <institution>",
                        END_OF_AUTHOR));
    }

    @Test
    public void getLabeledResult_entities_areResolvedBeforeTokenisation() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "<author><affiliation><orgName type=\"institution\">R&amp;D Lab of Smith &amp; Sons</orgName>"
                        + "</affiliation></author>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "R&D I-<institution>",
                        "Lab <institution>",
                        "of <institution>",
                        "Smith <institution>",
                        "& <institution>",
                        "Sons <institution>",
                        END_OF_AUTHOR));
    }

    @Test
    public void getLabeledResult_spacesAndIndentation_separateTokensAndAreDropped() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "<author><affiliation><orgName type=\"institution\">  University   of\n\tSomewhere </orgName>"
                        + "</affiliation></author>");

        assertThat(
                parser.getLabeledResult(),
                contains("University I-<institution>", "of <institution>", "Somewhere <institution>", END_OF_AUTHOR));
    }

    @Test
    public void getLabeledResult_authorWithoutAffiliation_onlyTheEndOfTheSequence() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic("<author></author>");

        assertThat(parser.getLabeledResult(), contains(END_OF_AUTHOR));
        assertThat(parser.n, is(0));
    }

    @Test
    public void getLabeledResult_noAuthor_producesNothing() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic("");

        assertThat(parser.getLabeledResult(), is(empty()));
        assertThat(parser.getAllTokens(), is(empty()));
    }

    @Test
    public void getAllTokens_affiliation_tokensOfTheFieldsSeparatedBySpaces() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "<author><affiliation><orgName type=\"institution\">CNRS</orgName>, "
                        + "<address><settlement>Paris</settlement>, <country>France</country></address>"
                        + "</affiliation></author>");

        assertThat(parser.getAllTokens(), hasSize(1));
        assertThat(
                texts(parser.getAllTokens().get(0)),
                contains("CNRS", " ", ",", " ", "Paris", " ", ",", " ", "France"));
    }

    @Test
    public void getCountriesPositions_affiliationWithCountry_positionOfTheCountryToken() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "<author><affiliation><orgName type=\"institution\">CNRS</orgName>, "
                        + "<address><settlement>Paris</settlement>, <country>France</country></address>"
                        + "</affiliation></author>");

        assertThat(parser.getCountriesPositions(), hasSize(1));
        assertThat(positions(parser.getCountriesPositions().get(0)), contains("8-8"));
    }

    @Test
    public void getPlacesPositions_affiliationWithCity_includesThePositionOfTheCityToken() throws Exception {
        TEIAffiliationAddressSaxParser parser = parseAnalytic(
                "<author><affiliation><orgName type=\"institution\">CNRS</orgName>, "
                        + "<address><settlement>Paris</settlement>, <country>France</country></address>"
                        + "</affiliation></author>");

        assertThat(parser.getPlacesPositions(), hasSize(1));
        assertThat(positions(parser.getPlacesPositions().get(0)), hasItem("4-4"));
    }

    private static TEIAffiliationAddressSaxParser parseAnalytic(String analyticContent) throws Exception {
        TEIAffiliationAddressSaxParser parser = new TEIAffiliationAddressSaxParser();
        String tei = TEI_START + analyticContent + TEI_END;
        SAXParserFactory.newInstance()
                .newSAXParser()
                .parse(new ByteArrayInputStream(tei.getBytes(StandardCharsets.UTF_8)), parser);
        return parser;
    }

    private static List<String> texts(List<LayoutToken> tokens) {
        List<String> result = new ArrayList<>();
        for (LayoutToken token : tokens) {
            result.add(token.getText());
        }
        return result;
    }

    /** The token positions as "start-end" (both inclusive indexes in the list of tokens). */
    private static List<String> positions(List<OffsetPosition> offsetPositions) {
        List<String> result = new ArrayList<>();
        for (OffsetPosition position : offsetPositions) {
            result.add(position.start + "-" + position.end);
        }
        return result;
    }
}
