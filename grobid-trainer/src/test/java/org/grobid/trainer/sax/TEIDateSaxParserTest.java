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

public class TEIDateSaxParserTest {

    /** The line closing the sequence of each date. */
    private static final String END_OF_DATE = "\n \n";

    @Test
    public void getLabeledResult_dayMonthYear_eachFieldHasItsLabel() throws Exception {
        TEIDateSaxParser parser = parseDates("<date><day>18</day> <month>January</month> <year>2010</year></date>");

        assertThat(
                parser.getLabeledResult(),
                is(lines("18 I-<day>", "January I-<month>", "2010 I-<year>", END_OF_DATE)));
    }

    @Test
    public void getLabeledResult_fieldWithSeveralTokens_onlyTheFirstOneHasTheBeginPrefix() throws Exception {
        TEIDateSaxParser parser = parseDates("<date><month>Jan.</month> <year>2001</year></date>");

        assertThat(parser.getLabeledResult(), is(lines("Jan I-<month>", ". <month>", "2001 I-<year>", END_OF_DATE)));
    }

    @Test
    public void getLabeledResult_textOutsideTheFields_isOther() throws Exception {
        TEIDateSaxParser parser = parseDates(
                "<date>Received on <day>3</day> <month>July</month> <year>2018</year>.</date>");

        assertThat(
                parser.getLabeledResult(),
                is(
                        lines(
                                "Received I-<other>",
                                "on <other>",
                                "3 I-<day>",
                                "July I-<month>",
                                "2018 I-<year>",
                                ". I-<other>",
                                END_OF_DATE)));
    }

    @Test
    public void getLabeledResult_dayRange_punctuationBetweenFieldsIsOther() throws Exception {
        // from the training corpus, 04337856.date.xml
        TEIDateSaxParser parser = parseDates(
                "<date><month>June</month> <day>17</day>-<day>21</day>, <year>2007</year></date>");

        assertThat(
                parser.getLabeledResult(),
                is(
                        lines(
                                "June I-<month>",
                                "17 I-<day>",
                                "- I-<other>",
                                "21 I-<day>",
                                ", I-<other>",
                                "2007 I-<year>",
                                END_OF_DATE)));
    }

    @Test
    public void getLabeledResult_severalDates_eachSequenceIsClosed() throws Exception {
        TEIDateSaxParser parser = parseDates(
                "<date><year>1999</year></date>\n\t<date><month>May</month> <year>2001</year></date>");

        assertThat(
                parser.getLabeledResult(),
                is(lines("1999 I-<year>", END_OF_DATE, "May I-<month>", "2001 I-<year>", END_OF_DATE)));
        assertThat(parser.n, is(2));
    }

    @Test
    public void getLabeledResult_dateWithoutFields_isOther() throws Exception {
        TEIDateSaxParser parser = parseDates("<date>in press</date>");

        assertThat(parser.getLabeledResult(), is(lines("in I-<other>", "press <other>", END_OF_DATE)));
    }

    @Test
    public void getLabeledResult_emptyDate_onlyTheEndOfTheSequence() throws Exception {
        TEIDateSaxParser parser = parseDates("<date></date>");

        assertThat(parser.getLabeledResult(), is(lines(END_OF_DATE)));
        assertThat(parser.n, is(1));
    }

    @Test
    public void getLabeledResult_noDate_producesNothing() throws Exception {
        TEIDateSaxParser parser = parseDates("");

        assertThat(parser.getLabeledResult(), is(empty()));
        assertThat(parser.n, is(0));
    }

    @Test
    public void getLabeledResult_bracketsAndQuotesAroundTheFields_areOther() throws Exception {
        TEIDateSaxParser parser = parseDates(
                "<date>(<year>2001</year>) [<month>Jan.</month>] \"<day>5th</day>\"</date>");

        assertThat(
                parser.getLabeledResult(),
                is(
                        lines(
                                "( I-<other>",
                                "2001 I-<year>",
                                ") I-<other>",
                                "[ <other>",
                                "Jan I-<month>",
                                ". <month>",
                                "] I-<other>",
                                "\" <other>",
                                "5th I-<day>",
                                "\" I-<other>",
                                END_OF_DATE)));
    }

    @Test
    public void getLabeledResult_bracketsAndQuotesInsideTheFields_areSplitFromTheContent() throws Exception {
        TEIDateSaxParser parser = parseDates(
                "<date><year>(2001)</year> <month>[May]</month> <day>\"3\"</day> <year>2001;</year></date>");

        assertThat(
                parser.getLabeledResult(),
                is(
                        lines(
                                "( I-<year>",
                                "2001 <year>",
                                ") <year>",
                                "[ I-<month>",
                                "May <month>",
                                "] <month>",
                                "\" I-<day>",
                                "3 <day>",
                                "\" <day>",
                                "2001 I-<year>",
                                "; <year>",
                                END_OF_DATE)));
    }

    @Test
    public void getLabeledResult_lineBreakBetweenFields_isNotOutput() throws Exception {
        TEIDateSaxParser parser = parseDates(
                "<date>Published:<lb/> <month>March</month><lb/><year>2018</year><lb/></date>");

        assertThat(
                parser.getLabeledResult(),
                is(lines("Published I-<other>", ": <other>", "March I-<month>", "2018 I-<year>", END_OF_DATE)));
    }

    @Test
    public void getLabeledResult_entities_areResolvedBeforeTokenisation() throws Exception {
        TEIDateSaxParser parser = parseDates("<date>Date &amp; time &lt;<year>2001</year>&gt;</date>");

        assertThat(
                parser.getLabeledResult(),
                is(
                        lines(
                                "Date I-<other>",
                                "& <other>",
                                "time <other>",
                                "< <other>",
                                "2001 I-<year>",
                                "> I-<other>",
                                END_OF_DATE)));
    }

    @Test
    public void getLabeledResult_spacesTabsAndNewlines_separateTokensAndAreDropped() throws Exception {
        TEIDateSaxParser parser = parseDates(
                "\n\t<date>\n\t\tAvailable   online\t<day> 18 </day>\n<month>January</month></date>\n");

        assertThat(
                parser.getLabeledResult(),
                is(lines("Available I-<other>", "online <other>", "18 I-<day>", "January I-<month>", END_OF_DATE)));
    }

    private static TEIDateSaxParser parseDates(String datesContent) throws Exception {
        TEIDateSaxParser parser = new TEIDateSaxParser();
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><dates>" + datesContent + "</dates>";
        SAXParserFactory.newInstance()
                .newSAXParser()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), parser);
        return parser;
    }

    /** The labelled lines as the parser produces them: one "token label" pair per line. */
    private static List<String> lines(String... tokenAndLabels) {
        List<String> result = new ArrayList<>();
        for (String tokenAndLabel : tokenAndLabels) {
            result.add(END_OF_DATE.equals(tokenAndLabel) ? tokenAndLabel : tokenAndLabel + "\n");
        }
        return result;
    }
}
