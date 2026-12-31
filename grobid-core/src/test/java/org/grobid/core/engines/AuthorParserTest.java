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
import java.util.HashSet;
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
    public void test_orcidFromAnnotations_ignoresTheOrcidOfAPreviousAuthor() {
        // grobid#1695: the icon after the markers of an author also touches the comma that follows it
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken("3 , Ewelina");
        layOutOnOneLine(tokens);
        LayoutToken marker = nthToken(tokens, "3", 1);
        LayoutToken comma = nthToken(tokens, ",", 1);
        List<PDFAnnotation> annotations = List.of(orcidIconBetween(marker, comma, "0000-0003-0321-3557"));
        Set<String> previousOrcids = new HashSet<>();

        String orcid = AuthorParser.orcidFromAnnotations(List.of(marker), annotations, previousOrcids);
        assertEquals("0000-0003-0321-3557", orcid);

        // the same icon, met with the token after it once the author is complete
        previousOrcids.add(orcid);
        assertNull(AuthorParser.orcidFromAnnotations(List.of(comma), annotations, previousOrcids));
        assertEquals(",", comma.getText());
    }

    @Test
    public void test_orcidFromAnnotations_noAnnotation() {
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken("Ann Lee");
        layOutOnOneLine(tokens);
        assertNull(AuthorParser.orcidFromAnnotations(tokens, null, new HashSet<>()));
        assertNull(AuthorParser.orcidFromAnnotations(tokens, new ArrayList<>(), new HashSet<>()));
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
}
