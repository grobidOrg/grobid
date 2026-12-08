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

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.analyzers.GrobidAnalyzer;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.utilities.GrobidProperties;

/**
 * Field cleaning and post-processing helpers of {@link BiblioItem}. Nothing here needs the
 * native libraries or a model: the configuration is only loaded because creating a
 * {@link BiblioItem} reads the name of the language detector from it.
 */
public class BiblioItemCleaningTest {

    @BeforeClass
    public static void setUpClass() {
        GrobidProperties.getInstance();
    }

    // ---------- cleanKeywords ----------

    @Test
    public void cleanKeywords_nullOrEmpty_shouldBeReturnedAsIs() {
        assertThat(BiblioItem.cleanKeywords(null), is(nullValue()));
        assertThat(BiblioItem.cleanKeywords(""), is(""));
    }

    @Test
    public void cleanKeywords_noPrefix_shouldOnlyNormaliseSpaces() {
        assertThat(
                BiblioItem.cleanKeywords("  machine   learning ,\n text mining "),
                is("machine learning , text mining"));
    }

    @Test
    public void cleanKeywords_englishPrefixes_shouldBeRemovedWithTheirSeparator() {
        assertThat(BiblioItem.cleanKeywords("Keywords: text mining, PDF"), is("text mining, PDF"));
        assertThat(BiblioItem.cleanKeywords("KEYWORDS text mining, PDF"), is("text mining, PDF"));
        assertThat(BiblioItem.cleanKeywords("Keywords— text mining, PDF"), is("text mining, PDF"));
        assertThat(BiblioItem.cleanKeywords("Key words - text mining, PDF"), is("text mining, PDF"));
    }

    @Test
    public void cleanKeywords_frenchPrefixes_shouldBeRemovedWithTheirSeparator() {
        assertThat(BiblioItem.cleanKeywords("Mots clés : fouille de texte"), is("fouille de texte"));
        assertThat(BiblioItem.cleanKeywords("mots cles: fouille de texte"), is("fouille de texte"));
        assertThat(BiblioItem.cleanKeywords("Mots clefs - fouille de texte"), is("fouille de texte"));
    }

    @Test
    public void cleanKeywords_finalDot_shouldBeRemoved() {
        assertThat(BiblioItem.cleanKeywords("Keywords: text mining, PDF."), is("text mining, PDF"));
        assertThat(BiblioItem.cleanKeywords("text mining, PDF."), is("text mining, PDF"));
    }

    @Test
    public void cleanKeywords_prefixOnly_shouldGiveEmptyString() {
        assertThat(BiblioItem.cleanKeywords("Keywords"), is(""));
        assertThat(BiblioItem.cleanKeywords("Keywords:"), is(""));
    }

    @Test
    public void setKeyword_shouldStoreTheCleanedKeywords() {
        BiblioItem biblio = new BiblioItem();
        biblio.setKeyword("Keywords: text mining, PDF.");
        assertThat(biblio.getKeyword(), is("text mining, PDF"));
    }

    // ---------- segmentKeywords ----------

    @Test
    public void segmentKeywords_nullOrEmpty_shouldReturnNull() {
        assertThat(BiblioItem.segmentKeywords(null), is(nullValue()));
        assertThat(BiblioItem.segmentKeywords(""), is(nullValue()));
    }

    @Test
    public void segmentKeywords_semicolons_shouldSplitAndTypeAsAuthorKeywords() {
        List<Keyword> keywords = BiblioItem.segmentKeywords("text mining; PDF extraction ;machine learning");

        assertThat(texts(keywords), contains("text mining", "PDF extraction", "machine learning"));
        assertThat(types(keywords), contains("author", "author", "author"));
    }

    @Test
    public void segmentKeywords_commas_shouldSplit() {
        List<Keyword> keywords = BiblioItem.segmentKeywords("text mining, PDF extraction, machine learning, CRF");

        assertThat(texts(keywords), contains("text mining", "PDF extraction", "machine learning", "CRF"));
    }

    @Test
    public void segmentKeywords_semicolonsAndCommas_shouldOnlySplitOnSemicolons() {
        List<Keyword> keywords = BiblioItem.segmentKeywords("mining, text; extraction, PDF; learning, machine");

        assertThat(texts(keywords), contains("mining, text", "extraction, PDF", "learning, machine"));
    }

    @Test
    public void segmentKeywords_lineBreaks_shouldSplit() {
        List<Keyword> keywords = BiblioItem.segmentKeywords("text mining\nPDF extraction\nmachine learning");

        assertThat(texts(keywords), contains("text mining", "PDF extraction", "machine learning"));
    }

    @Test
    public void segmentKeywords_lineBreakInsideAKeyword_shouldBecomeASpace() {
        List<Keyword> keywords = BiblioItem.segmentKeywords("text\nmining; PDF   extraction; machine learning");

        assertThat(texts(keywords), contains("text mining", "PDF extraction", "machine learning"));
    }

    @Test
    public void segmentKeywords_bulletInsideASegment_shouldSplitFurther() {
        List<Keyword> keywords = BiblioItem.segmentKeywords("text mining • PDF extraction; machine learning; CRF");

        assertThat(texts(keywords), contains("text mining", "PDF extraction", "machine learning", "CRF"));
        assertThat(types(keywords), contains("author", "author", "author", "author"));
    }

    @Test
    public void segmentKeywords_subjectDescriptors_shouldBeTypedSubjectHeaders() {
        List<Keyword> keywords = BiblioItem.segmentKeywords("Categories and Subject Descriptors H.3.3; I.2.7; I.7.5");

        assertThat(texts(keywords), contains("H.3.3", "I.2.7", "I.7.5"));
        assertThat(types(keywords), contains("subject-headers", "subject-headers", "subject-headers"));
    }

    @Test
    public void segmentKeywords_pacsNumbers_shouldBeTypedPacs() {
        List<Keyword> keywords = BiblioItem.segmentKeywords("PACS Numbers: 05.45.Xt, 89.75.Hc, 87.19.lj");

        assertThat(texts(keywords), contains("05.45.Xt", "89.75.Hc", "87.19.lj"));
        assertThat(types(keywords), contains("pacs", "pacs", "pacs"));
    }

    @Test
    public void segmentKeywords_pacsWithoutNumbersWord_shouldBeTypedPacs() {
        List<Keyword> keywords = BiblioItem.segmentKeywords("PACS 05.45.Xt; 89.75.Hc; 87.19.lj");

        assertThat(texts(keywords), contains("05.45.Xt", "89.75.Hc", "87.19.lj"));
        assertThat(types(keywords), contains("pacs", "pacs", "pacs"));
    }

    // ---------- cleanTitles ----------

    @Test
    public void cleanTitles_trailingPunctuation_shouldBeRemovedFromTitleAndBookTitle() {
        BiblioItem biblio = new BiblioItem();
        biblio.setTitle("Computations in finite-dimensional Lie algebras.");
        biblio.setBookTitle("Handbook of Computational Algebra, ");

        BiblioItem.cleanTitles(biblio);

        assertThat(biblio.getTitle(), is("Computations in finite-dimensional Lie algebras"));
        assertThat(biblio.getBookTitle(), is("Handbook of Computational Algebra"));
    }

    @Test
    public void cleanTitles_footnoteMarkerExtractedAsY_shouldBeRemovedFromTitle() {
        BiblioItem biblio = new BiblioItem();
        biblio.setTitle("Computations in finite-dimensional Lie algebras y");

        BiblioItem.cleanTitles(biblio);

        assertThat(biblio.getTitle(), is("Computations in finite-dimensional Lie algebras"));
    }

    @Test
    public void cleanTitles_cleanTitles_shouldBeKept() {
        BiblioItem biblio = new BiblioItem();
        biblio.setTitle("The theory of everything");
        biblio.setBookTitle("Proceedings of the 10th Workshop on Everything");

        BiblioItem.cleanTitles(biblio);

        assertThat(biblio.getTitle(), is("The theory of everything"));
        assertThat(biblio.getBookTitle(), is("Proceedings of the 10th Workshop on Everything"));
    }

    @Test
    public void cleanTitles_trailingStopword_shouldBeKept() {
        // titles are cleaned without the stopword filter that is applied to affiliations
        BiblioItem biblio = new BiblioItem();
        biblio.setTitle("What dreams are made of");

        BiblioItem.cleanTitles(biblio);

        assertThat(biblio.getTitle(), is("What dreams are made of"));
    }

    @Test
    public void cleanTitles_noTitles_shouldStayNull() {
        BiblioItem biblio = new BiblioItem();

        BiblioItem.cleanTitles(biblio);

        assertThat(biblio.getTitle(), is(nullValue()));
        assertThat(biblio.getBookTitle(), is(nullValue()));
    }

    // ---------- cleanAbstract ----------

    @Test
    public void cleanAbstract_nullOrEmpty_shouldBeReturnedAsIs() {
        BiblioItem biblio = new BiblioItem();

        assertThat(biblio.cleanAbstract(null), is(nullValue()));
        assertThat(biblio.cleanAbstract(""), is(""));
        assertThat(biblio.getAbstractHeader(), is(nullValue()));
    }

    @Test
    public void cleanAbstract_noPrefix_shouldNormaliseSpacesAndParentheses() {
        BiblioItem biblio = new BiblioItem();

        assertThat(
                biblio.cleanAbstract("  We present  a tool ( GROBID )\nfor extracting metadata. "),
                is("We present a tool (GROBID) for extracting metadata."));
        assertThat(biblio.getAbstractHeader(), is(nullValue()));
    }

    @Test
    public void cleanAbstract_prefixOnly_shouldGiveEmptyStringAndKeepTheHeader() {
        BiblioItem biblio = new BiblioItem();

        assertThat(biblio.cleanAbstract("Abstract"), is(""));
        assertThat(biblio.getAbstractHeader(), is("abstract"));

        assertThat(biblio.cleanAbstract("SUMMARY"), is(""));
        assertThat(biblio.getAbstractHeader(), is("summary"));

        assertThat(biblio.cleanAbstract("A B S T R A C T"), is(""));
        assertThat(biblio.getAbstractHeader(), is("a b s t r a c t"));
    }

    @Test
    public void cleanAbstract_prefixFollowedByPunctuation_shouldRemoveBoth() {
        BiblioItem biblio = new BiblioItem();

        assertThat(biblio.cleanAbstract("Abstract: We present a tool."), is("We present a tool."));
        assertThat(biblio.getAbstractHeader(), is("abstract"));

        assertThat(biblio.cleanAbstract("Summary. We present a tool."), is("We present a tool."));
        assertThat(biblio.getAbstractHeader(), is("summary"));

        assertThat(biblio.cleanAbstract("Résumé: Nous présentons un outil."), is("Nous présentons un outil."));
        assertThat(biblio.getAbstractHeader(), is("résumé"));

        assertThat(biblio.cleanAbstract("Abrégé. Nous présentons un outil."), is("Nous présentons un outil."));
        assertThat(biblio.getAbstractHeader(), is("abrégé"));
    }

    @Test
    public void cleanAbstract_prefixAndPunctuationOnly_shouldGiveEmptyString() {
        BiblioItem biblio = new BiblioItem();

        assertThat(biblio.cleanAbstract("Abstract:"), is(""));
        assertThat(biblio.getAbstractHeader(), is("abstract"));
    }

    @Test
    public void cleanAbstract_spacedPrefixFollowedByPunctuation_shouldRemoveBoth() {
        BiblioItem biblio = new BiblioItem();

        assertThat(biblio.cleanAbstract("A B S T R A C T: We present a tool."), is("We present a tool."));
        assertThat(biblio.getAbstractHeader(), is("a b s t r a c t"));
    }

    @Test
    public void setAbstract_shouldStoreTheCleanedAbstract() {
        BiblioItem biblio = new BiblioItem();

        biblio.setAbstract("Abstract: We present   a tool ( GROBID ).");

        assertThat(biblio.getAbstract(), is("We present a tool (GROBID)."));
        assertThat(biblio.getAbstractHeader(), is("abstract"));
    }

    // ---------- cleanAbstractLayoutTokens ----------

    @Test
    public void cleanAbstractLayoutTokens_nullOrEmpty_shouldBeReturnedAsIs() {
        List<LayoutToken> noTokens = new ArrayList<>();

        assertThat(BiblioItem.cleanAbstractLayoutTokens(null), is(nullValue()));
        assertThat(BiblioItem.cleanAbstractLayoutTokens(noTokens), is(sameInstance(noTokens)));
    }

    @Test
    public void cleanAbstractLayoutTokens_noPrefix_shouldKeepAllTokens() {
        List<LayoutToken> tokens = tokenize("We present a tool.");

        List<LayoutToken> cleaned = BiblioItem.cleanAbstractLayoutTokens(tokens);

        assertThat(text(cleaned), is("We present a tool."));
        assertThat(cleaned, hasSize(tokens.size()));
    }

    @Test
    public void cleanAbstractLayoutTokens_prefixPunctuationAndSpaces_shouldBeSkipped() {
        assertThat(
                text(BiblioItem.cleanAbstractLayoutTokens(tokenize("Abstract: We present a tool."))),
                is("We present a tool."));
        assertThat(
                text(BiblioItem.cleanAbstractLayoutTokens(tokenize("ABSTRACT\nWe present a tool."))),
                is("We present a tool."));
        assertThat(
                text(BiblioItem.cleanAbstractLayoutTokens(tokenize("Summary. - We present a tool."))),
                is("We present a tool."));
        assertThat(
                text(BiblioItem.cleanAbstractLayoutTokens(tokenize("Résumé : Nous présentons un outil."))),
                is("Nous présentons un outil."));
    }

    @Test
    public void cleanAbstractLayoutTokens_prefixWordInsideTheText_shouldBeKept() {
        List<LayoutToken> tokens = tokenize("This abstract has no summary.");

        assertThat(text(BiblioItem.cleanAbstractLayoutTokens(tokens)), is("This abstract has no summary."));
    }

    @Test
    public void cleanAbstractLayoutTokens_onlyPrefix_shouldGiveNoToken() {
        assertThat(BiblioItem.cleanAbstractLayoutTokens(tokenize("Abstract:")), is(empty()));
    }

    @Test
    public void cleanAbstractLayoutTokens_shouldReturnTheOriginalTokenInstances() {
        List<LayoutToken> tokens = tokenize("Abstract: Tool");

        List<LayoutToken> cleaned = BiblioItem.cleanAbstractLayoutTokens(tokens);

        assertThat(cleaned, hasSize(1));
        assertThat(cleaned.get(0), is(sameInstance(tokens.get(tokens.size() - 1))));
    }

    // ---------- postProcessVolumeBlock ----------

    @Test
    public void postProcessVolumeBlock_nullOrEmpty_shouldBeReturnedAsIs() {
        BiblioItem biblio = new BiblioItem();
        assertThat(biblio.postProcessVolumeBlock(), is(nullValue()));

        biblio.setVolumeBlock("", false);
        assertThat(biblio.postProcessVolumeBlock(), is(""));
        assertThat(biblio.getIssue(), is(nullValue()));
    }

    @Test
    public void postProcessVolumeBlock_noDigit_shouldReturnTheBlock() {
        BiblioItem biblio = new BiblioItem();
        biblio.setVolumeBlock("Supplement", false);

        assertThat(biblio.postProcessVolumeBlock(), is("Supplement"));
        assertThat(biblio.getIssue(), is(nullValue()));
    }

    @Test
    public void postProcessVolumeBlock_numberOnly_shouldReturnTheVolume() {
        BiblioItem biblio = new BiblioItem();
        biblio.setVolumeBlock("12", false);

        assertThat(biblio.postProcessVolumeBlock(), is("12"));
        assertThat(biblio.getIssue(), is(nullValue()));
    }

    @Test
    public void postProcessVolumeBlock_textBeforeTheNumber_shouldBeDropped() {
        BiblioItem biblio = new BiblioItem();
        biblio.setVolumeBlock("Vol. 12", false);

        assertThat(biblio.postProcessVolumeBlock(), is("12"));
        assertThat(biblio.getIssue(), is(nullValue()));
    }

    @Test
    public void postProcessVolumeBlock_textAfterTheNumber_shouldBeDropped() {
        BiblioItem biblio = new BiblioItem();
        biblio.setVolumeBlock("12 suppl.", false);

        assertThat(biblio.postProcessVolumeBlock(), is("12"));
        assertThat(biblio.getIssue(), is(nullValue()));
    }

    @Test
    public void postProcessVolumeBlock_issueInParentheses_shouldSetTheIssue() {
        BiblioItem biblio = new BiblioItem();
        biblio.setVolumeBlock("12(3)", false);

        assertThat(biblio.postProcessVolumeBlock(), is("12"));
        assertThat(biblio.getIssue(), is("3"));
    }

    @Test
    public void postProcessVolumeBlock_issueAtTheEnd_shouldSetTheIssue() {
        BiblioItem biblio = new BiblioItem();
        biblio.setVolumeBlock("Vol.  12,  No. 34", false);

        assertThat(biblio.postProcessVolumeBlock(), is("12"));
        assertThat(biblio.getIssue(), is("34"));
    }

    @Test
    public void postProcessVolumeBlock_thirdNumber_shouldBeIgnored() {
        BiblioItem biblio = new BiblioItem();
        biblio.setVolumeBlock("Vol. 12, No. 34, 2001", false);

        assertThat(biblio.postProcessVolumeBlock(), is("12"));
        assertThat(biblio.getIssue(), is("34"));
    }

    @Test
    public void setVolumeBlock_withPostProcessing_shouldStoreTheVolumeOnly() {
        BiblioItem biblio = new BiblioItem();

        biblio.setVolumeBlock("Vol. 12 (3)", true);

        assertThat(biblio.getVolumeBlock(), is("12"));
        assertThat(biblio.getIssue(), is("3"));
    }

    @Test
    public void setVolumeBlock_withoutPostProcessing_shouldOnlyNormaliseSpaces() {
        BiblioItem biblio = new BiblioItem();

        biblio.setVolumeBlock(" Vol.  12 (3) ", false);

        assertThat(biblio.getVolumeBlock(), is("Vol. 12 (3)"));
        assertThat(biblio.getIssue(), is(nullValue()));
    }

    // ---------- cleanISBNString ----------

    @Test
    public void cleanISBNString_shouldRemoveHyphensSpacesAndApostrophes() {
        assertThat(BiblioItem.cleanISBNString("978-3-16-148410-0"), is("9783161484100"));
        assertThat(BiblioItem.cleanISBNString(" 0 306 40615 2 "), is("0306406152"));
        assertThat(BiblioItem.cleanISBNString("'1234-5678'"), is("12345678"));
        assertThat(BiblioItem.cleanISBNString("080442957X"), is("080442957X"));
        assertThat(BiblioItem.cleanISBNString(""), is(""));
    }

    @Test
    public void setISBN13_shouldStoreTheCleanedNumber() {
        BiblioItem biblio = new BiblioItem();

        biblio.setISBN13("978-3-16-148410-0");

        assertThat(biblio.getISBN13(), is("9783161484100"));
    }

    // ---------- getPageRange ----------

    @Test
    public void getPageRange_nothingSet_shouldReturnNull() {
        assertThat(new BiblioItem().getPageRange(), is(nullValue()));
    }

    @Test
    public void getPageRange_pageRangeSet_shouldReturnIt() {
        BiblioItem biblio = new BiblioItem();
        biblio.setPageRange(" 12--34 ");
        biblio.setBeginPage(1);
        biblio.setEndPage(2);

        assertThat(biblio.getPageRange(), is("12--34"));
    }

    @Test
    public void getPageRange_beginAndEndPagesOnly_shouldBuildTheRange() {
        BiblioItem biblio = new BiblioItem();
        biblio.setBeginPage(12);
        biblio.setEndPage(34);

        assertThat(biblio.getPageRange(), is("12--34"));
    }

    @Test
    public void getPageRange_onlyOneOfBeginAndEndPages_shouldReturnNull() {
        BiblioItem onlyBegin = new BiblioItem();
        onlyBegin.setBeginPage(12);
        assertThat(onlyBegin.getPageRange(), is(nullValue()));

        BiblioItem onlyEnd = new BiblioItem();
        onlyEnd.setEndPage(34);
        assertThat(onlyEnd.getPageRange(), is(nullValue()));
    }

    // ---------- postProcessPages ----------

    @Test
    public void postProcessPages_noPageRange_shouldStayNull() {
        BiblioItem biblio = new BiblioItem();

        biblio.postProcessPages();

        assertThat(biblio.getPageRange(), is(nullValue()));
    }

    @Test
    public void postProcessPages_noDigit_shouldBeKept() {
        assertThat(postProcessedPages("xiv"), is("xiv"));
    }

    @Test
    public void postProcessPages_singlePage_shouldBeKept() {
        assertThat(postProcessedPages("123"), is("123"));
        assertThat(postProcessedPages("L74"), is("L74"));
    }

    @Test
    public void postProcessPages_fullRange_shouldBeNormalisedWithDoubleHyphen() {
        assertThat(postProcessedPages("123-145"), is("123--145"));
        assertThat(postProcessedPages("123–145"), is("123--145"));
        assertThat(postProcessedPages("123 - 145"), is("123--145"));
        assertThat(postProcessedPages("123--145"), is("123--145"));
    }

    @Test
    public void postProcessPages_textAroundTheRange_shouldBeDropped() {
        assertThat(postProcessedPages("pp. 123-145."), is("123--145"));
    }

    @Test
    public void postProcessPages_letterPrefixesAndSuffixes_shouldBeKept() {
        assertThat(postProcessedPages("L74-L78"), is("L74--L78"));
        assertThat(postProcessedPages("e123-e130"), is("e123--e130"));
        assertThat(postProcessedPages("143D-150D"), is("143D--150D"));
    }

    @Test
    public void postProcessPages_abbreviatedEndPage_shouldBeCompletedFromTheStartPage() {
        // the example given in the method: 433–8 -> 433--438
        assertThat(postProcessedPages("433–8"), is("433--438"));
        assertThat(postProcessedPages("1234-45"), is("1234--1245"));
        assertThat(postProcessedPages("1234-56"), is("1234--1256"));
        assertThat(postProcessedPages("1234-567"), is("1234--1567"));
    }

    // ---------- checkIdentifier ----------

    @Test
    public void checkIdentifier_noPubnum_shouldDoNothing() {
        BiblioItem biblio = new BiblioItem();

        biblio.checkIdentifier();

        assertThat(biblio.getPubnum(), is(nullValue()));
        assertThat(biblio.getDOI(), is(nullValue()));
    }

    @Test
    public void checkIdentifier_doi_shouldMoveToDOI() {
        BiblioItem biblio = new BiblioItem();
        biblio.setPubnum("10.1093/nar/gkaa1100");

        biblio.checkIdentifier();

        assertThat(biblio.getDOI(), is("10.1093/nar/gkaa1100"));
        assertThat(biblio.getPubnum(), is(nullValue()));
    }

    @Test
    public void checkIdentifier_doiWithPrefix_shouldMoveToDOIWithoutPrefix() {
        BiblioItem biblio = new BiblioItem();
        biblio.setPubnum("doi: 10.1093/nar/gkaa1100");

        biblio.checkIdentifier();

        assertThat(biblio.getDOI(), is("10.1093/nar/gkaa1100"));
        assertThat(biblio.getPubnum(), is(nullValue()));
    }

    @Test
    public void checkIdentifier_doiBrokenBySpaces_shouldMoveToDOIWithoutSpaces() {
        BiblioItem biblio = new BiblioItem();
        biblio.setPubnum("10.1093 / nar / gkaa1100");

        biblio.checkIdentifier();

        assertThat(biblio.getDOI(), is("10.1093/nar/gkaa1100"));
        assertThat(biblio.getPubnum(), is(nullValue()));
    }

    @Test
    public void checkIdentifier_doiAlreadySet_shouldKeepBoth() {
        BiblioItem biblio = new BiblioItem();
        biblio.setDOI("10.1000/first");
        biblio.setPubnum("10.1093/nar/gkaa1100");

        biblio.checkIdentifier();

        assertThat(biblio.getDOI(), is("10.1000/first"));
        assertThat(biblio.getPubnum(), is("10.1093/nar/gkaa1100"));
    }

    @Test
    public void checkIdentifier_arXiv_shouldMoveToArXivId() {
        BiblioItem newStyle = new BiblioItem();
        newStyle.setPubnum("arXiv: 1802.01021v2");
        newStyle.checkIdentifier();
        assertThat(newStyle.getArXivId(), is("arXiv:1802.01021v2"));
        assertThat(newStyle.getPubnum(), is(nullValue()));

        BiblioItem oldStyle = new BiblioItem();
        oldStyle.setPubnum("arXiv:hep-th/0703168");
        oldStyle.checkIdentifier();
        assertThat(oldStyle.getArXivId(), is("arXiv:hep-th/0703168"));
        assertThat(oldStyle.getPubnum(), is(nullValue()));
    }

    @Test
    public void checkIdentifier_pmid_shouldMoveDigitsToPMID() {
        BiblioItem biblio = new BiblioItem();
        biblio.setPubnum("PMID: 12345678");

        biblio.checkIdentifier();

        assertThat(biblio.getPMID(), is("12345678"));
        assertThat(biblio.getPMCID(), is(nullValue()));
        assertThat(biblio.getPubnum(), is(nullValue()));
    }

    @Test
    public void checkIdentifier_pmcid_shouldMoveToPMCIDWithPrefix() {
        BiblioItem biblio = new BiblioItem();
        biblio.setPubnum("PMC1234567");
        biblio.checkIdentifier();
        assertThat(biblio.getPMCID(), is("PMC1234567"));
        assertThat(biblio.getPMID(), is(nullValue()));
        assertThat(biblio.getPubnum(), is(nullValue()));

        BiblioItem labelled = new BiblioItem();
        labelled.setPubnum("PMCID: PMC1234567");
        labelled.checkIdentifier();
        assertThat(labelled.getPMCID(), is("PMC1234567"));
        assertThat(labelled.getPubnum(), is(nullValue()));
    }

    @Test
    public void checkIdentifier_issn_shouldMoveToISSN() {
        BiblioItem biblio = new BiblioItem();
        biblio.setPubnum("ISSN 1234-5678");

        biblio.checkIdentifier();

        assertThat(biblio.getISSN(), is("1234-5678"));
        assertThat(biblio.getPubnum(), is(nullValue()));
    }

    @Test
    public void checkIdentifier_isbn_shouldMoveToISBN10OrISBN13DependingOnLength() {
        BiblioItem isbn13 = new BiblioItem();
        isbn13.setPubnum("ISBN 9783161484100");
        isbn13.checkIdentifier();
        assertThat(isbn13.getISBN13(), is("9783161484100"));
        assertThat(isbn13.getISBN10(), is(nullValue()));
        assertThat(isbn13.getPubnum(), is(nullValue()));

        BiblioItem isbn10 = new BiblioItem();
        isbn10.setPubnum("ISBN 0306406152");
        isbn10.checkIdentifier();
        assertThat(isbn10.getISBN10(), is("0306406152"));
        assertThat(isbn10.getISBN13(), is(nullValue()));
        assertThat(isbn10.getPubnum(), is(nullValue()));
    }

    @Test
    public void checkIdentifier_unknownIdentifier_shouldStayInPubnum() {
        BiblioItem biblio = new BiblioItem();
        biblio.setPubnum("Technical Report TR-42");

        biblio.checkIdentifier();

        assertThat(biblio.getPubnum(), is("Technical Report TR-42"));
        assertThat(biblio.getDOI(), is(nullValue()));
        assertThat(biblio.getArXivId(), is(nullValue()));
        assertThat(biblio.getPMID(), is(nullValue()));
        assertThat(biblio.getPMCID(), is(nullValue()));
        assertThat(biblio.getISSN(), is(nullValue()));
        assertThat(biblio.getISBN13(), is(nullValue()));
        assertThat(biblio.getISBN10(), is(nullValue()));
    }

    // ---------- attachEmails ----------

    @Test
    public void attachEmails_noEmail_shouldLeaveAuthorsUntouched() {
        Person author = person("John", "Smith");
        BiblioItem biblio = new BiblioItem();
        biblio.setFullAuthors(Arrays.asList(author));

        biblio.attachEmails();

        assertThat(author.getEmail(), is(nullValue()));
    }

    @Test
    public void attachEmails_noAuthors_shouldNotFail() {
        BiblioItem biblio = new BiblioItem();
        biblio.setEmail("john.smith@example.org");

        biblio.attachEmails();

        assertThat(biblio.getFullAuthors(), is(nullValue()));
    }

    @Test
    public void attachEmails_oneAuthorOneEmail_shouldAttachIt() {
        Person author = person("John", "Smith");
        BiblioItem biblio = new BiblioItem();
        biblio.setFullAuthors(Arrays.asList(author));
        biblio.setEmail("  somebody@example.org ");

        biblio.attachEmails();

        assertThat(author.getEmail(), is("somebody@example.org"));
    }

    @Test
    public void attachEmails_emailsJoinedByAnd_shouldAttachEachToTheClosestAuthorName() {
        Person smith = person("John", "Smith");
        Person doe = person("Jane", "Doe");
        BiblioItem biblio = new BiblioItem();
        biblio.setFullAuthors(Arrays.asList(smith, doe));
        biblio.setEmail("jane.doe@example.org and john.smith@example.org");

        biblio.attachEmails();

        assertThat(smith.getEmail(), is("john.smith@example.org"));
        assertThat(doe.getEmail(), is("jane.doe@example.org"));
    }

    @Test
    public void attachEmails_emailsSeparatedByTab_shouldAttachEachToTheClosestAuthorName() {
        Person smith = person("John", "Smith");
        Person doe = person("Jane", "Doe");
        BiblioItem biblio = new BiblioItem();
        biblio.setFullAuthors(Arrays.asList(smith, doe));
        biblio.setEmail("john.smith@example.org\tjane.doe@example.org");

        biblio.attachEmails();

        assertThat(smith.getEmail(), is("john.smith@example.org"));
        assertThat(doe.getEmail(), is("jane.doe@example.org"));
    }

    @Test
    public void attachEmails_emailFarFromAnyAuthorName_shouldNotBeAttached() {
        Person smith = person("John", "Smith");
        Person doe = person("Jane", "Doe");
        BiblioItem biblio = new BiblioItem();
        biblio.setFullAuthors(Arrays.asList(smith, doe));
        biblio.setEmail("xyzzy.plugh@example.org");

        biblio.attachEmails();

        assertThat(smith.getEmail(), is(nullValue()));
        assertThat(doe.getEmail(), is(nullValue()));
    }

    @Test
    public void attachEmails_givenList_shouldAttachToThatListOnly() {
        Person author = person("John", "Smith");
        Person editor = person("Jane", "Doe");
        BiblioItem biblio = new BiblioItem();
        biblio.setFullAuthors(Arrays.asList(author));
        biblio.setFullEditors(Arrays.asList(editor));
        biblio.setEmail("jane.doe@example.org");

        biblio.attachEmails(biblio.getFullEditors());

        assertThat(editor.getEmail(), is("jane.doe@example.org"));
        assertThat(author.getEmail(), is(nullValue()));
    }

    // ---------- helpers ----------

    private static String postProcessedPages(String pageRange) {
        BiblioItem biblio = new BiblioItem();
        biblio.setPageRange(pageRange);
        biblio.postProcessPages();
        return biblio.getPageRange();
    }

    private static Person person(String firstName, String lastName) {
        Person person = new Person();
        person.setFirstName(firstName);
        person.setLastName(lastName);
        return person;
    }

    private static List<LayoutToken> tokenize(String text) {
        return GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text);
    }

    private static String text(List<LayoutToken> tokens) {
        return tokens.stream().map(LayoutToken::getText).collect(Collectors.joining());
    }

    private static List<String> texts(List<Keyword> keywords) {
        return keywords.stream().map(Keyword::getKeyword).collect(Collectors.toList());
    }

    private static List<String> types(List<Keyword> keywords) {
        return keywords.stream().map(Keyword::getType).collect(Collectors.toList());
    }
}
