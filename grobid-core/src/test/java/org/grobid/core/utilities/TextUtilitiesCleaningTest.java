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
package org.grobid.core.utilities;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasItems;
import static org.hamcrest.Matchers.hasSize;

import java.util.ArrayList;
import java.util.List;

import org.apache.commons.lang3.tuple.Pair;
import org.junit.Test;

import org.grobid.core.analyzers.GrobidAnalyzer;
import org.grobid.core.layout.LayoutToken;

/**
 * Field cleaning and small string helpers of {@link TextUtilities} which are used by the parsers and the
 * TEI serialisation. The inputs follow what the callers pass: affiliation and title fields for
 * cleanField, reference markers for the leading/trailing character removal, funder names for the
 * stopword and acronym methods, author names for the capitalisation and the email variants.
 */
public class TextUtilitiesCleaningTest {

    /** The character sets used by the citation parser for reference markers. */
    private static final String CITATION_LEADING_CHARS = "[({.,])}: \n";
    private static final String CITATION_TRAILING_CHARS = " \n";

    /** Same value as the private Person.NAME_DELIMITERS. */
    private static final String NAME_DELIMITERS = "-.,;:/_ ";

    private static List<LayoutToken> tokenize(String text) {
        return GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text);
    }

    private static List<LayoutToken> tokens(String... texts) {
        List<LayoutToken> result = new ArrayList<>();
        for (String text : texts) {
            result.add(new LayoutToken(text));
        }
        return result;
    }

    // cleanField

    @Test
    public void cleanField_nullOrEmpty_shouldReturnNull() {
        assertThat(TextUtilities.cleanField(null, false), is(nullValue()));
        assertThat(TextUtilities.cleanField(null, true), is(nullValue()));
        assertThat(TextUtilities.cleanField("", false), is(nullValue()));
        assertThat(TextUtilities.cleanField("", true), is(nullValue()));
    }

    @Test
    public void cleanField_alreadyCleanField_shouldBeUnchanged() {
        assertThat(TextUtilities.cleanField("Department of Physics", false), is("Department of Physics"));
        assertThat(TextUtilities.cleanField("Department of Physics", true), is("Department of Physics"));
        assertThat(TextUtilities.cleanField("a", false), is("a"));
    }

    @Test
    public void cleanField_trailingPunctuation_shouldBeRemoved() {
        assertThat(TextUtilities.cleanField("Department of Physics, ", false), is("Department of Physics"));
        assertThat(TextUtilities.cleanField("Nature.", false), is("Nature"));
        assertThat(TextUtilities.cleanField("Nature:", false), is("Nature"));
        assertThat(TextUtilities.cleanField("Nature /", false), is("Nature"));
        assertThat(TextUtilities.cleanField("Nature.-_/: ,", false), is("Nature"));
    }

    @Test
    public void cleanField_trailingSemicolon_shouldBeRemoved() {
        assertThat(TextUtilities.cleanField("Nature;", false), is("Nature"));
        assertThat(TextUtilities.cleanField("Nature ;", false), is("Nature"));
    }

    /** A final semicolon closing an XML entity (3 to 6 characters after the ampersand) is not punctuation. */
    @Test
    public void cleanField_trailingXmlEntity_shouldBeKept() {
        assertThat(TextUtilities.cleanField("A &lt;", false), is("A &lt;"));
        assertThat(TextUtilities.cleanField("Smith &amp;", false), is("Smith &amp;"));
        assertThat(TextUtilities.cleanField("x &quot;", false), is("x &quot;"));
        assertThat(TextUtilities.cleanField("x &acute;", false), is("x &acute;"));
    }

    @Test
    public void cleanField_punctuationAfterTrailingXmlEntity_shouldBeRemovedButNotTheEntity() {
        assertThat(TextUtilities.cleanField("Smith &amp;.", false), is("Smith &amp;"));
        assertThat(TextUtilities.cleanField("Smith &amp;, ", false), is("Smith &amp;"));
    }

    /** Leading punctuation separated from the field by a space. */
    @Test
    public void cleanField_leadingPunctuationFollowedBySpace_shouldBeRemoved() {
        assertThat(TextUtilities.cleanField(", Nature", false), is("Nature"));
        assertThat(TextUtilities.cleanField(". - Nature", false), is("Nature"));
        assertThat(TextUtilities.cleanField(";: Nature", false), is("Nature"));
        assertThat(TextUtilities.cleanField("  Nature", false), is("Nature"));
    }

    @Test
    public void cleanField_leadingAndTrailingPunctuation_shouldBothBeRemoved() {
        assertThat(TextUtilities.cleanField(", Department of Physics, ", false), is("Department of Physics"));
        assertThat(TextUtilities.cleanField("- Nature -", false), is("Nature"));
    }

    @Test
    public void cleanField_duplicatedCommas_shouldBeCollapsed() {
        assertThat(TextUtilities.cleanField("Paris,, France", false), is("Paris, France"));
        assertThat(TextUtilities.cleanField("Paris, , France", false), is("Paris, France"));
    }

    @Test
    public void cleanField_innerPunctuation_shouldBeKept() {
        assertThat(
                TextUtilities.cleanField("Dept. of Physics, Univ. of Tokyo", false),
                is("Dept. of Physics, Univ. of Tokyo"));
        assertThat(TextUtilities.cleanField("Phys. Rev. B", false), is("Phys. Rev. B"));
    }

    @Test
    public void cleanField_fieldInParentheses_shouldRemoveParentheses() {
        assertThat(TextUtilities.cleanField("(Nature)", false), is("Nature"));
        assertThat(TextUtilities.cleanField("( Nature )", false), is("Nature"));
        assertThat(TextUtilities.cleanField("(Nature).", false), is("Nature"));
    }

    @Test
    public void cleanField_singleParenthesis_shouldBeKept() {
        assertThat(TextUtilities.cleanField("(Nature", false), is("(Nature"));
        assertThat(TextUtilities.cleanField("Nature)", false), is("Nature)"));
        assertThat(TextUtilities.cleanField("Nature (London)", false), is("Nature (London)"));
    }

    @Test
    public void cleanField_fieldInEncodedQuotes_shouldRemoveQuotes() {
        assertThat(TextUtilities.cleanField("&quot;Nature Physics&quot;", false), is("Nature Physics"));
        assertThat(TextUtilities.cleanField("&quot; Nature Physics &quot;", false), is("Nature Physics"));
    }

    @Test
    public void cleanField_trailingStopwordWithFilter_shouldBeRemoved() {
        assertThat(TextUtilities.cleanField("University of", true), is("University"));
        assertThat(TextUtilities.cleanField("Institut für Physik und", true), is("Institut für Physik"));
        assertThat(TextUtilities.cleanField("Faculté des", true), is("Faculté"));
    }

    @Test
    public void cleanField_severalTrailingStopwordsWithFilter_shouldAllBeRemoved() {
        assertThat(TextUtilities.cleanField("Journal of the", true), is("Journal"));
        assertThat(TextUtilities.cleanField("Department of Physics and of the", true), is("Department of Physics"));
    }

    /** The stopword list has multi-word entries ("de la", "de le"). */
    @Test
    public void cleanField_trailingMultiWordStopwordWithFilter_shouldBeRemoved() {
        assertThat(TextUtilities.cleanField("Université de la", true), is("Université"));
    }

    @Test
    public void cleanField_trailingStopwordWithoutFilter_shouldBeKept() {
        assertThat(TextUtilities.cleanField("University of", false), is("University of"));
        assertThat(TextUtilities.cleanField("Journal of the", false), is("Journal of the"));
    }

    /** Only whole final words are removed: no stopword inside the field, nor as the end of a longer word. */
    @Test
    public void cleanField_stopwordNotAtTheEndAsAWord_shouldBeKept() {
        assertThat(
                TextUtilities.cleanField("Journal of the Physical Society", true),
                is("Journal of the Physical Society"));
        assertThat(TextUtilities.cleanField("Rubber Band", true), is("Rubber Band"));
        assertThat(TextUtilities.cleanField("Institut Alexander", true), is("Institut Alexander"));
        assertThat(TextUtilities.cleanField("the", true), is("the"));
    }

    @Test
    public void cleanField_punctuationThenStopword_shouldCleanPunctuationFirst() {
        assertThat(TextUtilities.cleanField("Department of Physics and, ", true), is("Department of Physics"));
    }

    // punctuationProfile

    @Test
    public void punctuationProfile_nullOrEmpty_shouldReturnEmptyString() {
        assertThat(TextUtilities.punctuationProfile(null), is(""));
        assertThat(TextUtilities.punctuationProfile(""), is(""));
    }

    @Test
    public void punctuationProfile_lineWithoutPunctuation_shouldReturnEmptyString() {
        assertThat(TextUtilities.punctuationProfile("Introduction and related work"), is(""));
    }

    /** The profile is the sequence of the punctuation characters of the line, in order, without the spaces. */
    @Test
    public void punctuationProfile_referenceLine_shouldReturnPunctuationsInOrder() {
        assertThat(TextUtilities.punctuationProfile("Hello, world."), is(",."));
        assertThat(
                TextUtilities.punctuationProfile("[12] J. Smith, A. Doe (2019): Deep learning. Nature 5, 12-34."),
                is("[].,.():.,-."));
    }

    @Test
    public void punctuationProfile_quotesAndSymbols_shouldBeIncluded() {
        assertThat(TextUtilities.punctuationProfile("\"Title\" #1 @ $5 * a/b"), is("\"\"#@$*/"));
        assertThat(TextUtilities.punctuationProfile("“Title” – ‘sub’ «x»"), is("“”–‘’«»"));
        assertThat(TextUtilities.punctuationProfile("a <b> c"), is("<>"));
    }

    @Test
    public void punctuationProfile_charactersOutsideTheList_shouldBeIgnored() {
        assertThat(TextUtilities.punctuationProfile("a + b = c & d % e"), is(""));
    }

    // filterLine

    @Test
    public void filterLine_nullOrEmpty_shouldReturnTrue() {
        assertThat(TextUtilities.filterLine(null), is(true));
        assertThat(TextUtilities.filterLine(""), is(true));
    }

    @Test
    public void filterLine_imageOrPagePlaceholder_shouldReturnTrue() {
        assertThat(TextUtilities.filterLine("@IMAGE"), is(true));
        assertThat(TextUtilities.filterLine("@PAGE"), is(true));
        assertThat(TextUtilities.filterLine("@IMAGE image-1.png"), is(true));
        assertThat(TextUtilities.filterLine("some text @PAGE 12"), is(true));
    }

    @Test
    public void filterLine_regularLine_shouldReturnFalse() {
        assertThat(TextUtilities.filterLine("Deep learning for document analysis"), is(false));
        assertThat(TextUtilities.filterLine("contact@page.org"), is(false));
    }

    /** Only the empty string is filtered: a blank line is left to the caller. */
    @Test
    public void filterLine_blankLine_shouldReturnFalse() {
        assertThat(TextUtilities.filterLine(" "), is(false));
        assertThat(TextUtilities.filterLine("\n"), is(false));
    }

    // removeLeadingAndTrailingChars

    @Test
    public void removeLeadingAndTrailingChars_citationMarker_shouldRemoveBracketsAndSpaces() {
        assertThat(
                TextUtilities.removeLeadingAndTrailingChars(
                        " . (Smith, 2001). \n",
                        CITATION_LEADING_CHARS,
                        CITATION_TRAILING_CHARS),
                is("Smith, 2001)."));
        assertThat(TextUtilities.removeLeadingAndTrailingChars("[12].", "([{<,. \n", ")}]>,.: \n"), is("12"));
    }

    @Test
    public void removeLeadingAndTrailingChars_affiliationWithSameCharsOnBothSides_shouldRemoveBoth() {
        assertThat(
                TextUtilities.removeLeadingAndTrailingChars(
                        "(Department of Physics),",
                        CITATION_LEADING_CHARS,
                        CITATION_LEADING_CHARS),
                is("Department of Physics"));
    }

    /** The leading characters are only removed at the start and the trailing ones only at the end. */
    @Test
    public void removeLeadingAndTrailingChars_charsOnTheOtherSide_shouldBeKept() {
        assertThat(TextUtilities.removeLeadingAndTrailingChars("--Smith..", ".", "-"), is("--Smith.."));
        assertThat(TextUtilities.removeLeadingAndTrailingChars("--Smith..", "-", "."), is("Smith"));
    }

    @Test
    public void removeLeadingAndTrailingChars_charsInsideTheText_shouldBeKept() {
        assertThat(TextUtilities.removeLeadingAndTrailingChars("-a-b-", "-", "-"), is("a-b"));
    }

    @Test
    public void removeLeadingAndTrailingChars_onlyRemovableChars_shouldReturnEmptyString() {
        assertThat(
                TextUtilities.removeLeadingAndTrailingChars("([.,])", CITATION_LEADING_CHARS, CITATION_TRAILING_CHARS),
                is(""));
    }

    @Test
    public void removeLeadingAndTrailingChars_nothingToRemove_shouldReturnSameText() {
        assertThat(
                TextUtilities.removeLeadingAndTrailingChars("Smith", CITATION_LEADING_CHARS, CITATION_TRAILING_CHARS),
                is("Smith"));
        assertThat(TextUtilities.removeLeadingAndTrailingChars("  Smith  ", "", ""), is("  Smith  "));
    }

    @Test
    public void removeLeadingAndTrailingChars_nullOrEmptyText_shouldBeReturnedAsIs() {
        assertThat(TextUtilities.removeLeadingAndTrailingChars(null, "(", ")"), is(nullValue()));
        assertThat(TextUtilities.removeLeadingAndTrailingChars("", "(", ")"), is(""));
    }

    // removeLeadingAndTrailingCharsLayoutTokens

    @Test
    public void removeLeadingAndTrailingCharsLayoutTokens_null_shouldReturnNull() {
        assertThat(
                TextUtilities.removeLeadingAndTrailingCharsLayoutTokens(
                        null,
                        CITATION_LEADING_CHARS,
                        CITATION_TRAILING_CHARS),
                is(nullValue()));
    }

    @Test
    public void removeLeadingAndTrailingCharsLayoutTokens_emptyList_shouldReturnSameList() {
        List<LayoutToken> tokens = new ArrayList<>();

        assertThat(
                TextUtilities
                        .removeLeadingAndTrailingCharsLayoutTokens(
                                tokens,
                                CITATION_LEADING_CHARS,
                                CITATION_TRAILING_CHARS),
                is(sameInstance(tokens)));
    }

    /** Same input and same result as the String version used on the citation marker text. */
    @Test
    public void removeLeadingAndTrailingCharsLayoutTokens_citationMarker_shouldRemoveBracketsAndSpaces() {
        List<LayoutToken> tokens = tokenize(" . (Smith, 2001). \n");

        List<LayoutToken> result = TextUtilities
                .removeLeadingAndTrailingCharsLayoutTokens(tokens, CITATION_LEADING_CHARS, CITATION_TRAILING_CHARS);

        assertThat(LayoutTokensUtil.toText(result), is("Smith, 2001)."));
        assertThat(result.get(0).getText(), is("Smith"));
        assertThat(result.get(0), is(sameInstance(tokens.get(4))));
    }

    @Test
    public void removeLeadingAndTrailingCharsLayoutTokens_numericMarker_shouldKeepOnlyNumber() {
        List<LayoutToken> tokens = tokenize("[12].");

        List<LayoutToken> result = TextUtilities
                .removeLeadingAndTrailingCharsLayoutTokens(tokens, "([{<,. \n", ")}]>,.: \n");

        assertThat(result, hasSize(1));
        assertThat(result.get(0).getText(), is("12"));
    }

    /** A one character token that is not in the list stops the removal, like a longer token. */
    @Test
    public void removeLeadingAndTrailingCharsLayoutTokens_singleCharacterTokenNotInList_shouldStopRemoval() {
        List<LayoutToken> tokens = tokens("(", "a", ",", "b", ")");

        List<LayoutToken> result = TextUtilities.removeLeadingAndTrailingCharsLayoutTokens(tokens, "(", ")");

        assertThat(LayoutTokensUtil.toText(result), is("a,b"));
    }

    /** The leading characters are only removed at the start and the trailing ones only at the end. */
    @Test
    public void removeLeadingAndTrailingCharsLayoutTokens_charsOnTheOtherSide_shouldBeKept() {
        List<LayoutToken> tokens = tokens(")", "Smith", "(");

        List<LayoutToken> result = TextUtilities.removeLeadingAndTrailingCharsLayoutTokens(tokens, "(", ")");

        assertThat(LayoutTokensUtil.toText(result), is(")Smith("));
    }

    @Test
    public void removeLeadingAndTrailingCharsLayoutTokens_tokensWithoutTextAtTheBorders_shouldBeRemoved() {
        List<LayoutToken> input = new ArrayList<>();
        input.add(new LayoutToken());
        input.add(new LayoutToken(""));
        input.addAll(tokens("(", "Smith", ")"));
        input.add(new LayoutToken(""));
        input.add(new LayoutToken());

        List<LayoutToken> result = TextUtilities.removeLeadingAndTrailingCharsLayoutTokens(input, "(", ")");

        assertThat(result, hasSize(1));
        assertThat(result.get(0).getText(), is("Smith"));
    }

    @Test
    public void removeLeadingAndTrailingCharsLayoutTokens_onlyRemovableTokens_shouldReturnEmptyList() {
        assertThat(
                TextUtilities.removeLeadingAndTrailingCharsLayoutTokens(tokens("(", "("), "(", ")"),
                is(empty()));
        assertThat(
                TextUtilities.removeLeadingAndTrailingCharsLayoutTokens(tokens("(", ")"), "(", ")"),
                is(empty()));
        assertThat(
                TextUtilities.removeLeadingAndTrailingCharsLayoutTokens(tokens("(", ".", ")"), "(.)", "(.)"),
                is(empty()));
    }

    @Test
    public void removeLeadingAndTrailingCharsLayoutTokens_nothingToRemove_shouldReturnAllTokens() {
        List<LayoutToken> tokens = tokenize("Smith, 2001");

        List<LayoutToken> result = TextUtilities
                .removeLeadingAndTrailingCharsLayoutTokens(tokens, CITATION_LEADING_CHARS, CITATION_TRAILING_CHARS);

        assertThat(result, hasSize(tokens.size()));
        assertThat(LayoutTokensUtil.toText(result), is("Smith, 2001"));
    }

    // removeAccents

    @Test
    public void removeAccents_null_shouldReturnNull() {
        assertThat(TextUtilities.removeAccents(null), is(nullValue()));
    }

    @Test
    public void removeAccents_textWithoutAccent_shouldBeUnchanged() {
        assertThat(TextUtilities.removeAccents(""), is(""));
        assertThat(TextUtilities.removeAccents("John Smith-Jones 42"), is("John Smith-Jones 42"));
    }

    @Test
    public void removeAccents_accentedVowelsAndConsonants_shouldBeReplacedByBaseLetter() {
        assertThat(TextUtilities.removeAccents("Martín"), is("Martin"));
        assertThat(TextUtilities.removeAccents("François"), is("Francois"));
        assertThat(TextUtilities.removeAccents("Núñez"), is("Nunez"));
        assertThat(
                TextUtilities.removeAccents("àáâãå èéêë ìíîï òóôõø ùúû ýÿ ç ñ"),
                is("aaaaa eeee iiii ooooo uuu yy c n"));
        assertThat(
                TextUtilities.removeAccents("ÀÁÂÃÅ ÈÉÊË ÌÍÎÏ ÒÓÔÕØ ÙÚÛ ÝŸ Ç Ñ"),
                is("AAAAA EEEE IIII OOOOO UUU YY C N"));
    }

    /** The umlauts follow the German transcription: ä -> ae, ö -> oe, ü -> ue, ß -> ss. */
    @Test
    public void removeAccents_germanUmlautsAndEszett_shouldBeTranscribedWithTwoLetters() {
        assertThat(TextUtilities.removeAccents("Müller"), is("Mueller"));
        assertThat(TextUtilities.removeAccents("Schrödinger"), is("Schroedinger"));
        assertThat(TextUtilities.removeAccents("Jäger"), is("Jaeger"));
        assertThat(TextUtilities.removeAccents("Straße"), is("Strasse"));
        assertThat(TextUtilities.removeAccents("ÄÖÜ"), is("AEOEUE"));
    }

    @Test
    public void removeAccents_ligaturesAndNordicLetters_shouldBeTranscribed() {
        assertThat(TextUtilities.removeAccents("Æsir æther"), is("AEsir aether"));
        assertThat(TextUtilities.removeAccents("Œuvre cœur"), is("OEuvre coeur"));
        assertThat(TextUtilities.removeAccents("Þór þing"), is("THor thing"));
        assertThat(TextUtilities.removeAccents("Ðð"), is("Dd"));
        assertThat(TextUtilities.removeAccents("Åström"), is("Astroem"));
    }

    // segment

    @Test
    public void segment_null_shouldReturnNull() {
        assertThat(TextUtilities.segment(null, TextUtilities.punctuations), is(nullValue()));
    }

    @Test
    public void segment_emptyOrBlankInput_shouldReturnEmptyList() {
        assertThat(TextUtilities.segment("", TextUtilities.punctuations), is(empty()));
        assertThat(TextUtilities.segment(" \n\t ", TextUtilities.punctuations), is(empty()));
    }

    /** The example of the method documentation. */
    @Test
    public void segment_textWithPunctuation_shouldReturnWordsAndPunctuationsWithoutSpaces() {
        assertThat(TextUtilities.segment("hello, world.", ",."), contains("hello", ",", "world", "."));
    }

    /** Dates, as segmented by the date training parser. */
    @Test
    public void segment_dateWithPunctuationsList_shouldSeparateDayRangeAndComma() {
        assertThat(
                TextUtilities.segment("January 10-12, 2001.", TextUtilities.punctuations),
                contains("January", "10", "-", "12", ",", "2001", "."));
        assertThat(
                TextUtilities.segment("10 January 2001", TextUtilities.punctuations),
                contains("10", "January", "2001"));
    }

    @Test
    public void segment_spacesTabsAndNewLines_shouldAlwaysSeparateTokens() {
        assertThat(TextUtilities.segment("one\ttwo\nthree  four", ""), contains("one", "two", "three", "four"));
    }

    @Test
    public void segment_consecutiveSegmentCharacters_shouldEachGiveAToken() {
        assertThat(TextUtilities.segment("a,,b", ","), contains("a", ",", ",", "b"));
        assertThat(TextUtilities.segment("...", "."), contains(".", ".", "."));
    }

    @Test
    public void segment_characterNotInSegments_shouldStayInsideToken() {
        assertThat(TextUtilities.segment("state-of-the-art, e.g.", ","), contains("state-of-the-art", ",", "e.g."));
    }

    // capitalizeFully

    @Test
    public void capitalizeFully_null_shouldReturnNull() {
        assertThat(TextUtilities.capitalizeFully(null, NAME_DELIMITERS), is(nullValue()));
    }

    @Test
    public void capitalizeFully_emptyString_shouldReturnEmptyString() {
        assertThat(TextUtilities.capitalizeFully("", NAME_DELIMITERS), is(""));
    }

    @Test
    public void capitalizeFully_upperCaseName_shouldKeepOnlyFirstLettersInUpperCase() {
        assertThat(TextUtilities.capitalizeFully("JOHN SMITH", NAME_DELIMITERS), is("John Smith"));
        assertThat(TextUtilities.capitalizeFully("SMITH", NAME_DELIMITERS), is("Smith"));
    }

    @Test
    public void capitalizeFully_lowerOrMixedCaseName_shouldBeNormalised() {
        assertThat(TextUtilities.capitalizeFully("john smith", NAME_DELIMITERS), is("John Smith"));
        assertThat(TextUtilities.capitalizeFully("mCdONALD", NAME_DELIMITERS), is("Mcdonald"));
        assertThat(TextUtilities.capitalizeFully("éMILE zola", NAME_DELIMITERS), is("Émile Zola"));
    }

    /** Every delimiter starts a new word, and the delimiters themselves are kept. */
    @Test
    public void capitalizeFully_compoundNamesAndInitials_shouldCapitaliseAfterEachDelimiter() {
        assertThat(TextUtilities.capitalizeFully("JEAN-PIERRE DUPONT", NAME_DELIMITERS), is("Jean-Pierre Dupont"));
        assertThat(TextUtilities.capitalizeFully("j.r.r. tolkien", NAME_DELIMITERS), is("J.R.R. Tolkien"));
        assertThat(TextUtilities.capitalizeFully("  smith,  john ", NAME_DELIMITERS), is("  Smith,  John "));
    }

    @Test
    public void capitalizeFully_characterNotInDelimiters_shouldNotStartAWord() {
        assertThat(TextUtilities.capitalizeFully("JEAN-PIERRE DUPONT", " "), is("Jean-pierre Dupont"));
        assertThat(TextUtilities.capitalizeFully("JOHN SMITH", ""), is("John smith"));
    }

    // isAllUpperCase / isAllLowerCase

    @Test
    public void isAllUpperCase_upperCaseLetters_shouldReturnTrue() {
        assertThat(TextUtilities.isAllUpperCase("NSF"), is(true));
        assertThat(TextUtilities.isAllUpperCase("ÉCOLE"), is(true));
    }

    @Test
    public void isAllUpperCase_anyLowerCaseLetter_shouldReturnFalse() {
        assertThat(TextUtilities.isAllUpperCase("Nsf"), is(false));
        assertThat(TextUtilities.isAllUpperCase("NSf"), is(false));
        assertThat(TextUtilities.isAllUpperCase("nsf"), is(false));
    }

    /** Every character must be an upper case letter: digits, spaces and punctuation make it false. */
    @Test
    public void isAllUpperCase_digitSpaceOrPunctuation_shouldReturnFalse() {
        assertThat(TextUtilities.isAllUpperCase("H2020"), is(false));
        assertThat(TextUtilities.isAllUpperCase("NSF USA"), is(false));
        assertThat(TextUtilities.isAllUpperCase("U.S."), is(false));
    }

    @Test
    public void isAllLowerCase_lowerCaseLetters_shouldReturnTrue() {
        assertThat(TextUtilities.isAllLowerCase("and"), is(true));
        assertThat(TextUtilities.isAllLowerCase("école"), is(true));
    }

    @Test
    public void isAllLowerCase_anyUpperCaseLetter_shouldReturnFalse() {
        assertThat(TextUtilities.isAllLowerCase("And"), is(false));
        assertThat(TextUtilities.isAllLowerCase("anD"), is(false));
        assertThat(TextUtilities.isAllLowerCase("AND"), is(false));
    }

    /** Every character must be a lower case letter: digits, spaces and punctuation make it false. */
    @Test
    public void isAllLowerCase_digitSpaceOrPunctuation_shouldReturnFalse() {
        assertThat(TextUtilities.isAllLowerCase("a1"), is(false));
        assertThat(TextUtilities.isAllLowerCase("to and"), is(false));
        assertThat(TextUtilities.isAllLowerCase("e.g."), is(false));
    }

    // generateEmailVariants

    @Test
    public void generateEmailVariants_firstAndLastName_shouldCombineNamesAndInitials() {
        List<String> variants = TextUtilities.generateEmailVariants("John", "Smith");

        assertThat(variants, hasItems("Smith", "John Smith", "Smith John", "J Smith", "Smith J", "John S"));
    }

    /** With a one letter first name there is no initial to derive from it. */
    @Test
    public void generateEmailVariants_firstNameIsAnInitial_shouldNotDuplicateVariants() {
        List<String> variants = TextUtilities.generateEmailVariants("J", "Smith");

        assertThat(variants, hasItems("Smith", "J Smith", "Smith J", "J S"));
        assertThat(variants.stream().distinct().count(), is((long) variants.size()));
    }

    @Test
    public void generateEmailVariants_onlyLastName_shouldReturnLastName() {
        assertThat(TextUtilities.generateEmailVariants(null, "Smith"), contains("Smith"));
    }

    @Test
    public void generateEmailVariants_onlyFirstName_shouldReturnFirstName() {
        assertThat(TextUtilities.generateEmailVariants("John", null), contains("John"));
    }

    @Test
    public void generateEmailVariants_noName_shouldReturnEmptyList() {
        assertThat(TextUtilities.generateEmailVariants(null, null), is(empty()));
    }

    // fieldAcronymCandidate

    @Test
    public void fieldAcronymCandidate_nullOrEmpty_shouldReturnNull() {
        assertThat(TextUtilities.fieldAcronymCandidate(null), is(nullValue()));
        assertThat(TextUtilities.fieldAcronymCandidate(new ArrayList<>()), is(nullValue()));
    }

    /** The positions are token indexes: the acronym token, and the tokens of the full name before the parenthesis. */
    @Test
    public void fieldAcronymCandidate_trailingAcronymInParentheses_shouldReturnAcronymAndBasePositions() {
        List<LayoutToken> tokens = tokenize("Massachusetts Institute of Technology (MIT)");

        Pair<OffsetPosition, OffsetPosition> result = TextUtilities.fieldAcronymCandidate(tokens);

        assertThat(result.getLeft(), is(new OffsetPosition(9, 10)));
        assertThat(result.getRight(), is(new OffsetPosition(0, 7)));
        assertThat(
                LayoutTokensUtil.toText(tokens.subList(result.getLeft().start, result.getLeft().end)),
                is("MIT"));
        assertThat(
                LayoutTokensUtil.toText(tokens.subList(result.getRight().start, result.getRight().end)),
                is("Massachusetts Institute of Technology"));
    }

    @Test
    public void fieldAcronymCandidate_acronymFollowedByText_shouldStillReturnPositions() {
        List<LayoutToken> tokens = tokenize("National Science Foundation (NSF) of China");

        Pair<OffsetPosition, OffsetPosition> result = TextUtilities.fieldAcronymCandidate(tokens);

        assertThat(
                LayoutTokensUtil.toText(tokens.subList(result.getLeft().start, result.getLeft().end)),
                is("NSF"));
        assertThat(
                LayoutTokensUtil.toText(tokens.subList(result.getRight().start, result.getRight().end)),
                is("National Science Foundation"));
    }

    @Test
    public void fieldAcronymCandidate_noSpaceBeforeParenthesis_shouldReturnPositions() {
        List<LayoutToken> tokens = tokenize("Deutsche Forschungsgemeinschaft(DFG)");

        Pair<OffsetPosition, OffsetPosition> result = TextUtilities.fieldAcronymCandidate(tokens);

        assertThat(result.getLeft(), is(new OffsetPosition(4, 5)));
        assertThat(result.getRight(), is(new OffsetPosition(0, 3)));
    }

    /** Digits and dots are accepted in an acronym. */
    @Test
    public void fieldAcronymCandidate_acronymWithDigits_shouldReturnPositions() {
        List<LayoutToken> tokens = tokenize("Growth differentiation factor 15 (GDF15)");

        Pair<OffsetPosition, OffsetPosition> result = TextUtilities.fieldAcronymCandidate(tokens);

        assertThat(
                LayoutTokensUtil.toText(tokens.subList(result.getLeft().start, result.getLeft().end)),
                is("GDF15"));
        assertThat(
                LayoutTokensUtil.toText(tokens.subList(result.getRight().start, result.getRight().end)),
                is("Growth differentiation factor 15"));
    }

    @Test
    public void fieldAcronymCandidate_noParenthesis_shouldReturnNull() {
        assertThat(
                TextUtilities.fieldAcronymCandidate(tokenize("Massachusetts Institute of Technology MIT")),
                is(nullValue()));
    }

    @Test
    public void fieldAcronymCandidate_parenthesisWithoutUpperCaseToken_shouldReturnNull() {
        assertThat(
                TextUtilities.fieldAcronymCandidate(tokenize("University of Tokyo (formerly Imperial University)")),
                is(nullValue()));
        assertThat(
                TextUtilities.fieldAcronymCandidate(tokenize("National Institutes of Health (Nih)")),
                is(nullValue()));
    }

    @Test
    public void fieldAcronymCandidate_parenthesisNotClosed_shouldReturnNull() {
        assertThat(
                TextUtilities.fieldAcronymCandidate(tokenize("Massachusetts Institute of Technology (MIT")),
                is(nullValue()));
    }

    // replaceAll(StringBuilder, ...)

    @Test
    public void replaceAll_literalPattern_shouldReplaceEveryOccurrence() {
        StringBuilder sb = new StringBuilder("<p>one</p0><p>two</p0>");

        TextUtilities.replaceAll(sb, "</p0>", "</p>");

        assertThat(sb.toString(), is("<p>one</p><p>two</p>"));
    }

    /** Pattern used by the TEI formatter to glue back paragraphs. */
    @Test
    public void replaceAll_regexPattern_shouldReplaceEveryMatch() {
        StringBuilder sb = new StringBuilder("first</p0>\n\t\n\t<q>second</p0><q>third");

        TextUtilities.replaceAll(sb, "</p0>(\\n\\t)*<q>", " ");

        assertThat(sb.toString(), is("first second third"));
    }

    @Test
    public void replaceAll_shouldModifyAndReturnTheSameBuilder() {
        StringBuilder sb = new StringBuilder("a  b   c");

        StringBuilder result = TextUtilities.replaceAll(sb, " +", " ");

        assertThat(result, is(sameInstance(sb)));
        assertThat(sb.toString(), is("a b c"));
    }

    @Test
    public void replaceAll_noMatch_shouldLeaveBuilderUnchanged() {
        StringBuilder sb = new StringBuilder("<p>one</p>");

        TextUtilities.replaceAll(sb, "<q>", "<p>");

        assertThat(sb.toString(), is("<p>one</p>"));
    }

    @Test
    public void replaceAll_emptyReplacement_shouldRemoveMatches() {
        StringBuilder sb = new StringBuilder("a\t\tb\tc");

        TextUtilities.replaceAll(sb, "\\t", "");

        assertThat(sb.toString(), is("abc"));
    }

    /** The search restarts after the inserted text, so a replacement containing the pattern is not replaced again. */
    @Test
    public void replaceAll_replacementContainingThePattern_shouldBeAppliedOnce() {
        StringBuilder sb = new StringBuilder("a-b-c");

        TextUtilities.replaceAll(sb, "-", "--");

        assertThat(sb.toString(), is("a--b--c"));
    }

    @Test
    public void replaceAll_emptyBuilder_shouldStayEmpty() {
        StringBuilder sb = new StringBuilder();

        TextUtilities.replaceAll(sb, "<q>", "<p>");

        assertThat(sb.toString(), is(""));
    }

    // getLevenshteinDistance

    @Test
    public void getLevenshteinDistance_identicalStrings_shouldReturnZero() {
        assertThat(TextUtilities.getLevenshteinDistance("smith", "smith"), is(0));
        assertThat(TextUtilities.getLevenshteinDistance("", ""), is(0));
    }

    @Test
    public void getLevenshteinDistance_oneEmptyString_shouldReturnLengthOfTheOther() {
        assertThat(TextUtilities.getLevenshteinDistance("", "smith"), is(5));
        assertThat(TextUtilities.getLevenshteinDistance("smith", ""), is(5));
    }

    @Test
    public void getLevenshteinDistance_singleEdit_shouldReturnOne() {
        // substitution, insertion, deletion
        assertThat(TextUtilities.getLevenshteinDistance("smith", "smyth"), is(1));
        assertThat(TextUtilities.getLevenshteinDistance("jsmith", "j smith"), is(1));
        assertThat(TextUtilities.getLevenshteinDistance("smith", "smit"), is(1));
    }

    @Test
    public void getLevenshteinDistance_classicExamples_shouldReturnMinimalNumberOfEdits() {
        assertThat(TextUtilities.getLevenshteinDistance("kitten", "sitting"), is(3));
        assertThat(TextUtilities.getLevenshteinDistance("flaw", "lawn"), is(2));
        assertThat(TextUtilities.getLevenshteinDistance("abc", "xyz"), is(3));
    }

    @Test
    public void getLevenshteinDistance_shouldBeSymmetric() {
        assertThat(TextUtilities.getLevenshteinDistance("sitting", "kitten"), is(3));
        assertThat(
                TextUtilities.getLevenshteinDistance("john.smith", "smith john"),
                is(
                        TextUtilities.getLevenshteinDistance("smith john", "john.smith")));
    }

    @Test
    public void getLevenshteinDistance_shouldBeCaseSensitive() {
        assertThat(TextUtilities.getLevenshteinDistance("Smith", "smith"), is(1));
        assertThat(TextUtilities.getLevenshteinDistance("SMITH", "smith"), is(5));
    }

    // removeFieldStopwords

    @Test
    public void removeFieldStopwords_emptyString_shouldReturnEmptyString() {
        assertThat(TextUtilities.removeFieldStopwords(""), is(""));
    }

    @Test
    public void removeFieldStopwords_funderNameWithStopwords_shouldRemoveThemAndCollapseSpaces() {
        assertThat(
                TextUtilities.removeFieldStopwords("National Institutes of Health"),
                is("National Institutes Health"));
        assertThat(
                TextUtilities.removeFieldStopwords("Ministry of Education and Science of the Russian Federation"),
                is("Ministry Education Science Russian Federation"));
        assertThat(
                TextUtilities.removeFieldStopwords("Bundesministerium für Bildung und Forschung"),
                is("Bundesministerium für Bildung Forschung"));
    }

    @Test
    public void removeFieldStopwords_nameWithoutStopword_shouldBeUnchanged() {
        assertThat(TextUtilities.removeFieldStopwords("European Research Council"), is("European Research Council"));
        assertThat(
                TextUtilities.removeFieldStopwords("Bill & Melinda Gates Foundation"),
                is("Bill & Melinda Gates Foundation"));
    }

    /** Only whole tokens are removed, not the stopwords appearing inside a longer word. */
    @Test
    public void removeFieldStopwords_stopwordInsideAWord_shouldBeKept() {
        assertThat(TextUtilities.removeFieldStopwords("Anderson Foundation"), is("Anderson Foundation"));
        assertThat(TextUtilities.removeFieldStopwords("Office Fordham"), is("Office Fordham"));
    }

    @Test
    public void removeFieldStopwords_commasAndDotsInsideTheName_shouldBecomeSingleSpaces() {
        assertThat(
                TextUtilities.removeFieldStopwords("Deutsche Forschungsgemeinschaft, Germany"),
                is("Deutsche Forschungsgemeinschaft Germany"));
        assertThat(TextUtilities.removeFieldStopwords("U.S. Department of Energy"), is("U S Department Energy"));
    }

    @Test
    public void removeFieldStopwords_possessive_shouldBeRemoved() {
        assertThat(TextUtilities.removeFieldStopwords("Alzheimer's Association"), is("Alzheimer Association"));
    }

    // appendN

    @Test
    public void appendN_positiveCount_shouldAppendCharacterThatManyTimes() {
        StringBuffer buffer = new StringBuffer();

        TextUtilities.appendN(buffer, '\t', 3);

        assertThat(buffer.toString(), is("\t\t\t"));
    }

    @Test
    public void appendN_bufferWithContent_shouldAppendAtTheEnd() {
        StringBuffer buffer = new StringBuffer("<affiliation>\n");

        TextUtilities.appendN(buffer, '\t', 2);
        buffer.append("<orgName>");

        assertThat(buffer.toString(), is("<affiliation>\n\t\t<orgName>"));
    }

    @Test
    public void appendN_zeroOrNegativeCount_shouldAppendNothing() {
        StringBuffer buffer = new StringBuffer("x");

        TextUtilities.appendN(buffer, '\t', 0);
        TextUtilities.appendN(buffer, '\t', -2);

        assertThat(buffer.toString(), is("x"));
    }
}
