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

/**
 * The parser returns, for each funding or acknowledgment statement, the list of its tokens and the aligned list of
 * their labels (null for the whitespace tokens).
 */
public class TEIFundingAcknowledgementSaxParserTest {

    @BeforeClass
    public static void setUpClass() throws Exception {
        GrobidProperties.getInstance();
    }

    @Test
    public void getLabeledResult_fundingStatement_fundersAndGrantNumbers() throws Exception {
        // from the training corpus, all-fundings.tei.xml
        TEIFundingAcknowledgementSaxParser parser = parse(
                "<fundings>\n    <funding>This work was in part funded by the "
                        + "<funder>Novo Nordisk Foundation</funder> (<grantNumber>NNF14CC0001</grantNumber>) and the "
                        + "<funder>National Institutes of Health</funder> "
                        + "(<grantNumber>U54 CA189205-01</grantNumber>).</funding>\n</fundings>");

        assertThat(parser.getLabeledResult(), hasSize(1));
        assertThat(
                labelled(parser, 0),
                contains(
                        "This/I-<other>",
                        "work/<other>",
                        "was/<other>",
                        "in/<other>",
                        "part/<other>",
                        "funded/<other>",
                        "by/<other>",
                        "the/<other>",
                        "Novo/I-<funderName>",
                        "Nordisk/<funderName>",
                        "Foundation/<funderName>",
                        "(/I-<other>",
                        "NNF14CC0001/I-<grantNumber>",
                        ")/I-<other>",
                        "and/<other>",
                        "the/<other>",
                        "National/I-<funderName>",
                        "Institutes/<funderName>",
                        "of/<funderName>",
                        "Health/<funderName>",
                        "(/I-<other>",
                        "U54/I-<grantNumber>",
                        "CA189205/<grantNumber>",
                        "-/<grantNumber>",
                        "01/<grantNumber>",
                        ")/I-<other>",
                        "./<other>"));
    }

    @Test
    public void getLabeledResult_fieldElements_areMappedToTheirLabel() throws Exception {
        Map<String, String> labelByElement = new LinkedHashMap<>();
        labelByElement.put("funder", "<funderName>");
        labelByElement.put("grantNumber", "<grantNumber>");
        labelByElement.put("grantName", "<grantName>");
        labelByElement.put("programName", "<programName>");
        labelByElement.put("projectName", "<projectName>");
        labelByElement.put("individual", "<person>");
        labelByElement.put("institution", "<institution>");
        labelByElement.put("affiliation", "<affiliation>");

        for (Map.Entry<String, String> entry : labelByElement.entrySet()) {
            String element = entry.getKey();
            String label = entry.getValue();

            TEIFundingAcknowledgementSaxParser parser = parse(
                    "<fundings><funding><" + element + ">alpha beta</" + element + "></funding></fundings>");

            assertThat("element " + element, labelled(parser, 0), contains("alpha/I-" + label, "beta/" + label));
        }
    }

    @Test
    public void getLabeledResult_institutionOfTypeInfrastructure_isInfrastructure() throws Exception {
        TEIFundingAcknowledgementSaxParser parser = parse(
                "<fundings><acknowledgment>We used the "
                        + "<institution type=\"infrastructure\">HPC Centre</institution> of "
                        + "<institution type=\"university\">Some University</institution>"
                        + "</acknowledgment></fundings>");

        assertThat(
                labelled(parser, 0),
                contains(
                        "We/I-<other>",
                        "used/<other>",
                        "the/<other>",
                        "HPC/I-<infrastructure>",
                        "Centre/<infrastructure>",
                        "of/I-<other>",
                        "Some/I-<institution>",
                        "University/<institution>"));
    }

    @Test
    public void getLabeledResult_consecutiveFieldsOfTheSameType_eachStartWithTheBeginPrefix() throws Exception {
        TEIFundingAcknowledgementSaxParser parser = parse(
                "<fundings><funding><funder>NSF</funder> <funder>NIH</funder>"
                        + "<grantNumber>12</grantNumber><grantNumber>34</grantNumber></funding></fundings>");

        assertThat(
                labelled(parser, 0),
                contains("NSF/I-<funderName>", "NIH/I-<funderName>", "12/I-<grantNumber>", "34/I-<grantNumber>"));
    }

    @Test
    public void getLabeledResult_fundingAndAcknowledgmentStatements_oneSequenceEachInDocumentOrder()
            throws Exception {
        TEIFundingAcknowledgementSaxParser parser = parse(
                "<fundings>"
                        + "<funding>Funded by <funder>NSF</funder>.</funding>"
                        + "<acknowledgment>We thank <individual>A. Smith</individual></acknowledgment>"
                        + "<funding>No funding</funding>"
                        + "</fundings>");

        assertThat(parser.nbFundings, is(3));
        assertThat(parser.getLabeledResult(), hasSize(3));
        assertThat(parser.getTokensResult(), hasSize(3));
        assertThat(
                labelled(parser, 0),
                contains("Funded/I-<other>", "by/<other>", "NSF/I-<funderName>", "./I-<other>"));
        assertThat(
                labelled(parser, 1),
                contains("We/I-<other>", "thank/<other>", "A/I-<person>", "./<person>", "Smith/<person>"));
        assertThat(labelled(parser, 2), contains("No/I-<other>", "funding/<other>"));
    }

    @Test
    public void getLabeledResult_textOutsideTheStatements_isIgnored() throws Exception {
        TEIFundingAcknowledgementSaxParser parser = parse(
                "<fundings>stray text<funding>Funded by <funder>NSF</funder></funding> more stray text</fundings>");

        assertThat(parser.getLabeledResult(), hasSize(1));
        assertThat(labelled(parser, 0), contains("Funded/I-<other>", "by/<other>", "NSF/I-<funderName>"));
    }

    @Test
    public void getTokensResult_whitespaceInsideAField_isATokenWithoutLabel() throws Exception {
        TEIFundingAcknowledgementSaxParser parser = parse(
                "<fundings><funding>Funded by <funder>the NSF</funder></funding></fundings>");

        assertThat(texts(parser.getTokensResult().get(0)), contains("Funded", " ", "by", "the", " ", "NSF"));
        assertThat(
                parser.getLabeledResult().get(0),
                contains("I-<other>", null, "<other>", "I-<funderName>", null, "<funderName>"));
    }

    @Test
    public void getLabeledResult_punctuation_isSplitIntoSeparateTokens() throws Exception {
        TEIFundingAcknowledgementSaxParser parser = parse(
                "<fundings><funding>Grants: <grantNumber>AB-12/3</grantNumber>, "
                        + "<grantNumber>MC_UU_12013/9</grantNumber> [ERC]</funding></fundings>");

        assertThat(
                labelled(parser, 0),
                contains(
                        "Grants/I-<other>",
                        ":/<other>",
                        "AB/I-<grantNumber>",
                        "-/<grantNumber>",
                        "12/<grantNumber>",
                        "//<grantNumber>",
                        "3/<grantNumber>",
                        ",/I-<other>",
                        "MC_UU_12013/I-<grantNumber>",
                        "//<grantNumber>",
                        "9/<grantNumber>",
                        "[/I-<other>",
                        "ERC/<other>",
                        "]/<other>"));
    }

    @Test
    public void getLabeledResult_entities_areResolvedBeforeTokenisation() throws Exception {
        TEIFundingAcknowledgementSaxParser parser = parse(
                "<fundings><funding>R&amp;D grant of <funder>Smith &amp; Sons</funder></funding></fundings>");

        assertThat(
                labelled(parser, 0),
                contains(
                        "R&D/I-<other>",
                        "grant/<other>",
                        "of/<other>",
                        "Smith/I-<funderName>",
                        "&/<funderName>",
                        "Sons/<funderName>"));
    }

    @Test
    public void getLabeledResult_spacesTabsAndNewlines_haveNoLabel() throws Exception {
        TEIFundingAcknowledgementSaxParser parser = parse(
                "<fundings>\n\t<funding>\n\t\tFunded   by\n\t\t<funder> the\tNSF </funder>\n\t</funding>\n</fundings>");

        assertThat(
                labelled(parser, 0),
                contains("Funded/I-<other>", "by/<other>", "the/I-<funderName>", "NSF/<funderName>"));
        // the tabulation inside the funder name is a space token for the analyzer
        assertThat(texts(parser.getTokensResult().get(0)), contains("Funded", " ", " ", " ", "by", "the", " ", "NSF"));
    }

    @Test
    public void getLabeledResult_emptyStatement_emptySequence() throws Exception {
        TEIFundingAcknowledgementSaxParser parser = parse(
                "<fundings><funding></funding><funding> \n </funding></fundings>");

        assertThat(parser.nbFundings, is(2));
        assertThat(parser.getLabeledResult().get(0), is(empty()));
        assertThat(parser.getTokensResult().get(0), is(empty()));
        assertThat(parser.getLabeledResult().get(1), is(empty()));
        assertThat(parser.getTokensResult().get(1), is(empty()));
    }

    @Test
    public void getLabeledResult_noStatement_producesNothing() throws Exception {
        TEIFundingAcknowledgementSaxParser parser = parse("<fundings></fundings>");

        assertThat(parser.nbFundings, is(0));
        assertThat(parser.getLabeledResult(), is(empty()));
        assertThat(parser.getTokensResult(), is(empty()));
    }

    private static TEIFundingAcknowledgementSaxParser parse(String xml) throws Exception {
        TEIFundingAcknowledgementSaxParser parser = new TEIFundingAcknowledgementSaxParser();
        SAXParserFactory.newInstance()
                .newSAXParser()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), parser);
        return parser;
    }

    /** The "token/label" pairs of the tokens having a label, for the statement at the given index. */
    private static List<String> labelled(TEIFundingAcknowledgementSaxParser parser, int index) {
        List<LayoutToken> tokens = parser.getTokensResult().get(index);
        List<String> labels = parser.getLabeledResult().get(index);
        assertThat(labels, hasSize(tokens.size()));

        List<String> result = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            if (labels.get(i) != null) {
                result.add(tokens.get(i).getText() + "/" + labels.get(i));
            }
        }
        return result;
    }

    private static List<String> texts(List<LayoutToken> tokens) {
        List<String> result = new ArrayList<>();
        for (LayoutToken token : tokens) {
            result.add(token.getText());
        }
        return result;
    }
}
