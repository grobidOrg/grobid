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

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

import org.junit.Before;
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
                        "<2010> <reference>"));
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

    private TEIReferenceSegmenterSaxParser target;
    private SAXParserFactory spf;

    @Before
    public void setUp() {
        spf = SAXParserFactory.newInstance();
        target = new TEIReferenceSegmenterSaxParser();
    }

    private List<String> parse(String tei) throws Exception {
        SAXParser p = spf.newSAXParser();
        p.parse(new ByteArrayInputStream(tei.getBytes(StandardCharsets.UTF_8)), target);
        return target.getLabeledResult();
    }

    /**
     * Regression: '@' is in TextUtilities.fullPunctuations, so the punctuation
     * tokenizer used to shred the "@newline" sentinel into "@" and "newline",
     * each then mislabeled with the current tag. After the fix, the marker is
     * stripped entirely (the reference-segmenter trainer does not consume
     * @newline rows, and emitting them stole slots from its matching window).
     * No labeled row should start with "@ " or "newline ", and no row should
     * be a standalone "@newline".
     */
    @Test
    public void newlineMarker_isPreservedAcrossPunctuationTokenizer() throws Exception {
        String tei = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<TEI xmlns=\"http://www.tei-c.org/ns/1.0\"><text><listBibl>"
                + "<bibl><label>1</label><lb/> Final Report, Recommendations,<lb/>"
                + " Independent Commission on Banking,<lb/> September 2011.<lb/> </bibl>"
                + "</listBibl></text></TEI>";

        List<String> labeled = parse(tei);

        assertThat(labeled, everyItem(not(is("@newline"))));
        assertThat(labeled, everyItem(not(startsWith("@ "))));
        assertThat(labeled, everyItem(not(startsWith("newline "))));
        assertThat(
                labeled,
                hasItems(
                        is("1 I-<label>"),
                        is("Final I-<reference>"),
                        is("Report <reference>")));
        assertThat(target.getTotalReferences(), is(1));
    }

    /**
     * Law-footnotes pattern: multiple <bibl> elements share an implicit footnote
     * number — the second <bibl> has no <label>. Its content must still be
     * labeled <reference> end-to-end (label propagation happens at runtime
     * elsewhere), with no stray "@"/"newline" rows.
     */
    @Test
    public void biblWithoutLabel_tagsContentAsReference() throws Exception {
        String tei = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<TEI xmlns=\"http://www.tei-c.org/ns/1.0\"><text><listBibl>"
                + "<bibl><label>3</label><lb/> First citation here.<lb/> </bibl>"
                + "<bibl>Second citation, no label.<lb/> </bibl>"
                + "</listBibl></text></TEI>";

        List<String> labeled = parse(tei);

        assertThat(labeled, everyItem(not(startsWith("@ "))));
        assertThat(labeled, everyItem(not(startsWith("newline "))));
        assertThat(
                labeled,
                hasItems(
                        is("3 I-<label>"),
                        is("First I-<reference>"),
                        is("Second I-<reference>"),
                        is("citation <reference>")));
        assertThat(target.getTotalReferences(), is(2));
    }

    /**
     * The new-style TEI training files (e.g. article/footnotes-refs flavor) carry a full
     * <teiHeader> with <sourceDesc><bibl>, application <label>s ("GROBID",
     * "PDF-TEI Editor") and lots of free text. None of that is part of the
     * reference list; it must not be counted toward totalReferences and must not
     * leak tokens into the labeled output.
     */
    @Test
    public void teiHeaderContent_isIgnored() throws Exception {
        String tei = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<TEI xmlns=\"http://www.tei-c.org/ns/1.0\">"
                + "<teiHeader>"
                + "  <fileDesc>"
                + "    <titleStmt><title>HeaderTitleToken</title></titleStmt>"
                + "    <sourceDesc>"
                + "      <bibl>HeaderBiblToken in sourceDesc must not be counted.</bibl>"
                + "    </sourceDesc>"
                + "  </fileDesc>"
                + "  <encodingDesc>"
                + "    <appInfo><application><label>GROBID</label></application></appInfo>"
                + "  </encodingDesc>"
                + "</teiHeader>"
                + "<text><listBibl>"
                + "<bibl><label>1</label> RealRefToken here.<lb/> </bibl>"
                + "</listBibl></text></TEI>";

        List<String> labeled = parse(tei);

        assertThat(target.getTotalReferences(), is(1));
        assertThat(labeled, everyItem(not(containsString("HeaderTitleToken"))));
        assertThat(labeled, everyItem(not(containsString("HeaderBiblToken"))));
        assertThat(labeled, everyItem(not(containsString("GROBID"))));
        assertThat(
                labeled,
                hasItems(
                        is("1 I-<label>"),
                        is("RealRefToken I-<reference>")));
    }

    /**
     * A <bibl type="footnote"> is a footnote without references (commentary only). The
     * whole element, footnote number included, must be a single <other> segment so the
     * model learns to skip it, and it must not count as a reference. The surrounding
     * references keep their usual labels.
     */
    @Test
    public void footnoteBibl_isLabelledOther() throws Exception {
        String tei = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<TEI xmlns=\"http://www.tei-c.org/ns/1.0\"><text><listBibl>"
                + "<bibl><label>1</label> Before ref.<lb/> </bibl>"
                + "<bibl type=\"footnote\"><label>2</label> Commentary only<lb/> here.</bibl>"
                + "<bibl><label>3</label> After ref.</bibl>"
                + "</listBibl></text></TEI>";

        List<String> labeled = parse(tei);

        assertThat(target.getTotalReferences(), is(2));
        int start = labeled.indexOf("2 I-<other>");
        assertThat(start >= 0, is(true));
        assertThat(
                labeled.subList(start, start + 4),
                is(List.of("2 I-<other>", "Commentary <other>", "only <other>", "here <other>")));
        assertThat(labeled.get(start + 4), is(". <other>"));
        assertThat(
                labeled,
                hasItems(
                        is("1 I-<label>"),
                        is("Before I-<reference>"),
                        is("3 I-<label>"),
                        is("After I-<reference>")));
        assertThat(labeled, everyItem(not(containsString("Commentary <reference>"))));
    }
}
