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
package org.grobid.core.data;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.ComparisonFailure;
import org.junit.Test;

import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.engines.label.TaggingLabels;
import org.grobid.core.layout.BoundingBox;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.utilities.GrobidProperties;

/**
 * Compares the TEI and BibTeX serialisations of hand-built {@link BiblioItem}s with the files
 * stored under {@code src/test/resources/org/grobid/core/data/golden}.
 *
 * <p>These files pin the current serialisation, character for character, tabulations and
 * line breaks included. They were generated once from the code and are never written by this
 * test: they must only change together with a deliberate change of the TEI or BibTeX output.
 * In particular they are the safety net for refactoring {@code BiblioItem.toTEI}, whose three
 * branches (item in a book or in proceedings, item in a journal or in a series, standalone
 * item) each carry their own copy of the code for the publication date and for the
 * indentation. As they pin what the code does, they also contain the known oddities of this
 * output (for instance the author block, which is not shifted with the indentation level).
 *
 * <p>The files of a single item hold one {@code biblStruct}; the files of a series of small
 * items (dates, edge cases, English titles) hold one {@code biblStruct} per item inside a
 * {@code listBibl}, each preceded by a comment naming the item.
 *
 * <p>The configuration and the lexicon (country codes) are loaded from grobid-home. The items
 * with an English title also run the language identifier, on sentences long enough for a
 * stable result. No model and no native library is involved.
 */
public class BiblioItemToTEIGoldenTest {

    private static final String GOLDEN_FOLDER = "golden/";

    private static Locale defaultLocale;

    @BeforeClass
    public static void setUpClass() {
        GrobidProperties.getInstance();
        // coordinates are formatted with the default locale
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.US);
    }

    @AfterClass
    public static void tearDownClass() {
        Locale.setDefault(defaultLocale);
    }

    // ---------- journal article ----------

    @Test
    public void toTEI_journalArticleIndent0_shouldMatchGolden() throws Exception {
        String golden = "biblio-journal-indent0.tei.xml";
        assertGolden(golden, "toTEI(0)", journalArticle().toTEI(0));
        assertGolden(golden, "toTEI(0, 0)", journalArticle().toTEI(0, 0));
        assertGolden(golden, "toTEI(0, config)", journalArticle().toTEI(0, defaultConfig()));
        assertGolden(golden, "toTEI(0, 0, config)", journalArticle().toTEI(0, 0, defaultConfig()));
    }

    @Test
    public void toTEI_journalArticleIndent2_shouldMatchGolden() throws Exception {
        String golden = "biblio-journal-indent2.tei.xml";
        assertGolden(golden, "toTEI(7, 2)", journalArticle().toTEI(7, 2));
        assertGolden(golden, "toTEI(7, 2, config)", journalArticle().toTEI(7, 2, defaultConfig()));
    }

    @Test
    public void toTEI_journalArticleIndent0RawAndCoordinates_shouldMatchGolden() throws Exception {
        String golden = "biblio-journal-indent0-raw-coords.tei.xml";
        assertGolden(golden, "toTEI(0, config)", journalArticle().toTEI(0, rawAndCoordinatesConfig()));
        assertGolden(golden, "toTEI(0, 0, config)", journalArticle().toTEI(0, 0, rawAndCoordinatesConfig()));
    }

    @Test
    public void toTEI_journalArticleIndent2RawAndCoordinates_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-journal-indent2-raw-coords.tei.xml",
                "toTEI(7, 2, config)",
                journalArticle().toTEI(7, 2, rawAndCoordinatesConfig()));
    }

    @Test
    public void toBibTeX_journalArticle_shouldMatchGolden() throws Exception {
        String golden = "biblio-journal.bib";
        assertGolden(golden, "toBibTeX()", journalArticle().toBibTeX());
        assertGolden(golden, "toBibTeX(id)", journalArticle().toBibTeX("martin2021deep"));
        assertGolden(golden, "toBibTeX(id, config)", journalArticle().toBibTeX("martin2021deep", defaultConfig()));
    }

    @Test
    public void toBibTeX_journalArticleRawCitation_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-journal-raw.bib",
                "toBibTeX(id, config)",
                journalArticle().toBibTeX("ref1", rawAndCoordinatesConfig()));
    }

    // ---------- book chapter ----------

    @Test
    public void toTEI_bookChapterIndent0_shouldMatchGolden() throws Exception {
        String golden = "biblio-book-chapter-indent0.tei.xml";
        assertGolden(golden, "toTEI(0)", bookChapter().toTEI(0));
        assertGolden(golden, "toTEI(0, 0)", bookChapter().toTEI(0, 0));
        assertGolden(golden, "toTEI(0, config)", bookChapter().toTEI(0, defaultConfig()));
        assertGolden(golden, "toTEI(0, 0, config)", bookChapter().toTEI(0, 0, defaultConfig()));
    }

    @Test
    public void toTEI_bookChapterIndent2_shouldMatchGolden() throws Exception {
        String golden = "biblio-book-chapter-indent2.tei.xml";
        assertGolden(golden, "toTEI(7, 2)", bookChapter().toTEI(7, 2));
        assertGolden(golden, "toTEI(7, 2, config)", bookChapter().toTEI(7, 2, defaultConfig()));
    }

    @Test
    public void toTEI_bookChapterIndent0RawAndCoordinates_shouldMatchGolden() throws Exception {
        String golden = "biblio-book-chapter-indent0-raw-coords.tei.xml";
        assertGolden(golden, "toTEI(0, config)", bookChapter().toTEI(0, rawAndCoordinatesConfig()));
        assertGolden(golden, "toTEI(0, 0, config)", bookChapter().toTEI(0, 0, rawAndCoordinatesConfig()));
    }

    @Test
    public void toTEI_bookChapterIndent2RawAndCoordinates_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-book-chapter-indent2-raw-coords.tei.xml",
                "toTEI(7, 2, config)",
                bookChapter().toTEI(7, 2, rawAndCoordinatesConfig()));
    }

    @Test
    public void toTEI_bookChapterWithoutIdentifier_shouldMatchGolden() throws Exception {
        String golden = "biblio-book-chapter-no-id-indent2.tei.xml";
        assertGolden(golden, "toTEI(-1, 2)", bookChapter().toTEI(-1, 2));
        assertGolden(golden, "toTEI(-1, 2, config)", bookChapter().toTEI(-1, 2, defaultConfig()));
    }

    @Test
    public void toBibTeX_bookChapter_shouldMatchGolden() throws Exception {
        String golden = "biblio-book-chapter.bib";
        assertGolden(golden, "toBibTeX()", bookChapter().toBibTeX());
        assertGolden(golden, "toBibTeX(id)", bookChapter().toBibTeX("lafferty2010conditional"));
        assertGolden(
                golden,
                "toBibTeX(id, config)",
                bookChapter().toBibTeX("lafferty2010conditional", defaultConfig()));
    }

    @Test
    public void toBibTeX_bookChapterRawCitation_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-book-chapter-raw.bib",
                "toBibTeX(id, config)",
                bookChapter().toBibTeX("ref2", rawAndCoordinatesConfig()));
    }

    // ---------- conference paper ----------

    @Test
    public void toTEI_conferencePaperIndent0_shouldMatchGolden() throws Exception {
        String golden = "biblio-conference-indent0.tei.xml";
        assertGolden(golden, "toTEI(0)", conferencePaper().toTEI(0));
        assertGolden(golden, "toTEI(0, 0)", conferencePaper().toTEI(0, 0));
        assertGolden(golden, "toTEI(0, config)", conferencePaper().toTEI(0, defaultConfig()));
        assertGolden(golden, "toTEI(0, 0, config)", conferencePaper().toTEI(0, 0, defaultConfig()));
    }

    @Test
    public void toTEI_conferencePaperIndent2_shouldMatchGolden() throws Exception {
        String golden = "biblio-conference-indent2.tei.xml";
        assertGolden(golden, "toTEI(7, 2)", conferencePaper().toTEI(7, 2));
        assertGolden(golden, "toTEI(7, 2, config)", conferencePaper().toTEI(7, 2, defaultConfig()));
    }

    @Test
    public void toTEI_conferencePaperIndent0RawAndCoordinates_shouldMatchGolden() throws Exception {
        String golden = "biblio-conference-indent0-raw-coords.tei.xml";
        assertGolden(golden, "toTEI(0, config)", conferencePaper().toTEI(0, rawAndCoordinatesConfig()));
        assertGolden(golden, "toTEI(0, 0, config)", conferencePaper().toTEI(0, 0, rawAndCoordinatesConfig()));
    }

    @Test
    public void toTEI_conferencePaperIndent2RawAndCoordinates_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-conference-indent2-raw-coords.tei.xml",
                "toTEI(7, 2, config)",
                conferencePaper().toTEI(7, 2, rawAndCoordinatesConfig()));
    }

    @Test
    public void toBibTeX_conferencePaper_shouldMatchGolden() throws Exception {
        String golden = "biblio-conference.bib";
        assertGolden(golden, "toBibTeX()", conferencePaper().toBibTeX());
        assertGolden(golden, "toBibTeX(id)", conferencePaper().toBibTeX("lopez2013layoutaware"));
        assertGolden(
                golden,
                "toBibTeX(id, config)",
                conferencePaper().toBibTeX("lopez2013layoutaware", defaultConfig()));
    }

    @Test
    public void toBibTeX_conferencePaperRawCitation_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-conference-raw.bib",
                "toBibTeX(id, config)",
                conferencePaper().toBibTeX("ref3", rawAndCoordinatesConfig()));
    }

    // ---------- technical report ----------

    @Test
    public void toTEI_reportIndent0_shouldMatchGolden() throws Exception {
        String golden = "biblio-report-indent0.tei.xml";
        assertGolden(golden, "toTEI(0)", report().toTEI(0));
        assertGolden(golden, "toTEI(0, 0)", report().toTEI(0, 0));
        assertGolden(golden, "toTEI(0, config)", report().toTEI(0, defaultConfig()));
        assertGolden(golden, "toTEI(0, 0, config)", report().toTEI(0, 0, defaultConfig()));
    }

    @Test
    public void toTEI_reportIndent2_shouldMatchGolden() throws Exception {
        String golden = "biblio-report-indent2.tei.xml";
        assertGolden(golden, "toTEI(7, 2)", report().toTEI(7, 2));
        assertGolden(golden, "toTEI(7, 2, config)", report().toTEI(7, 2, defaultConfig()));
    }

    @Test
    public void toTEI_reportIndent0RawAndCoordinates_shouldMatchGolden() throws Exception {
        String golden = "biblio-report-indent0-raw-coords.tei.xml";
        assertGolden(golden, "toTEI(0, config)", report().toTEI(0, rawAndCoordinatesConfig()));
        assertGolden(golden, "toTEI(0, 0, config)", report().toTEI(0, 0, rawAndCoordinatesConfig()));
    }

    @Test
    public void toTEI_reportIndent2RawAndCoordinates_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-report-indent2-raw-coords.tei.xml",
                "toTEI(7, 2, config)",
                report().toTEI(7, 2, rawAndCoordinatesConfig()));
    }

    @Test
    public void toBibTeX_report_shouldMatchGolden() throws Exception {
        String golden = "biblio-report.bib";
        assertGolden(golden, "toBibTeX()", report().toBibTeX());
        assertGolden(golden, "toBibTeX(id)", report().toBibTeX("2009grobid"));
        assertGolden(golden, "toBibTeX(id, config)", report().toBibTeX("2009grobid", defaultConfig()));
    }

    @Test
    public void toBibTeX_reportRawCitation_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-report-raw.bib",
                "toBibTeX(id, config)",
                report().toBibTeX("ref4", rawAndCoordinatesConfig()));
    }

    // ---------- item with authors and editors given as strings only ----------

    @Test
    public void toBibTeX_itemWithAuthorsAsString_shouldMatchGolden() throws Exception {
        String golden = "biblio-misc.bib";
        assertGolden(golden, "toBibTeX()", itemWithAuthorsAsString().toBibTeX());
        assertGolden(golden, "toBibTeX(id)", itemWithAuthorsAsString().toBibTeX("darwin58onthe"));
    }

    // ---------- publication date, in each of the three branches of toTEI ----------

    @Test
    public void toTEI_datesInBookIndent0_shouldMatchGolden() throws Exception {
        assertGolden("biblio-dates-book-indent0.tei.xml", "toTEI(i, 0)", dates(this::itemInBook, 0));
    }

    @Test
    public void toTEI_datesInBookIndent2_shouldMatchGolden() throws Exception {
        assertGolden("biblio-dates-book-indent2.tei.xml", "toTEI(i, 2)", dates(this::itemInBook, 2));
    }

    @Test
    public void toTEI_datesInJournalIndent0_shouldMatchGolden() throws Exception {
        assertGolden("biblio-dates-journal-indent0.tei.xml", "toTEI(i, 0)", dates(this::itemInJournal, 0));
    }

    @Test
    public void toTEI_datesInJournalIndent2_shouldMatchGolden() throws Exception {
        assertGolden("biblio-dates-journal-indent2.tei.xml", "toTEI(i, 2)", dates(this::itemInJournal, 2));
    }

    @Test
    public void toTEI_datesInStandaloneItemIndent0_shouldMatchGolden() throws Exception {
        assertGolden("biblio-dates-standalone-indent0.tei.xml", "toTEI(i, 0)", dates(this::standaloneItem, 0));
    }

    @Test
    public void toTEI_datesInStandaloneItemIndent2_shouldMatchGolden() throws Exception {
        assertGolden("biblio-dates-standalone-indent2.tei.xml", "toTEI(i, 2)", dates(this::standaloneItem, 2));
    }

    // ---------- small items for the branches not reached by the four items above ----------

    @Test
    public void toTEI_edgeCasesIndent0_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-edge-cases-indent0.tei.xml",
                "toTEI(i, 0, config)",
                listBibl(edgeCases(), 0, rawAndCoordinatesConfig()));
    }

    @Test
    public void toTEI_edgeCasesIndent2_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-edge-cases-indent2.tei.xml",
                "toTEI(i, 2, config)",
                listBibl(edgeCases(), 2, rawAndCoordinatesConfig()));
    }

    // ---------- English title: these items run the language identifier ----------

    @Test
    public void toTEI_englishTitlesIndent0_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-english-titles-indent0.tei.xml",
                "toTEI(i, 0)",
                listBibl(englishTitles(), 0, defaultConfig()));
    }

    @Test
    public void toTEI_englishTitlesIndent2_shouldMatchGolden() throws Exception {
        assertGolden(
                "biblio-english-titles-indent2.tei.xml",
                "toTEI(i, 2)",
                listBibl(englishTitles(), 2, defaultConfig()));
    }

    // ---------- the four fully populated items ----------

    /**
     * Article in a journal: authors with all name parts, email, ORCID and structured
     * affiliations, one affiliation attached to no author, every identifier, and a date
     * normalised to the day with its raw form.
     */
    private static BiblioItem journalArticle() {
        BiblioItem biblio = new BiblioItem();
        biblio.setLanguage("en");
        biblio.setTitle("Deep learning for \"reference\" extraction: a comparison of <CRF> & neural models");

        Affiliation university = new Affiliation();
        university.addDepartment("Department of Computer Science");
        university.addLaboratory("Machine Learning Lab");
        university.addInstitution("University of Nowhere");
        university.setAddrLine("1 Main Street");
        university.setPostCode("75005");
        university.setSettlement("Paris");
        university.setRegion("Île-de-France");
        university.setCountry("France");
        university.setMarker("1");
        university.setRawAffiliationString(
                "Department of Computer Science, Machine Learning Lab, University of Nowhere, 1 Main Street, 75005 Paris, France");
        university.setFailAffiliation(false);
        university.setLayoutTokens(tokens(1, 50, 130, "Department", "of", "Computer", "Science"));

        Affiliation institutes = new Affiliation();
        institutes.addDepartment("Department of Physics");
        institutes.addDepartment("Department of Chemistry");
        institutes.addLaboratory("Laboratory A");
        institutes.addLaboratory("Laboratory B");
        institutes.addInstitution("Institute of Elsewhere");
        institutes.addInstitution("Academy of Sciences & Arts");
        institutes.setPostBox("PO Box 12");
        institutes.setCountry("Wakanda");
        institutes.setRawAffiliationString("Institute of Elsewhere, Academy of Sciences & Arts, PO Box 12, Wakanda");
        institutes.setFailAffiliation(false);
        institutes.setLayoutTokens(tokens(1, 50, 150, "Institute", "of", "Elsewhere"));

        Affiliation unattached = new Affiliation();
        unattached.addInstitution("Unattached Research Center");
        unattached.setSettlement("Boston");
        unattached.setRegion("MA");
        unattached.setCountry("USA");
        unattached.setRawAffiliationString("Unattached Research Center, Boston, MA, USA");
        unattached.setLayoutTokens(tokens(1, 50, 170, "Unattached", "Research", "Center"));

        Person first = person("Alice", "B.", "Martin");
        first.setTitle("Dr");
        first.setSuffix("Jr");
        first.setEmail("alice.martin@example.org");
        first.setORCID("0000-0002-1825-0097");
        first.setAffiliations(Arrays.asList(university));
        first.setLayoutTokens(tokens(1, 50, 110, "Alice", "B.", "Martin"));

        Person second = person("Wei", null, "Zhang");
        second.setAffiliations(Arrays.asList(university, institutes));
        second.setLayoutTokens(tokens(1, 220, 110, "Wei", "Zhang"));

        Person third = person(null, null, "O'Neil");

        biblio.setFullAuthors(new ArrayList<>(Arrays.asList(first, second, third)));
        biblio.setFullAffiliations(new ArrayList<>(Arrays.asList(university, institutes, unattached)));

        biblio.setJournal("Journal of Machine Learning Research");
        biblio.setJournalAbbrev("J. Mach. Learn. Res.");
        biblio.setISSN("1532-4435");
        biblio.setISSNe("1533-7928");
        biblio.setVolumeBlock("22", false);
        biblio.setIssue("3");
        biblio.setPageRange("123--145");
        biblio.setPublisher("Microtome Publishing");
        biblio.setLocation("Brookline, MA");

        biblio.setNormalizedPublicationDate(date(2021, 3, 15));
        biblio.setPublicationDate("15 March 2021");

        biblio.setDOI("10.1234/jmlr.2021.0042");
        biblio.setHalId("hal-01234567");
        biblio.setArXivId("arXiv:2101.01234v2");
        biblio.setPMID("12345678");
        biblio.setPMCID("PMC7654321");
        biblio.setPII("S0000-0000(21)00042-X");
        biblio.setArk("ark:/12345/abc-def");
        biblio.setIstexId("ABCDEF0123456789ABCDEF0123456789ABCDEF01");
        biblio.setPubnum("Report 42");
        biblio.setOAURL("https://example.org/oa/paper.pdf?version=1&format=pdf");
        biblio.setWeb("https://example.org/paper");

        biblio.setNote("Corrected version");
        biblio.setKeyword("machine learning, citation parsing, conditional random fields");
        biblio.setKeywords(
                new ArrayList<>(
                        Arrays.asList(
                                new Keyword("machine learning", "author"),
                                new Keyword("citation parsing", "author"),
                                new Keyword("conditional random fields", "author"))));
        biblio.setAbstract(
                "We compare several models for the extraction of \"bibliographical\" references & show that x < y.");
        biblio.setReference(
                "A. B. Martin, W. Zhang, O'Neil. Deep learning for \"reference\" extraction:\n"
                        + "a comparison of <CRF> & neural models.   J. Mach. Learn. Res. 22(3), 123-145, 2021.");

        biblio.setStatus("consolidated");
        biblio.setConsolidationService("crossref");

        biblio.setCoordinates(
                Arrays.asList(
                        BoundingBox.fromPointAndDimensions(1, 50, 90, 400, 60),
                        BoundingBox.fromPointAndDimensions(2, 50, 30, 400, 12.5)));
        biblio.setLayoutTokensForLabel(
                tokens(1, 50, 90, "Deep", "learning", "for", "reference", "extraction"),
                TaggingLabels.CITATION_TITLE);
        biblio.setLayoutTokensForLabel(
                tokens(2, 50, 30, "Journal", "of", "Machine", "Learning", "Research"),
                TaggingLabels.CITATION_JOURNAL);
        return biblio;
    }

    /**
     * Chapter of a book that belongs to a series: editors as persons, a collaboration next to
     * authors without affiliation, affiliations and addresses given as raw strings, and a
     * normalised date with the year only and no raw form.
     */
    private static BiblioItem bookChapter() {
        BiblioItem biblio = new BiblioItem();
        biblio.setTitle("Conditional random fields for sequence labelling");
        biblio.setBookTitle("Handbook of Natural Language Processing");
        biblio.setSerieTitle("Lecture Notes in Computer Science");

        Person first = person("John", "D.", "Lafferty");
        first.setLayoutTokens(tokens(3, 60, 200, "John", "D.", "Lafferty"));
        Person second = person("Andrew", null, "McCallum");
        biblio.setFullAuthors(new ArrayList<>(Arrays.asList(first, second)));
        biblio.setCollaboration("The Sequence Labelling Consortium");
        biblio.setAffiliation("University of Somewhere; Institute of Elsewhere");
        biblio.setAddress("Somewhere, Italy; Elsewhere, Germany");

        Person firstEditor = person("Nitin", null, "Indurkhya");
        Person secondEditor = person("Fred", "J.", "Damerau");
        secondEditor.setSuffix("Sr");
        Person editorWithoutName = new Person();
        biblio.setFullEditors(new ArrayList<>(Arrays.asList(firstEditor, secondEditor, editorWithoutName)));

        biblio.setPublisher("Chapman & Hall");
        biblio.setLocation("Boca Raton, FL");
        biblio.setVolumeBlock("2", false);
        biblio.setIssue("1");
        biblio.setPageRange("45--67");
        biblio.setNormalizedPublicationDate(date(2010, -1, -1));
        biblio.setISBN13("978-1-4200-8592-1");
        biblio.setISBN10("1420085921");
        biblio.setInstitution("Institute of Elsewhere");

        biblio.setDOI("10.1201/9781420085938-c5");
        biblio.setNote("Second edition");
        biblio.setKeyword("sequence labelling; graphical models");
        biblio.setKeywords(
                new ArrayList<>(Arrays.asList(new Keyword("sequence labelling"), new Keyword("graphical models"))));
        biblio.setAbstract("This chapter introduces conditional random fields.");
        biblio.setReference(
                "J. D. Lafferty, A. McCallum. Conditional random fields for sequence labelling. "
                        + "In Handbook of Natural Language Processing, pp. 45-67, 2010.");

        biblio.setCoordinates(Arrays.asList(BoundingBox.fromPointAndDimensions(3, 60, 200, 380, 34)));
        biblio.setLayoutTokensForLabel(
                tokens(3, 60, 212, "Conditional", "random", "fields"),
                TaggingLabels.CITATION_TITLE);
        biblio.setLayoutTokensForLabel(
                tokens(3, 60, 224, "Handbook", "of", "Natural", "Language", "Processing"),
                TaggingLabels.CITATION_BOOKTITLE);
        biblio.setLayoutTokensForLabel(
                tokens(4, 60, 20, "Lecture", "Notes", "in", "Computer", "Science"),
                TaggingLabels.CITATION_SERIES);
        return biblio;
    }

    /**
     * Paper in conference proceedings with an event located with town and country: editors
     * are given as a string, both authors have an email, and the date is normalised to the
     * month with its raw form.
     */
    private static BiblioItem conferencePaper() {
        BiblioItem biblio = new BiblioItem();
        biblio.setLanguage("en");
        biblio.setTitle("Layout-aware extraction of header metadata");
        biblio.setBookTitle("Proceedings of the 12th International Conference on Document Analysis and Recognition");
        biblio.setEvent("ICDAR 2013");
        biblio.setLocation("Washington, DC, USA");
        biblio.setTown("Washington");
        biblio.setCountry("USA");

        Person first = person("Patrice", null, "Lopez");
        first.setEmail("patrice.lopez@example.org");
        Person second = person("Laurent", "M.", "Romary");
        second.setEmail("laurent.romary@example.org");
        second.setORCID("https://orcid.org/0000-0002-0756-0508");
        biblio.setFullAuthors(new ArrayList<>(Arrays.asList(first, second)));

        biblio.addEditor("A. Editor");
        biblio.addEditor("B. O'Editor");

        biblio.setPublisher("IEEE");
        biblio.setVolumeBlock("1", false);
        biblio.setPageRange("1280--1284");
        biblio.setNormalizedPublicationDate(date(2013, 8, -1));
        biblio.setPublicationDate("August 2013");

        biblio.setDOI("10.1109/ICDAR.2013.258");
        biblio.setWeb("https://example.org/icdar2013/258");
        biblio.setKeyword("header extraction, layout analysis, PDF");
        biblio.setKeywords(
                new ArrayList<>(
                        Arrays.asList(
                                new Keyword("header extraction"),
                                new Keyword("layout analysis"),
                                new Keyword("PDF"))));
        biblio.setAbstract("We present a layout-aware approach for extracting the header metadata of articles.");
        biblio.setReference(
                "P. Lopez, L. M. Romary. Layout-aware extraction of header metadata. "
                        + "In Proceedings of the 12th International Conference on Document Analysis and Recognition, "
                        + "pages 1280-1284, Washington, DC, USA, August 2013. IEEE.");

        biblio.setCoordinates(Arrays.asList(BoundingBox.fromPointAndDimensions(5, 40, 300, 420, 46)));
        biblio.setLayoutTokensForLabel(
                tokens(5, 40, 300, "Layout-aware", "extraction", "of", "header", "metadata"),
                TaggingLabels.CITATION_TITLE);
        biblio.setLayoutTokensForLabel(
                tokens(5, 40, 312, "Proceedings", "of", "the", "12th", "International", "Conference"),
                TaggingLabels.CITATION_BOOKTITLE);
        return biblio;
    }

    /**
     * Standalone technical report: a collaboration as only author, editors as a string, the
     * notes on submission, download and dedication, HAL subjects and identifiers, keywords
     * introduced by subject descriptors, and a date given as a raw string only.
     */
    private static BiblioItem report() {
        BiblioItem biblio = new BiblioItem();
        biblio.setTitle("GROBID: combining automatic bibliographic data recognition and term extraction");
        biblio.setCollaboration("The GROBID Collaboration");
        biblio.setEditors("J. Doe ; R. Roe");
        biblio.setBookType("Technical Report");

        biblio.setPublicationDate("September 2009");
        biblio.setPublisher("INRIA");
        biblio.setVolumeBlock("RR-7214", false);
        biblio.setPageRange("1--42");
        biblio.setLocation("Nancy, France");
        biblio.setInstitution("Institut National de Recherche en Informatique & en Automatique");

        biblio.setHalId("inria-00493437");
        biblio.setPubnum("RR-7214");
        biblio.setSubmission("Submitted to the European Conference on Digital Libraries");
        biblio.setSubmissionDate("1 April 2009");
        biblio.setDownloadDate("2 May 2010");
        biblio.setDedication("To all the PDF files");
        biblio.setNote("Research report");
        biblio.addSubject("Computer Science [cs]/Digital Libraries [cs.DL]");
        biblio.addSubject("Computer Science [cs]/Document & Text Processing");
        biblio.setKeyword(
                "Categories and Subject Descriptors H.3.7 [Digital Libraries] Keywords metadata extraction, CRF");
        biblio.setKeywords(
                new ArrayList<>(
                        Arrays.asList(new Keyword("metadata extraction"), new Keyword(" "), new Keyword("CRF"))));
        biblio.setURI("https://hal.inria.fr/inria-00493437");
        biblio.setURL("https://hal.inria.fr/inria-00493437/document");
        biblio.setAbstract("GROBID extracts bibliographical data from the PDF of scholarly articles.");
        biblio.setReference(
                "The GROBID Collaboration. GROBID: combining automatic bibliographic data recognition "
                        + "and term extraction. Technical Report RR-7214, INRIA, Nancy, France, September 2009.");

        biblio.setCoordinates(Arrays.asList(BoundingBox.fromPointAndDimensions(9, 70, 500, 360, 22)));
        biblio.setLayoutTokensForLabel(
                tokens(9, 70, 500, "The", "GROBID", "Collaboration"),
                TaggingLabels.CITATION_COLLABORATION);
        biblio.setLayoutTokensForLabel(
                tokens(9, 70, 512, "GROBID", "combining", "automatic"),
                TaggingLabels.CITATION_TITLE);
        return biblio;
    }

    /**
     * Item without journal, book or report type, with authors and editors as strings, a title
     * starting with a short word and a raw date with two digits only.
     */
    private static BiblioItem itemWithAuthorsAsString() {
        BiblioItem biblio = new BiblioItem();
        biblio.addAuthor("Charles Darwin");
        biblio.addAuthor("A. R. Wallace");
        biblio.setTitle("On the tendency of species to form varieties");
        biblio.setEditors("J. D. Hooker ; C. Lyell");
        biblio.setPublicationDate("'58");
        return biblio;
    }

    // ---------- the publication date given in every way ----------

    private BiblioItem itemInBook() {
        BiblioItem biblio = new BiblioItem();
        biblio.setTitle("A chapter");
        biblio.setBookTitle("A book");
        biblio.setPublisher("A publisher");
        return biblio;
    }

    private BiblioItem itemInJournal() {
        BiblioItem biblio = new BiblioItem();
        biblio.setTitle("An article");
        biblio.setJournal("A journal");
        biblio.setVolumeBlock("7", false);
        return biblio;
    }

    private BiblioItem standaloneItem() {
        BiblioItem biblio = new BiblioItem();
        biblio.setTitle("A book");
        biblio.setPublisher("A publisher");
        return biblio;
    }

    /**
     * The ways of giving a publication date: as a normalised date with or without a year, with
     * the year, month and day fields only, and as a raw string, alone or next to the others.
     */
    private static Map<String, Consumer<BiblioItem>> dateVariants() {
        Map<String, Consumer<BiblioItem>> variants = new LinkedHashMap<>();
        variants.put("normalised date with year only, with raw date", biblio -> {
            biblio.setNormalizedPublicationDate(date(2021, -1, -1));
            biblio.setPublicationDate("2021");
        });
        variants.put("normalised date with year only, no raw date", biblio -> {
            biblio.setNormalizedPublicationDate(date(2021, -1, -1));
        });
        variants.put("normalised date with year and month, with raw date", biblio -> {
            biblio.setNormalizedPublicationDate(date(2021, 3, -1));
            biblio.setPublicationDate("March 2021");
        });
        variants.put("normalised date with year and month, no raw date", biblio -> {
            biblio.setNormalizedPublicationDate(date(2021, 11, -1));
        });
        variants.put("normalised date with year, month and day, with raw date", biblio -> {
            biblio.setNormalizedPublicationDate(date(2021, 11, 23));
            biblio.setPublicationDate("23 November 2021 & after");
        });
        variants.put("normalised date with year, month and day, no raw date", biblio -> {
            biblio.setNormalizedPublicationDate(date(2021, 3, 7));
        });
        variants.put("normalised date with a year of three digits", biblio -> {
            biblio.setNormalizedPublicationDate(date(987, 3, 7));
        });
        variants.put("normalised date with year and day but no month", biblio -> {
            biblio.setNormalizedPublicationDate(date(2021, -1, 7));
        });
        variants.put("normalised date with empty raw date", biblio -> {
            biblio.setNormalizedPublicationDate(date(2021, 3, -1));
            biblio.setPublicationDate("");
        });
        variants.put("year field of four digits, with raw date", biblio -> {
            biblio.setNormalizedPublicationDate(new Date());
            biblio.setYear("1998");
            biblio.setPublicationDate("1998");
        });
        variants.put("year field of four digits, no raw date", biblio -> {
            biblio.setNormalizedPublicationDate(new Date());
            biblio.setYear("1998");
        });
        variants.put("year, month and day fields of one digit, no raw date", biblio -> {
            biblio.setNormalizedPublicationDate(new Date());
            biblio.setYear("5");
            biblio.setMonth("3");
            biblio.setDay("7");
        });
        variants.put("year, month and day fields of two digits, with raw date", biblio -> {
            biblio.setNormalizedPublicationDate(new Date());
            biblio.setYear("98");
            biblio.setMonth("11");
            biblio.setDay("23");
            biblio.setPublicationDate("23.11.98");
        });
        variants.put("year field of three digits and month field, with raw date", biblio -> {
            biblio.setNormalizedPublicationDate(new Date());
            biblio.setYear("987");
            biblio.setMonth("3");
            biblio.setPublicationDate("March 987");
        });
        variants.put("year and day fields but no month field, no raw date", biblio -> {
            biblio.setNormalizedPublicationDate(new Date());
            biblio.setYear("1998");
            biblio.setDay("7");
        });
        variants.put("normalised date with month only, with raw date", biblio -> {
            biblio.setNormalizedPublicationDate(date(-1, 3, -1));
            biblio.setPublicationDate("March");
        });
        variants.put("raw date only", biblio -> {
            biblio.setPublicationDate("Spring 2021 <in press>");
        });
        variants.put("no date", biblio -> {
        });
        return variants;
    }

    private static String dates(Supplier<BiblioItem> itemSupplier, int indent) {
        Map<String, BiblioItem> items = new LinkedHashMap<>();
        for (Map.Entry<String, Consumer<BiblioItem>> variant : dateVariants().entrySet()) {
            BiblioItem biblio = itemSupplier.get();
            variant.getValue().accept(biblio);
            items.put(variant.getKey(), biblio);
        }
        return listBibl(items, indent, defaultConfig());
    }

    // ---------- edge cases ----------

    private static Map<String, BiblioItem> edgeCases() {
        Map<String, BiblioItem> items = new LinkedHashMap<>();

        items.put("empty item", new BiblioItem());

        BiblioItem seriesOnly = new BiblioItem();
        seriesOnly.setSerieTitle("Lecture Notes in Computer Science");
        seriesOnly.setEditors("A. Editor ; B. Editor");
        seriesOnly.setLayoutTokensForLabel(tokens(1, 30, 40, "Lecture", "Notes"), TaggingLabels.CITATION_SERIES);
        items.put("series without title, editors as a string, no imprint", seriesOnly);

        BiblioItem journalWithEditors = new BiblioItem();
        journalWithEditors.setTitle("An article");
        journalWithEditors.setJournal("A journal");
        journalWithEditors.setFullEditors(
                new ArrayList<>(Arrays.asList(person("Ann", "E.", "Editor"), person(null, null, "Reviewer"))));
        journalWithEditors.setISSN("1234-5678");
        journalWithEditors.setISSNe("1234-5678");
        journalWithEditors.setPageRange("e0123456");
        items.put("journal with editors as persons, same ISSN twice, a single page", journalWithEditors);

        BiblioItem journalWithIssueOnly = new BiblioItem();
        journalWithIssueOnly.setTitle("An article");
        journalWithIssueOnly.setJournal("A journal");
        journalWithIssueOnly.setEditors(";");
        journalWithIssueOnly.setIssue("Suppl. 2");
        journalWithIssueOnly.setISSNe("8765-4321");
        items.put("journal with issue only, electronic ISSN only, editors string without name", journalWithIssueOnly);

        BiblioItem journalWithoutImprint = new BiblioItem();
        journalWithoutImprint.setTitle("An article");
        journalWithoutImprint.setJournal("A journal");
        journalWithoutImprint.setLocation("Paris");
        items.put("journal without imprint", journalWithoutImprint);

        BiblioItem bookOnly = new BiblioItem();
        bookOnly.setBookTitle("A book without chapter title");
        bookOnly.setFullAuthors(new ArrayList<>(Arrays.asList(person("Ann", null, "Author"))));
        items.put("book title only, no imprint", bookOnly);

        BiblioItem bookWithEvent = new BiblioItem();
        bookWithEvent.setTitle("A workshop paper");
        bookWithEvent.setBookTitle("Workshop on Document Engineering");
        bookWithEvent.setEvent("DocEng 2019");
        bookWithEvent.setLocation("Berlin <Germany>");
        bookWithEvent.setEditors(";");
        bookWithEvent.setPageRange("S12");
        items.put("book with event and location, editors string without name, a single page", bookWithEvent);

        BiblioItem bookWithTownOnly = new BiblioItem();
        bookWithTownOnly.setTitle("A workshop paper");
        bookWithTownOnly.setBookTitle("Workshop on Document Engineering");
        bookWithTownOnly.setTown("Berlin");
        bookWithTownOnly.setVolumeBlock("3", false);
        items.put("book with town only", bookWithTownOnly);

        BiblioItem proceedingsWithLocation = new BiblioItem();
        proceedingsWithLocation.setTitle("A conference paper");
        proceedingsWithLocation.setBookTitle("Proceedings of the Symposium on Document Engineering");
        proceedingsWithLocation.setLocation("Berlin, Germany");
        proceedingsWithLocation.setEditors("A. Editor");
        items.put("proceedings with location only, one editor as a string", proceedingsWithLocation);

        BiblioItem proceedingsWithTownAndCountry = new BiblioItem();
        proceedingsWithTownAndCountry.setTitle("A conference paper");
        proceedingsWithTownAndCountry.setBookTitle("Proc. Symposium on Document Engineering");
        proceedingsWithTownAndCountry.setTown("Berlin");
        proceedingsWithTownAndCountry.setCountry("Germany");
        proceedingsWithTownAndCountry.setLocation("Berlin, Germany");
        items.put("proceedings with town and country", proceedingsWithTownAndCountry);

        BiblioItem proceedingsWithoutPlace = new BiblioItem();
        proceedingsWithoutPlace.setTitle("A conference paper");
        proceedingsWithoutPlace.setBookTitle("Proceedings of the Symposium on Document Engineering");
        proceedingsWithoutPlace.setPublicationDate("2019");
        items.put("proceedings without place", proceedingsWithoutPlace);

        BiblioItem standaloneWithSinglePage = new BiblioItem();
        standaloneWithSinglePage.setTitle("A standalone item");
        standaloneWithSinglePage.setEditors(";");
        standaloneWithSinglePage.setPageRange("xii+250");
        standaloneWithSinglePage.setKeyword("Categories and Subject Descriptors H.3.7 [Digital Libraries]");
        standaloneWithSinglePage.setURL("https://example.org/not-hal");
        standaloneWithSinglePage.setAbstract("");
        standaloneWithSinglePage.setLayoutTokensForLabel(
                tokens(2, 30, 40, "A", "standalone", "item"),
                TaggingLabels.CITATION_BOOKTITLE);
        items.put(
                "standalone item with editors string without name, a single page, subject descriptors only",
                standaloneWithSinglePage);

        BiblioItem standaloneWithLocationOnly = new BiblioItem();
        standaloneWithLocationOnly.setTitle("A standalone item");
        standaloneWithLocationOnly.setEditors("A. Editor");
        standaloneWithLocationOnly.setLocation("Paris");
        standaloneWithLocationOnly.setURL("http://hal.science/hal-01234567/document");
        items.put("standalone item with location only, one editor as a string", standaloneWithLocationOnly);

        BiblioItem authorsWithCollaboration = new BiblioItem();
        authorsWithCollaboration.setTitle("A standalone item");
        Person corresponding = person("Ann", null, "Author");
        corresponding.setEmail("ann.author@example.org");
        Person withAffiliation = person("Bob", null, "Writer");
        Affiliation affiliation = new Affiliation();
        affiliation.setKey("org7");
        affiliation.setAffiliationString("Some University");
        withAffiliation.setAffiliations(Arrays.asList(affiliation));
        authorsWithCollaboration.setFullAuthors(
                new ArrayList<>(Arrays.asList(corresponding, withAffiliation, person("C", null, "D"), new Person())));
        authorsWithCollaboration.setCollaboration("The <Big> Collaboration");
        items.put("authors next to a collaboration, skipped authors, empty affiliation", authorsWithCollaboration);

        return items;
    }

    // ---------- English titles ----------

    private static Map<String, BiblioItem> englishTitles() {
        String frenchTitle = "Méthodes d'apprentissage automatique pour l'extraction des métadonnées"
                + " bibliographiques des documents scientifiques";
        String englishTitle = "Machine learning methods for the extraction of bibliographical metadata"
                + " from scholarly documents";
        String germanTitle = "Maschinelle Lernverfahren zur Extraktion bibliographischer Metadaten"
                + " aus wissenschaftlichen Dokumenten";

        Map<String, BiblioItem> items = new LinkedHashMap<>();

        BiblioItem inJournal = new BiblioItem();
        inJournal.setLanguage("fr");
        inJournal.setTitle(frenchTitle);
        inJournal.setEnglishTitle(englishTitle);
        inJournal.setJournal("Document numérique");
        items.put("article in a journal with an English title", inJournal);

        BiblioItem standalone = new BiblioItem();
        standalone.setLanguage("fr");
        standalone.setTitle(frenchTitle);
        standalone.setEnglishTitle(englishTitle);
        items.put("standalone item with an English title", standalone);

        BiblioItem notEnglish = new BiblioItem();
        notEnglish.setLanguage("fr");
        notEnglish.setTitle(frenchTitle);
        notEnglish.setEnglishTitle(germanTitle);
        items.put("standalone item with an English title that is not in English", notEnglish);

        return items;
    }

    // ---------- helpers ----------

    private static GrobidAnalysisConfig defaultConfig() {
        return GrobidAnalysisConfig.defaultInstance();
    }

    private static GrobidAnalysisConfig rawAndCoordinatesConfig() {
        return GrobidAnalysisConfig.builder()
                .includeRawCitations(true)
                .includeRawAffiliations(true)
                .generateTeiCoordinates(Arrays.asList("biblStruct", "title", "persName", "affiliation"))
                .build();
    }

    /**
     * Serialise each item with its rank as identifier and wrap them in a {@code listBibl}, each
     * one preceded by a comment with its name.
     */
    private static String listBibl(Map<String, BiblioItem> items, int indent, GrobidAnalysisConfig config) {
        StringBuilder tei = new StringBuilder("<listBibl>\n");
        int rank = 0;
        for (Map.Entry<String, BiblioItem> item : items.entrySet()) {
            tei.append("<!-- ").append(item.getKey()).append(" -->\n");
            tei.append(item.getValue().toTEI(rank, indent, config));
            rank++;
        }
        tei.append("</listBibl>\n");
        return tei.toString();
    }

    private static Person person(String firstName, String middleName, String lastName) {
        Person person = new Person();
        person.setFirstName(firstName);
        person.setMiddleName(middleName);
        person.setLastName(lastName);
        return person;
    }

    /** A normalised date; -1 leaves a part unset. */
    private static Date date(int year, int month, int day) {
        Date date = new Date();
        if (year != -1) {
            date.setYear(year);
        }
        if (month != -1) {
            date.setMonth(month);
        }
        if (day != -1) {
            date.setDay(day);
        }
        return date;
    }

    /**
     * Build tokens on the same line of the given page, each 40 wide and 10 high, with a gap
     * of 10 between them, starting at the given position.
     */
    private static List<LayoutToken> tokens(int page, double x, double y, String... words) {
        List<LayoutToken> tokens = new ArrayList<>();
        double currentX = x;
        for (String word : words) {
            LayoutToken token = new LayoutToken(word);
            token.setPage(page);
            token.setX(currentX);
            token.setY(y);
            token.setWidth(40);
            token.setHeight(10);
            tokens.add(token);
            currentX += 50;
        }
        return tokens;
    }

    /**
     * Compare a serialisation with the content of a golden file, character for character.
     *
     * @param fileName name of the file in the golden folder
     * @param call the call that produced the serialisation, for the failure message
     * @param actual the serialisation
     */
    private static void assertGolden(String fileName, String call, String actual) throws IOException {
        String expected = readGolden(fileName);
        if (!expected.equals(actual)) {
            throw new ComparisonFailure(describeDifference(fileName, call, expected, actual), expected, actual);
        }
    }

    private static String readGolden(String fileName) throws IOException {
        String resource = GOLDEN_FOLDER + fileName;
        try (InputStream is = BiblioItemToTEIGoldenTest.class.getResourceAsStream(resource)) {
            if (is == null) {
                throw new AssertionError("Golden file not found: src/test/resources/org/grobid/core/data/" + resource);
            }
            ByteArrayOutputStream content = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = is.read(buffer)) != -1) {
                content.write(buffer, 0, read);
            }
            return new String(content.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    /** Point at the first line that differs, with tabulations made visible. */
    private static String describeDifference(String fileName, String call, String expected, String actual) {
        String[] expectedLines = expected.split("\n", -1);
        String[] actualLines = actual.split("\n", -1);
        int line = 0;
        while (line < expectedLines.length && line < actualLines.length
                && expectedLines[line].equals(actualLines[line])) {
            line++;
        }
        String expectedLine = line < expectedLines.length ? visible(expectedLines[line]) : "<no more line>";
        String actualLine = line < actualLines.length ? visible(actualLines[line]) : "<no more line>";
        return call
                + " differs from src/test/resources/org/grobid/core/data/"
                + GOLDEN_FOLDER
                + fileName
                + ", first at line "
                + (line + 1)
                + ".\n  golden: "
                + expectedLine
                + "\n  actual: "
                + actualLine
                + "\nThe golden files pin the current serialisation: if this change of the output is"
                + " intended, update the file by hand, otherwise fix the code.\n";
    }

    private static String visible(String line) {
        return line.replace("\t", "→").replace("\r", "␍");
    }
}
