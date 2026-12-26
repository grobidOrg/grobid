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

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import javax.xml.parsers.SAXParserFactory;

import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.utilities.GrobidProperties;

/**
 * The lines of this parser are "token label" pairs without a trailing line feed.
 */
public class TEIReferenceSegmenterSaxParserTest {

    private static final String TEI_START = "<tei xml:space=\"preserve\">"
            + "<teiHeader><fileDesc xml:id=\"_0\"/></teiHeader>"
            + "<text xml:lang=\"en\"><listBibl>";
    private static final String TEI_END = "</listBibl></text></tei>";

    @BeforeClass
    public static void setUpClass() throws Exception {
        // the parser holds the Lexicon, which is loaded from grobid-home
        GrobidProperties.getInstance();
    }

    @Test
    public void getLabeledResult_bibl_isReferenceWithBeginPrefixOnTheFirstToken() throws Exception {
        TEIReferenceSegmenterSaxParser parser = parseListBibl("<bibl>Smith J. 2010. A title.</bibl>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "Smith I-<reference>",
                        "J <reference>",
                        ". <reference>",
                        "2010 <reference>",
                        ". <reference>",
                        "A <reference>",
                        "title <reference>",
                        ". <reference>"));
    }

    @Test
    public void getLabeledResult_labelInsideBibl_isLabelThenReference() throws Exception {
        TEIReferenceSegmenterSaxParser parser = parseListBibl("<bibl><label>[1]</label> Smith J. 2010.</bibl>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "[ I-<label>",
                        "1 <label>",
                        "] <label>",
                        "Smith I-<reference>",
                        "J <reference>",
                        ". <reference>",
                        "2010 <reference>",
                        ". <reference>"));
    }

    @Test
    public void getLabeledResult_biblWithOnlyALabel_isLabelOnly() throws Exception {
        TEIReferenceSegmenterSaxParser parser = parseListBibl("<bibl><label>1.</label></bibl>");

        assertThat(parser.getLabeledResult(), contains("1 I-<label>", ". <label>"));
    }

    @Test
    public void getLabeledResult_consecutiveBibl_eachStartsWithTheBeginPrefix() throws Exception {
        TEIReferenceSegmenterSaxParser parser = parseListBibl(
                "<bibl><label>1</label> Smith 2010</bibl> <bibl><label>2</label> Doe 2011</bibl><bibl>Roe 2012</bibl>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "1 I-<label>",
                        "Smith I-<reference>",
                        "2010 <reference>",
                        "2 I-<label>",
                        "Doe I-<reference>",
                        "2011 <reference>",
                        "Roe I-<reference>",
                        "2012 <reference>"));
    }

    @Test
    public void getLabeledResult_textOutsideBibl_isOther() throws Exception {
        TEIReferenceSegmenterSaxParser parser = parseListBibl(
                "References cited <bibl>Smith 2010</bibl> Further reading <bibl>Doe 2011</bibl>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "References I-<other>",
                        "cited <other>",
                        "Smith I-<reference>",
                        "2010 <reference>",
                        "Further I-<other>",
                        "reading <other>",
                        "Doe I-<reference>",
                        "2011 <reference>"));
    }

    @Test
    public void getLabeledResult_punctuation_isSplitIntoSeparateTokens() throws Exception {
        TEIReferenceSegmenterSaxParser parser = parseListBibl(
                "<bibl>Smith, J.-P. (2010) \"A title\", pp. 1-2; doi:10.1/x</bibl>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "Smith I-<reference>",
                        ", <reference>",
                        "J <reference>",
                        ". <reference>",
                        "- <reference>",
                        "P <reference>",
                        ". <reference>",
                        "( <reference>",
                        "2010 <reference>",
                        ") <reference>",
                        "\" <reference>",
                        "A <reference>",
                        "title <reference>",
                        "\" <reference>",
                        ", <reference>",
                        "pp <reference>",
                        ". <reference>",
                        "1 <reference>",
                        "- <reference>",
                        "2 <reference>",
                        "; <reference>",
                        "doi <reference>",
                        ": <reference>",
                        "10 <reference>",
                        ". <reference>",
                        "1 <reference>",
                        "/ <reference>",
                        "x <reference>"));
    }

    @Test
    public void getLabeledResult_entities_areResolvedBeforeTokenisation() throws Exception {
        TEIReferenceSegmenterSaxParser parser = parseListBibl("<bibl>Smith &amp; Doe, O&apos;Neil &lt;2010&gt;</bibl>");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "Smith I-<reference>",
                        "& <reference>",
                        "Doe <reference>",
                        ", <reference>",
                        "O <reference>",
                        "' <reference>",
                        "Neil <reference>",
                        "< <reference>",
                        "2010 <reference>",
                        "> <reference>"));
    }

    @Test
    public void getLabeledResult_spacesTabsAndNewlines_separateTokensAndAreDropped() throws Exception {
        TEIReferenceSegmenterSaxParser parser = parseListBibl(
                "\n\t<bibl>\n\t\tSmith   J.\n\t\t2010\t</bibl>\n\t<bibl> Doe 2011 </bibl>\n");

        assertThat(
                parser.getLabeledResult(),
                contains(
                        "Smith I-<reference>",
                        "J <reference>",
                        ". <reference>",
                        "2010 <reference>",
                        "Doe I-<reference>",
                        "2011 <reference>"));
    }

    @Test
    public void getLabeledResult_emptyBibl_producesNothing() throws Exception {
        TEIReferenceSegmenterSaxParser parser = parseListBibl("<bibl></bibl><bibl> \n </bibl>");

        assertThat(parser.getLabeledResult(), is(empty()));
        assertThat(parser.getTotalReferences(), is(2));
    }

    @Test
    public void getTotalReferences_threeBibl_three() throws Exception {
        TEIReferenceSegmenterSaxParser parser = parseListBibl(
                "<bibl>Smith 2010</bibl><bibl><label>2</label> Doe 2011</bibl><bibl>Roe 2012</bibl>");

        assertThat(parser.getTotalReferences(), is(3));
    }

    @Test
    public void getTotalReferences_noBibl_zero() throws Exception {
        TEIReferenceSegmenterSaxParser parser = parseListBibl("");

        assertThat(parser.getTotalReferences(), is(0));
        assertThat(parser.getLabeledResult(), is(empty()));
    }

    private static TEIReferenceSegmenterSaxParser parseListBibl(String listBiblContent) throws Exception {
        TEIReferenceSegmenterSaxParser parser = new TEIReferenceSegmenterSaxParser();
        String tei = TEI_START + listBiblContent + TEI_END;
        SAXParserFactory.newInstance()
                .newSAXParser()
                .parse(new ByteArrayInputStream(tei.getBytes(StandardCharsets.UTF_8)), parser);
        return parser;
    }
}
