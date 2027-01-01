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
package org.grobid.core.engines;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.analyzers.GrobidAnalyzer;
import org.grobid.core.data.Person;
import org.grobid.core.layout.BoundingBox;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.layout.PDFAnnotation;
import org.grobid.core.main.LibraryLoader;

public class AuthorParserTest {

    @BeforeClass
    public static void init() {
        LibraryLoader.load();
    }

    @Test
    public void testEtAlCitation() throws Exception {
        AuthorParser parser = new AuthorParser();
        String input = "Smith, J. et al.";
        List<Person> persons = parser.processingCitation(input);

        assertNotNull(persons);
        assertFalse("Output should not contain 'et al'", persons.toString().contains("et al"));
    }

    @Test
    public void testEtAlHeader() throws Exception {
        AuthorParser parser = new AuthorParser();
        String input = "Smith, J. et al.";
        List<Person> persons = parser.processingHeader(input);
        assertNotNull(persons);
        assertFalse("Output should not contain 'et al'", persons.toString().contains("et al"));
    }

    @Test
    public void testEtAlWithGarbage() throws Exception {
        AuthorParser parser = new AuthorParser();
        String input = "Smith, J. et al. some garbage text here";
        List<Person> persons = parser.processingCitation(input);

        assertNotNull(persons);
        assertFalse("Output should not contain 'et al'", persons.toString().contains("et al"));
        assertFalse("Output should not contain trailing garbage text", persons.toString().contains("garbage"));
    }

    @Test
    public void testEtAlWithLeadingWhitespace() throws Exception {
        AuthorParser parser = new AuthorParser();
        String input = "  Smith, J. et al.";
        List<Person> persons = parser.processingCitation(input);

        assertNotNull(persons);
        assertFalse("Output should not contain 'et al'", persons.toString().contains("et al"));
    }

    @Test
    public void testNoEtAl() throws Exception {
        AuthorParser parser = new AuthorParser();
        String input = "Smith, J.";
        List<Person> persons = parser.processingCitation(input);
        assertNotNull(persons);
        // Should contain Smith
    }

    /**
     * Diagnoses the arXiv:2310.00185 (CARLA) regression by feeding the paper's
     * author block to the AUTHOR (NAMES_HEADER) model end-to-end and asserting
     * each Person's extracted markers. With the AuthorParser fix from commit
     * 0bc3b83d4 ("fix: author marker extraction"), multi-marker clusters like
     * "b, c" should split into individual markers ["b", "c"].
     *
     * If this test fails for Worrell/Miller/Hermes/Osman, the bug is in
     * AuthorParser's marker-cluster handling (or the AUTHOR model's labelling
     * of these specific token sequences). If it passes, the markers are being
     * extracted correctly and the upstream regression must be elsewhere
     * (e.g. how the HEADER model carves the author block into segments, or
     * something specific to PDF tokenisation).
     */
    @Test
    public void test_2310_00185_authorBlock_markerExtraction() throws Exception {
        AuthorParser parser = new AuthorParser();
        String input = "Harvey Huang* a, Gabriela Ojeda Valencia b, "
                + "Nicholas M. Gregg c, Gamaleldin M. Osman c, f, "
                + "Morgan N. Montoya b, Gregory A. Worrell b, c, "
                + "Kai J. Miller b, d, Dora Hermes* b, c, e";

        List<Person> persons = parser.processingHeader(input);

        assertNotNull(persons);
        // 8 authors expected
        assertTrue(
                "Expected 8 authors, got " + persons.size() + ": " + persons,
                persons.size() == 8);

        Map<String, List<String>> got = new HashMap<>();
        for (Person p : persons) {
            List<String> ms = p.getMarkers() != null ? p.getMarkers() : new ArrayList<>();
            got.put(p.getLastName(), ms);
        }

        // Single-marker authors
        assertThat(
                "Valencia",
                got.get("Ojeda Valencia") != null
                        ? got.get("Ojeda Valencia")
                        : got.get("Valencia"),
                containsInAnyOrder("b"));
        assertThat("Gregg", got.get("Gregg"), containsInAnyOrder("c"));
        assertThat("Montoya", got.get("Montoya"), containsInAnyOrder("b"));

        // Multi-marker, shared-marker authors — the regression target
        assertThat("Osman", got.get("Osman"), containsInAnyOrder("c", "f"));
        assertThat("Worrell", got.get("Worrell"), containsInAnyOrder("b", "c"));
        assertThat("Miller", got.get("Miller"), containsInAnyOrder("b", "d"));
        assertThat("Hermes", got.get("Hermes"), containsInAnyOrder("*", "b", "c", "e"));
    }

    @Test
    public void test_splitMarkers_keepsAlphanumericMarkerTogether() {
        // A mixed alphanumeric marker like "1a" must stay a single token so it
        // matches an affiliation whose marker is the literal "1a"; splitting it
        // into "1"/"a" would let the stray "1" match a different affiliation.
        assertThat(AuthorParser.splitMarkers("1a"), contains("1a"));
        // Comma-separated markers still split; digit and letter runs still group.
        assertThat(AuthorParser.splitMarkers("1, 2"), contains("1", "2"));
        assertThat(AuthorParser.splitMarkers("11"), contains("11"));
        // The literal "**" stays grouped.
        assertThat(AuthorParser.splitMarkers("1**"), contains("1", "**"));
    }

    @Test
    public void test_splitMarkers_keepsRepeatedSymbolRunTogether() {
        // A run of one repeated symbol is a single marker, whatever the symbol and
        // however long the run. "**" used to be special-cased; the rule is general.
        assertThat(AuthorParser.splitMarkers("**"), contains("**"));
        assertThat(AuthorParser.splitMarkers("***"), contains("***"));
        assertThat(AuthorParser.splitMarkers("††"), contains("††"));
        assertThat(AuthorParser.splitMarkers("‡‡‡"), contains("‡‡‡"));
        assertThat(AuthorParser.splitMarkers("§§§§"), contains("§§§§"));

        // Runs of different symbols stay separate markers.
        assertThat(AuthorParser.splitMarkers("*†"), contains("*", "†"));
        assertThat(AuthorParser.splitMarkers("§§ §"), contains("§§", "§"));

        // A longer run must not be conflated with the shorter marker it repeats:
        // an author marked "§§§§" is not affiliated to the institution marked "§".
        assertThat(
                AuthorParser.splitMarkers("*,§§§§"),
                contains("*", "§§§§"));
    }

    @Test
    public void test_splitMarkers_treatsRepeatedCommaAsMarker() {
        // A single comma separates markers, but a run of commas is itself a marker.
        assertThat(AuthorParser.splitMarkers("a,b"), contains("a", "b"));
        assertThat(AuthorParser.splitMarkers("a,,b"), contains("a", ",,", "b"));
        assertThat(AuthorParser.splitMarkers(",,,"), contains(",,,"));
        assertThat(
                AuthorParser.splitMarkers("‡,,§"),
                contains("‡", ",,", "§"));
    }

    @Test
    public void testWithoutLineBreaks() {
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken("Ann Lee ,\n Bo Kim\n");
        List<LayoutToken> result = AuthorParser.withoutLineBreaks(tokens);
        for (LayoutToken token : result) {
            assertFalse("no line break left", token.getText().equals("\n"));
        }
        assertTrue("trailing white space dropped", result.get(result.size() - 1).getText().equals("Kim"));
    }

    @Test
    public void testHeaderLineBreakInsideAuthorList() throws Exception {
        // eLife 00133: the author after the line break was dropped when the line break reached the features
        AuthorParser parser = new AuthorParser();
        String input = "Jing Yan 1 , Dan L Chao 1 , Shiori Toba 2 , Kotaro Koyasako 3,4 , Takuo Yasunaga 3,4,5 ,\n"
                + "Shinji Hirotsune 2 , Kang Shen 1 *\n";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);
        List<Person> persons = parser.processingHeaderWithLayoutTokens(tokens, null);
        assertNotNull(persons);
        List<String> lastNames = new ArrayList<>();
        for (Person person : persons) {
            lastNames.add(person.getLastName());
        }
        assertThat(lastNames, contains("Yan", "Chao", "Toba", "Koyasako", "Yasunaga", "Hirotsune", "Shen"));
    }

    /** Put the tokens on one line of page 1: 6 points per character, from x = 10. */
    private static void layOutOnOneLine(List<LayoutToken> tokens) {
        double x = 10;
        for (LayoutToken token : tokens) {
            token.setPage(1);
            token.setX(x);
            token.setY(100);
            token.setHeight(10);
            token.setWidth(6.0 * token.getText().length());
            x += token.getWidth();
        }
    }

    /** ORCID icon that starts in the middle of the first token and ends in the middle of the second one. */
    private static PDFAnnotation orcidIconBetween(LayoutToken before, LayoutToken after, String orcid) {
        double start = before.getX() + before.getWidth() / 2;
        double end = after.getX() + after.getWidth() / 2;
        PDFAnnotation annotation = new PDFAnnotation();
        annotation.setType(PDFAnnotation.Type.URI);
        annotation.setPageNumber(1);
        annotation.setDestination("https://orcid.org/" + orcid);
        annotation.setBoundingBoxes(List.of(BoundingBox.fromPointAndDimensions(1, start, 98, end - start, 13)));
        return annotation;
    }

    private static LayoutToken nthToken(List<LayoutToken> tokens, String text, int occurrence) {
        int seen = 0;
        for (LayoutToken token : tokens) {
            if (token.getText().equals(text) && ++seen == occurrence) {
                return token;
            }
        }
        throw new IllegalArgumentException("no occurrence " + occurrence + " of " + text);
    }

    @Test
    public void testHeaderOrcidIconNotGivenToTheNextAuthor() throws Exception {
        // grobid#1695: the second author has no ORCID icon, and got the ORCID of the first one
        AuthorParser parser = new AuthorParser();
        String input = "Jing Yan 1 , Dan L Chao 1 , Shiori Toba 2 , Kotaro Koyasako 3\n";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);
        layOutOnOneLine(tokens);
        List<PDFAnnotation> annotations = new ArrayList<>();
        // icons after the marker of the first and of the third author
        annotations.add(orcidIconBetween(nthToken(tokens, "1", 1), nthToken(tokens, ",", 1), "0000-0003-0321-3557"));
        annotations.add(orcidIconBetween(nthToken(tokens, "2", 1), nthToken(tokens, ",", 3), "0000-0002-9413-3976"));

        List<Person> persons = parser.processingHeaderWithLayoutTokens(tokens, annotations);

        assertNotNull(persons);
        assertEquals(4, persons.size());
        assertEquals("Yan", persons.get(0).getLastName());
        assertEquals("0000-0003-0321-3557", persons.get(0).getORCID());
        assertEquals("Chao", persons.get(1).getLastName());
        assertNull(persons.get(1).getORCID());
        assertEquals("Toba", persons.get(2).getLastName());
        assertEquals("0000-0002-9413-3976", persons.get(2).getORCID());
        assertNull(persons.get(3).getORCID());
    }

    private static PDFAnnotation orcidIcon(double x, double y, String orcid) {
        PDFAnnotation annotation = new PDFAnnotation();
        annotation.setType(PDFAnnotation.Type.URI);
        annotation.setPageNumber(1);
        annotation.setDestination("https://orcid.org/" + orcid);
        annotation.setBoundingBoxes(List.of(BoundingBox.fromPointAndDimensions(1, x, y, 11, 10)));
        return annotation;
    }

    /** One token per word, at the given position of page 1. */
    private static LayoutToken tokenAt(String text, double x, double y) {
        LayoutToken token = new LayoutToken(text);
        token.setPage(1);
        token.setX(x);
        token.setY(y);
        token.setHeight(10);
        token.setWidth(6.0 * text.length());
        return token;
    }

    @Test
    public void test_removeTextUnderOrcidIcons() {
        LayoutToken fang = tokenAt("Fang", 100, 100);
        // the icon of the second line is taller than its line and touches the name printed above it
        AuthorParser.removeTextUnderOrcidIcons(List.of(fang), List.of(orcidIcon(115, 109, ORCID_1)));
        assertEquals("Fang", fang.getText());
        // the icon touches the beginning of the next name
        AuthorParser.removeTextUnderOrcidIcons(List.of(fang), List.of(orcidIcon(95, 100, ORCID_1)));
        assertEquals("Fang", fang.getText());

        // the icon is drawn with characters glued to the name, and has two links
        LayoutToken pauw = tokenAt("PauwID", 100, 100);
        AuthorParser.removeTextUnderOrcidIcons(
                List.of(pauw),
                List.of(orcidIcon(124, 100, ORCID_1), orcidIcon(124, 99, ORCID_1)));
        assertEquals("Pauw", pauw.getText());

        AuthorParser.removeTextUnderOrcidIcons(List.of(fang), null);
        assertEquals("Fang", fang.getText());
    }

    @Test
    public void test_removeTextUnderOrcidIcons_linkOnANameInPieces() {
        // the name itself is the link, in three pieces that start in the middle of its words
        LayoutToken emma = tokenAt("Emma", 100, 100);
        LayoutToken le = tokenAt("Le", 130, 100);
        LayoutToken priol = tokenAt("Priol", 148, 100);
        List<PDFAnnotation> pieces = new ArrayList<>();
        for (double[] startAndEnd : new double[][]{{98, 137}, {135, 170}, {168, 180}}) {
            PDFAnnotation piece = orcidIcon(0, 0, ORCID_1);
            piece.setBoundingBoxes(
                    List.of(BoundingBox.fromTwoPoints(1, startAndEnd[0], 99, startAndEnd[1], 111)));
            pieces.add(piece);
        }
        AuthorParser.removeTextUnderOrcidIcons(List.of(emma, le, priol), pieces);
        assertEquals("Emma", emma.getText());
        assertEquals("Le", le.getText());
        assertEquals("Priol", priol.getText());
    }

    @Test
    public void test_assignOrcids() {
        // "Liu , [icon] Feng 1 [icon over the comma] , [icon] and [icon] Dong", and an icon on the next line
        LayoutToken liu = tokenAt("Liu", 10, 100);
        LayoutToken comma = tokenAt(",", 28, 100);
        LayoutToken feng = tokenAt("Feng", 60, 100);
        LayoutToken marker = tokenAt("1", 84, 98);
        LayoutToken secondComma = tokenAt(",", 92, 100);
        LayoutToken and = tokenAt("and", 120, 100);
        LayoutToken dong = tokenAt("Dong", 160, 100);
        Person liuAuthor = new Person();
        Person fengAuthor = new Person();
        Person dongAuthor = new Person();
        Map<LayoutToken, Person> authorOfToken = new IdentityHashMap<>();
        authorOfToken.put(liu, liuAuthor);
        authorOfToken.put(feng, fengAuthor);
        authorOfToken.put(marker, fengAuthor);
        authorOfToken.put(dong, dongAuthor);
        Set<LayoutToken> nameTokens = Set.of(liu, feng, dong);
        List<LayoutToken> tokens = List.of(liu, comma, feng, marker, secondComma, and, dong);

        AuthorParser.assignOrcids(
                tokens,
                authorOfToken,
                nameTokens,
                List.of(
                        orcidIcon(40, 100, ORCID_1),
                        orcidIcon(91, 100, ORCID_2),
                        // Feng has one already
                        orcidIcon(104, 100, "0000-0002-0000-0003"),
                        // after "and"
                        orcidIcon(142, 100, "0000-0002-0000-0004"),
                        // another line
                        orcidIcon(190, 115, "0000-0002-0000-0005")));

        assertEquals(ORCID_1, liuAuthor.getORCID());
        assertEquals(ORCID_2, fengAuthor.getORCID());
        assertNull(dongAuthor.getORCID());

        AuthorParser.assignOrcids(tokens, authorOfToken, nameTokens, null);
        assertNull(dongAuthor.getORCID());
    }

    @Test
    public void test_assignOrcids_linkOnAName() {
        // the name of the second author is the link: it says nothing about the first one
        LayoutToken liu = tokenAt("Liu", 10, 100);
        LayoutToken li = tokenAt("Li", 40, 100);
        Person liuAuthor = new Person();
        Person liAuthor = new Person();
        Map<LayoutToken, Person> authorOfToken = new IdentityHashMap<>();
        authorOfToken.put(liu, liuAuthor);
        authorOfToken.put(li, liAuthor);
        PDFAnnotation link = orcidIcon(0, 0, ORCID_1);
        link.setBoundingBoxes(List.of(BoundingBox.fromPointAndDimensions(1, 39, 99, 14, 12)));

        AuthorParser.assignOrcids(List.of(liu, li), authorOfToken, Set.of(liu, li), List.of(link));

        assertNull(liuAuthor.getORCID());
        assertEquals(ORCID_1, liAuthor.getORCID());
    }

    @Test
    public void test_assignOrcids_iconsBeforeNames() {
        // Brain Communications: "Drenth ,1 [icon]Foster [icon]Bertens"
        LayoutToken drenth = tokenAt("Drenth", 10, 100);
        LayoutToken marker = tokenAt("1", 50, 98);
        LayoutToken foster = tokenAt("Foster", 71, 100);
        LayoutToken bertens = tokenAt("Bertens", 123, 100);
        Person drenthAuthor = new Person();
        Person fosterAuthor = new Person();
        Person bertensAuthor = new Person();
        Map<LayoutToken, Person> authorOfToken = new IdentityHashMap<>();
        authorOfToken.put(drenth, drenthAuthor);
        authorOfToken.put(marker, drenthAuthor);
        authorOfToken.put(foster, fosterAuthor);
        authorOfToken.put(bertens, bertensAuthor);

        AuthorParser.assignOrcids(
                List.of(drenth, marker, foster, bertens),
                authorOfToken,
                Set.of(drenth, foster, bertens),
                List.of(orcidIcon(60, 100, ORCID_1), orcidIcon(112, 100, ORCID_2)));

        assertNull(drenthAuthor.getORCID());
        assertEquals(ORCID_1, fosterAuthor.getORCID());
        assertEquals(ORCID_2, bertensAuthor.getORCID());
    }

    @Test
    public void test_assignOrcids_orcidWrittenAfterTheName() {
        // "https://...  Haakman": the written ORCID of the author on the left, who is not in this block
        LayoutToken haakman = tokenAt("Haakman", 120, 100);
        Person haakmanAuthor = new Person();
        Map<LayoutToken, Person> authorOfToken = new IdentityHashMap<>();
        authorOfToken.put(haakman, haakmanAuthor);
        PDFAnnotation link = orcidIcon(0, 0, ORCID_1);
        link.setBoundingBoxes(List.of(BoundingBox.fromPointAndDimensions(1, 10, 99, 100, 12)));
        AuthorParser.assignOrcids(List.of(haakman), authorOfToken, Set.of(haakman), List.of(link));
        assertNull(haakmanAuthor.getORCID());

        // "Olthof  https://...  Haakman", closer to the next name
        LayoutToken olthof = tokenAt("Olthof", 10, 100);
        Person olthofAuthor = new Person();
        authorOfToken.put(olthof, olthofAuthor);
        link.setBoundingBoxes(List.of(BoundingBox.fromPointAndDimensions(1, 63, 99, 50, 12)));
        AuthorParser.assignOrcids(List.of(olthof, haakman), authorOfToken, Set.of(olthof, haakman), List.of(link));
        assertEquals(ORCID_1, olthofAuthor.getORCID());
        assertNull(haakmanAuthor.getORCID());
    }

    @Test
    public void test_annotationsOfBlock() {
        // two authors side by side, each in its own block: "Archivio [icon]      Korman [icon]"
        List<LayoutToken> archivio = List.of(tokenAt("Archivio", 10, 100));
        List<LayoutToken> korman = List.of(tokenAt("Korman", 200, 100));
        PDFAnnotation archivioIcon = orcidIcon(60, 100, ORCID_1);
        PDFAnnotation kormanIcon = orcidIcon(238, 100, ORCID_2);
        PDFAnnotation otherLink = orcidIcon(60, 100, ORCID_1);
        otherLink.setDestination("https://example.org");
        List<List<LayoutToken>> blocks = List.of(archivio, korman);
        List<PDFAnnotation> annotations = List.of(archivioIcon, kormanIcon, otherLink);

        assertThat(
                AuthorParser.annotationsOfBlock(archivio, blocks, annotations),
                contains(archivioIcon, otherLink));
        assertThat(AuthorParser.annotationsOfBlock(korman, blocks, annotations), contains(kormanIcon, otherLink));
        assertNull(AuthorParser.annotationsOfBlock(korman, blocks, null));
    }

    private static final String ORCID_1 = "0000-0002-0194-4738";
    private static final String ORCID_2 = "0000-0003-0481-3853";
}
