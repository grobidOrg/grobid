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

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import javax.xml.parsers.SAXParserFactory;

import org.junit.Test;

/**
 * This parser is used for the training data of both the figure and the table models.
 */
public class TEIFigureSaxParserTest {

    private static final String TEI_START = "<tei><teiHeader><fileDesc xml:id=\"_0.pdf\"/></teiHeader>"
            + "<text xml:lang=\"en\">";
    private static final String TEI_END = "</text></tei>";

    /** The line closing the sequence of each figure or table. */
    private static final String END_OF_FIGURE = "";
    private static final String NEW_LINE = "@newline";
    private static final String NEW_PAGE = "@newpage";

    @Test
    public void getLabeledResult_figure_headLabelAndDescription() throws Exception {
        // from the training corpus, 0807.3577.training.figure.tei.xml
        List<String> labeled = parseText(
                "<figure>\n\n            <head>Figure <label>1</label>. </head>\n \n"
                        + "            <figDesc>The residual Hubble diagram for models 1\u20134. The black dashed line<lb/>"
                        + " presents Δm for the ΛCDM model.</figDesc>\n        </figure>");

        assertThat(
                labeled,
                is(
                        lines(
                                "Figure I-<figure_head>",
                                "1 I-<label>",
                                ". I-<figure_head>",
                                "The I-<figDesc>",
                                "residual <figDesc>",
                                "Hubble <figDesc>",
                                "diagram <figDesc>",
                                "for <figDesc>",
                                "models <figDesc>",
                                "1 <figDesc>",
                                "\u2013 <figDesc>",
                                "4 <figDesc>",
                                ". <figDesc>",
                                "The <figDesc>",
                                "black <figDesc>",
                                "dashed <figDesc>",
                                "line <figDesc>",
                                NEW_LINE,
                                "presents <figDesc>",
                                "Δm <figDesc>",
                                "for <figDesc>",
                                "the <figDesc>",
                                "ΛCDM <figDesc>",
                                "model <figDesc>",
                                ". <figDesc>",
                                END_OF_FIGURE)));
    }

    @Test
    public void getLabeledResult_table_headLabelDescriptionContentAndNote() throws Exception {
        // shortened from the training corpus, 0070234.training.table.tei.xml
        List<String> labeled = parseText(
                "<figure type=\"table\">\n"
                        + "            <head>Table <label>1</label><lb/></head>\n\n"
                        + "            <figDesc>Revenues and Expenditures<lb/> </figDesc>\n\n"
                        + "            <table>Revenue Source<lb/> %<lb/> Member subscriptions<lb/> 27.48<lb/> </table>\n\n"
                        + "            <note>*Include overhead charges.</note>\n"
                        + "        </figure>");

        assertThat(
                labeled,
                is(
                        lines(
                                "Table I-<figure_head>",
                                "1 I-<label>",
                                NEW_LINE,
                                "Revenues I-<figDesc>",
                                "and <figDesc>",
                                "Expenditures <figDesc>",
                                NEW_LINE,
                                "Revenue I-<content>",
                                "Source <content>",
                                NEW_LINE,
                                "% <content>",
                                NEW_LINE,
                                "Member <content>",
                                "subscriptions <content>",
                                NEW_LINE,
                                "27 <content>",
                                ". <content>",
                                "48 <content>",
                                NEW_LINE,
                                "* I-<note>",
                                "Include <note>",
                                "overhead <note>",
                                "charges <note>",
                                ". <note>",
                                END_OF_FIGURE)));
    }

    @Test
    public void getLabeledResult_trashAndContentElements_areContent() throws Exception {
        List<String> labeled = parseText(
                "<figure><trash>0 0.5 1.0</trash><content>x axis</content><figDesc>A plot.</figDesc></figure>");

        assertThat(
                labeled,
                is(
                        lines(
                                "0 I-<content>",
                                "0 <content>",
                                ". <content>",
                                "5 <content>",
                                "1 <content>",
                                ". <content>",
                                "0 <content>",
                                "x I-<content>",
                                "axis <content>",
                                "A I-<figDesc>",
                                "plot <figDesc>",
                                ". <figDesc>",
                                END_OF_FIGURE)));
    }

    @Test
    public void getLabeledResult_textDirectlyUnderFigure_isOther() throws Exception {
        List<String> labeled = parseText(
                "<figure>leading text <figDesc>A plot.</figDesc><trash>0 1</trash> trailing text</figure>");

        assertThat(
                labeled,
                is(
                        lines(
                                "leading I-<other>",
                                "text <other>",
                                "A I-<figDesc>",
                                "plot <figDesc>",
                                ". <figDesc>",
                                "0 I-<content>",
                                "1 <content>",
                                "trailing I-<other>",
                                "text <other>",
                                END_OF_FIGURE)));
    }

    @Test
    public void getLabeledResult_labelInsideHead_headResumesWithTheBeginPrefix() throws Exception {
        List<String> labeled = parseText("<figure><head>Fig. <label>2</label>: Results</head></figure>");

        assertThat(
                labeled,
                is(
                        lines(
                                "Fig I-<figure_head>",
                                ". <figure_head>",
                                "2 I-<label>",
                                ": I-<figure_head>",
                                "Results <figure_head>",
                                END_OF_FIGURE)));
    }

    @Test
    public void getLabeledResult_severalFigures_eachSequenceIsClosed() throws Exception {
        List<String> labeled = parseText(
                "<figure><figDesc>First</figDesc></figure>\n\n"
                        + "<figure type=\"table\"><figDesc>Second</figDesc></figure>"
                        + "<figure><head>Third</head></figure>");

        assertThat(
                labeled,
                is(
                        lines(
                                "First I-<figDesc>",
                                END_OF_FIGURE,
                                "Second I-<figDesc>",
                                END_OF_FIGURE,
                                "Third I-<figure_head>",
                                END_OF_FIGURE)));
    }

    @Test
    public void getLabeledResult_emptyFigure_onlyTheEndOfTheSequence() throws Exception {
        List<String> labeled = parseText("<figure></figure>");

        assertThat(labeled, is(lines(END_OF_FIGURE)));
    }

    @Test
    public void getLabeledResult_noFigure_producesNothing() throws Exception {
        List<String> labeled = parseText("");

        assertThat(labeled, is(empty()));
    }

    @Test
    public void getLabeledResult_pageBreak_isNewPage() throws Exception {
        List<String> labeled = parseText("<figure><table>Source A<pb/> Source B<lb/></table></figure>");

        assertThat(
                labeled,
                is(
                        lines(
                                "Source I-<content>",
                                "A <content>",
                                NEW_PAGE,
                                "Source <content>",
                                "B <content>",
                                NEW_LINE,
                                END_OF_FIGURE)));
    }

    @Test
    public void getLabeledResult_punctuation_isSplitIntoSeparateTokens() throws Exception {
        List<String> labeled = parseText("<figure><figDesc>(a) Left; (b) right, i.e. p/q [1].</figDesc></figure>");

        assertThat(
                labeled,
                is(
                        lines(
                                "( I-<figDesc>",
                                "a <figDesc>",
                                ") <figDesc>",
                                "Left <figDesc>",
                                "; <figDesc>",
                                "( <figDesc>",
                                "b <figDesc>",
                                ") <figDesc>",
                                "right <figDesc>",
                                ", <figDesc>",
                                "i <figDesc>",
                                ". <figDesc>",
                                "e <figDesc>",
                                ". <figDesc>",
                                "p <figDesc>",
                                "/ <figDesc>",
                                "q <figDesc>",
                                "[ <figDesc>",
                                "1 <figDesc>",
                                "] <figDesc>",
                                ". <figDesc>",
                                END_OF_FIGURE)));
    }

    @Test
    public void getLabeledResult_entities_areResolvedBeforeTokenisation() throws Exception {
        List<String> labeled = parseText("<figure><figDesc>R&amp;D for p &lt;5% and O&apos;Neil</figDesc></figure>");

        assertThat(
                labeled,
                is(
                        lines(
                                "R&D I-<figDesc>",
                                "for <figDesc>",
                                "p <figDesc>",
                                "< <figDesc>",
                                "5% <figDesc>",
                                "and <figDesc>",
                                "O <figDesc>",
                                "' <figDesc>",
                                "Neil <figDesc>",
                                END_OF_FIGURE)));
    }

    @Test
    public void getLabeledResult_spacesTabsAndNewlines_separateTokensAndAreDropped() throws Exception {
        List<String> labeled = parseText(
                "\n\t<figure>\n\t\t<figDesc>\n\t\t\tThe   residual\tdiagram \n\t\t</figDesc>\n\t</figure>\n");

        assertThat(
                labeled,
                is(lines("The I-<figDesc>", "residual <figDesc>", "diagram <figDesc>", END_OF_FIGURE)));
    }

    private static List<String> parseText(String textContent) throws Exception {
        TEIFigureSaxParser parser = new TEIFigureSaxParser();
        String tei = TEI_START + textContent + TEI_END;
        SAXParserFactory.newInstance()
                .newSAXParser()
                .parse(new ByteArrayInputStream(tei.getBytes(StandardCharsets.UTF_8)), parser);
        return parser.getLabeledResult();
    }

    /**
     * The labelled lines as the parser produces them: one "token label" pair, or one line/page break marker, per
     * line; the end of a figure is an empty string.
     */
    private static List<String> lines(String... tokenAndLabels) {
        List<String> result = new ArrayList<>();
        for (String tokenAndLabel : tokenAndLabels) {
            result.add(END_OF_FIGURE.equals(tokenAndLabel) ? tokenAndLabel : tokenAndLabel + "\n");
        }
        return result;
    }
}
