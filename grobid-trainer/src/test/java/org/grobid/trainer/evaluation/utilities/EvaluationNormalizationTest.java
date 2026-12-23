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
package org.grobid.trainer.evaluation.utilities;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

import org.junit.Test;

public class EvaluationNormalizationTest {

    // basicNormalization

    @Test
    public void basicNormalization_mixedCase_isLowerCased() {
        assertThat(EvaluationNormalization.basicNormalization("A Title With CAPS"), is("a title with caps"));
    }

    @Test
    public void basicNormalization_leadingAndTrailingSpaces_areTrimmed() {
        assertThat(EvaluationNormalization.basicNormalization("  a title \n"), is("a title"));
    }

    @Test
    public void basicNormalization_tabsNewlinesAndRepeatedSpaces_becomeOneSpace() {
        assertThat(
                EvaluationNormalization.basicNormalization("a\ttitle\non   three \n lines"),
                is("a title on three lines"));
    }

    @Test
    public void basicNormalization_aposEntity_becomesAnApostrophe() {
        assertThat(EvaluationNormalization.basicNormalization("O&apos;Neil"), is("o'neil"));
    }

    @Test
    public void basicNormalization_punctuation_isKept() {
        assertThat(EvaluationNormalization.basicNormalization("Smith, J. (2010): A-B!"), is("smith, j. (2010): a-b!"));
    }

    @Test
    public void basicNormalization_emptyString_isEmpty() {
        assertThat(EvaluationNormalization.basicNormalization(""), is(""));
        assertThat(EvaluationNormalization.basicNormalization(" \n\t "), is(""));
    }

    // identifierNormalization

    @Test
    public void identifierNormalization_bareDoi_isLowerCasedAndTrimmed() {
        assertThat(
                EvaluationNormalization.identifierNormalization(" 10.1371/journal.PONE.0012345 "),
                is("10.1371/journal.pone.0012345"));
    }

    @Test
    public void identifierNormalization_doiPrefixWithColon_isRemoved() {
        assertThat(
                EvaluationNormalization.identifierNormalization("DOI: 10.1371/journal.pone.0012345"),
                is("10.1371/journal.pone.0012345"));
        assertThat(
                EvaluationNormalization.identifierNormalization("doi:10.1371/journal.pone.0012345"),
                is("10.1371/journal.pone.0012345"));
    }

    @Test
    public void identifierNormalization_doiPrefixWithoutColon_isRemoved() {
        assertThat(
                EvaluationNormalization.identifierNormalization("doi 10.1371/journal.pone.0012345"),
                is("10.1371/journal.pone.0012345"));
    }

    @Test
    public void identifierNormalization_pmcPrefix_isRemoved() {
        assertThat(EvaluationNormalization.identifierNormalization("PMC1234567"), is("1234567"));
    }

    @Test
    public void identifierNormalization_doubledPmcPrefix_isRemoved() {
        assertThat(EvaluationNormalization.identifierNormalization("PMCPMC1234567"), is("1234567"));
    }

    @Test
    public void identifierNormalization_pmidPrefix_isRemoved() {
        assertThat(EvaluationNormalization.identifierNormalization("PMID: 12345678"), is("12345678"));
        assertThat(EvaluationNormalization.identifierNormalization("pmid12345678"), is("12345678"));
    }

    @Test
    public void identifierNormalization_plainNumber_isUnchanged() {
        assertThat(EvaluationNormalization.identifierNormalization("12345678"), is("12345678"));
    }

    @Test
    public void identifierNormalization_emptyString_isEmpty() {
        assertThat(EvaluationNormalization.identifierNormalization(""), is(""));
    }

    // basicNormalizationFullText

    @Test
    public void basicNormalizationFullText_plainText_isTrimmedButNotLowerCased() {
        assertThat(
                EvaluationNormalization.basicNormalizationFullText("  Materials and Methods ", "section_title"),
                is("Materials and Methods"));
    }

    @Test
    public void basicNormalizationFullText_tabsNewlinesUnderscoresAndRepeatedSpaces_becomeOneSpace() {
        assertThat(
                EvaluationNormalization
                        .basicNormalizationFullText("Materials\tand\nMethods_used   here", "section_title"),
                is("Materials and Methods used here"));
    }

    @Test
    public void basicNormalizationFullText_nonBreakingSpace_becomesASpace() {
        assertThat(
                EvaluationNormalization
                        .basicNormalizationFullText("Materials\u00A0and\u00A0\u00A0Methods", "section_title"),
                is("Materials and Methods"));
    }

    @Test
    public void basicNormalizationFullText_unicodeDash_isNormalised() {
        assertThat(
                EvaluationNormalization.basicNormalizationFullText("pages 1\u20134", "section_title"),
                is("pages 1-4"));
    }

    @Test
    public void basicNormalizationFullText_openingBracketOrParenthesis_isRemoved() {
        assertThat(EvaluationNormalization.basicNormalizationFullText("[12", "reference_citation"), is("12"));
        assertThat(
                EvaluationNormalization.basicNormalizationFullText("(Smith, 2010", "reference_citation"),
                is("Smith, 2010"));
    }

    @Test
    public void basicNormalizationFullText_closingBracketsParenthesesAndCommas_areAllRemoved() {
        assertThat(EvaluationNormalization.basicNormalizationFullText("12]", "reference_citation"), is("12"));
        assertThat(
                EvaluationNormalization.basicNormalizationFullText("Smith, 2010),", "reference_citation"),
                is("Smith, 2010"));
        assertThat(EvaluationNormalization.basicNormalizationFullText("12)],,", "reference_citation"), is("12"));
    }

    @Test
    public void basicNormalizationFullText_bracketedCitation_bothBracketsAreRemoved() {
        assertThat(EvaluationNormalization.basicNormalizationFullText("[1,2]", "reference_citation"), is("1,2"));
        assertThat(
                EvaluationNormalization.basicNormalizationFullText("(Smith et al., 2010)", "reference_citation"),
                is("Smith et al., 2010"));
    }

    @Test
    public void basicNormalizationFullText_bracketsInsideTheText_areKept() {
        assertThat(
                EvaluationNormalization.basicNormalizationFullText("see [1] and (2) here", "reference_citation"),
                is("see [1] and (2) here"));
    }

    @Test
    public void basicNormalizationFullText_figureReference_figureWordIsRemoved() {
        assertThat(EvaluationNormalization.basicNormalizationFullText("Figure 3", "reference_figure"), is("3"));
        assertThat(EvaluationNormalization.basicNormalizationFullText("figure 3", "reference_figure"), is("3"));
        assertThat(EvaluationNormalization.basicNormalizationFullText("Fig. 2a", "reference_figure"), is("2a"));
        assertThat(EvaluationNormalization.basicNormalizationFullText("fig. 2a", "reference_figure"), is("2a"));
        assertThat(EvaluationNormalization.basicNormalizationFullText("Fig 4", "reference_figure"), is("4"));
        assertThat(EvaluationNormalization.basicNormalizationFullText("fig 4", "reference_figure"), is("4"));
    }

    @Test
    public void basicNormalizationFullText_figureReferenceInParentheses_onlyTheNumberIsLeft() {
        assertThat(EvaluationNormalization.basicNormalizationFullText("(Fig. 4),", "reference_figure"), is("4"));
    }

    @Test
    public void basicNormalizationFullText_figureWordInAnotherField_isKept() {
        assertThat(EvaluationNormalization.basicNormalizationFullText("Figure 3", "reference_table"), is("Figure 3"));
        assertThat(EvaluationNormalization.basicNormalizationFullText("Figure 3", "section_title"), is("Figure 3"));
    }

    @Test
    public void basicNormalizationFullText_tableReference_tableWordIsRemoved() {
        assertThat(EvaluationNormalization.basicNormalizationFullText("Table 2", "reference_table"), is("2"));
        assertThat(EvaluationNormalization.basicNormalizationFullText("table 2", "reference_table"), is("2"));
        assertThat(EvaluationNormalization.basicNormalizationFullText("(Table 1)", "reference_table"), is("1"));
    }

    @Test
    public void basicNormalizationFullText_tableWordInAnotherField_isKept() {
        assertThat(EvaluationNormalization.basicNormalizationFullText("Table 2", "reference_figure"), is("Table 2"));
    }

    @Test
    public void basicNormalizationFullText_emptyString_isEmpty() {
        assertThat(EvaluationNormalization.basicNormalizationFullText("", "section_title"), is(""));
        assertThat(EvaluationNormalization.basicNormalizationFullText(" \n ", "section_title"), is(""));
    }

    // removeFullPunct

    @Test
    public void removeFullPunct_mixedCase_isLowerCased() {
        assertThat(EvaluationNormalization.removeFullPunct("ATitle"), is("atitle"));
    }

    @Test
    public void removeFullPunct_punctuation_isRemoved() {
        assertThat(
                EvaluationNormalization.removeFullPunct("Smith, J.-P. (2010): \"A title?\" [1]; p/q!"),
                is("smithjp2010atitle1pq"));
    }

    @Test
    public void removeFullPunct_typographicPunctuation_isRemoved() {
        assertThat(
                EvaluationNormalization
                        .removeFullPunct("\u00ABa\u00BB \u201Cb\u201D \u2018c\u2019 d\u2013e\u2212f\u2010g \u2022h"),
                is("abcdefgh"));
    }

    @Test
    public void removeFullPunct_whitespaceOfAnyKind_isRemoved() {
        assertThat(EvaluationNormalization.removeFullPunct(" a b\tc\nd\re\u00A0f "), is("abcdef"));
    }

    @Test
    public void removeFullPunct_ocrPlaceholders_areRemoved() {
        assertThat(EvaluationNormalization.removeFullPunct("a\u25FCb\u25B2c\u25CFd\u00B7e"), is("abcde"));
    }

    @Test
    public void removeFullPunct_digitsAndAccentedLetters_areKept() {
        assertThat(EvaluationNormalization.removeFullPunct("\u00C9mile Zola 1902"), is("\u00E9milezola1902"));
    }

    @Test
    public void removeFullPunct_angleBrackets_areRemoved() {
        assertThat(EvaluationNormalization.removeFullPunct("a<b>c"), is("abc"));
    }

    @Test
    public void removeFullPunct_symbolsThatAreNotPunctuation_areKept() {
        assertThat(EvaluationNormalization.removeFullPunct("a&b%c+d=e_f"), is("a&b%c+d=e_f"));
    }

    @Test
    public void removeFullPunct_onlyPunctuation_isEmpty() {
        assertThat(EvaluationNormalization.removeFullPunct(" .,;:!?()[] "), is(""));
        assertThat(EvaluationNormalization.removeFullPunct(""), is(""));
    }
}
