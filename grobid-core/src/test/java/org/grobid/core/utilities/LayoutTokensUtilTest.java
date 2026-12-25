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
import static org.hamcrest.CoreMatchers.sameInstance;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.Assert.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import com.google.common.collect.Iterables;
import org.junit.Test;

import org.grobid.core.analyzers.GrobidAnalyzer;
import org.grobid.core.layout.BoundingBox;
import org.grobid.core.layout.LayoutToken;

public class LayoutTokensUtilTest {

    /**
     * We fake the new line in the layout token coordinates
     */
    @Test
    public void testDoesRequireDehyphenization_shouldReturnTrue() throws Exception {
        String input = "The study of iron-based supercondu- \n"
                +
                "ctors superconductivity in the iron-pnictide LaFeAsO 1-x F x has been expanding and has \n";

        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 11), is(true));
    }

    @Test
    public void testDoesRequireDehyphenization2_shouldReturnTrue() throws Exception {
        String input = "The study of iron-based supercondu - \n"
                +
                "ctors superconductivity in the iron-pnictide LaFeAsO 1-x F x has been expanding and has \n";

        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 12), is(true));
    }

    @Test
    public void testDoesRequireDehyphenization_composedWords_shouldReturnFalse() throws Exception {
        String input = "The study of iron-based supercondu - \n"
                +
                "ctors superconductivity in the iron-pnictide LaFeAsO 1-x F x has been expanding and has \n";

        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 7), is(false));
        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 24), is(false));
    }

    @Test
    public void testDoesRequireDehyphenization2_composedWords_shouldReturnFalse() throws Exception {
        String input = "The study of iron- based supercondu - \n"
                +
                "ctors superconductivity in the iron-pnictide LaFeAsO 1-x F x has been expanding and has \n";

        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 7), is(false));
    }

    @Test
    public void testDoesRequireDehyphenization3_composedWords_shouldReturnFalse() throws Exception {
        String input = "The study of iron - based supercondu - \n"
                +
                "ctors superconductivity in the iron-pnictide LaFeAsO 1-x F x has been expanding and has \n";

        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 8), is(false));
    }

    @Test
    public void testDoesRequireDehyphenization_usingCoordinates_shouldReturnTrue() throws Exception {
        String input = "The study of iron-based supercondu -  "
                +
                "ctors superconductivity in the iron-pnictide LaFeAsO 1-x F x has been expanding and has \n";

        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        IntStream.range(0, 15).forEach(i -> layoutTokens.get(i).setY(10));
        IntStream.range(15, layoutTokens.size()).forEach(i -> layoutTokens.get(i).setY(30));

        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 12), is(true));
    }

    //    @Test
    //    public void testDoesRequireDehyphenization_withoutNewLine() throws Exception {
    //        String input = "The study of iron-based supercondu -  " +
    //            "ctors superconductivity in the iron-pnictide LaFeAsO 1-x F x has been expanding and has \n";
    //
    //        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);
    //
    //        IntStream.range(0, 15).forEach(i -> layoutTokens.get(i).setY(10));
    //        IntStream.range(15, layoutTokens.size()).forEach(i -> layoutTokens.get(i).setY(30));
    //
    //        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 12), is(true));
    //    }

    @Test
    public void testDoesRequireDehyphenization_hypenAtEndOfString_shouldReturnFalse() throws Exception {
        String input = "The study of iron-based supercondu-";

        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 11), is(false));
    }

    @Test
    public void testSubList() throws Exception {

        String text = "This is a simple text that I'm making up just for fun... or well for the sake of the test!";

        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text);

        layoutTokens.stream().forEach(layoutToken -> layoutToken.setOffset(layoutToken.getOffset() + 1000));

        List<LayoutToken> result = LayoutTokensUtil.subListByOffset(layoutTokens, 1005, 1008);

        assertThat(result, hasSize(2));
        assertThat(result.get(0).getText(), is("is"));
        assertThat(result.get(1).getText(), is(" "));

    }

    @Test
    public void testSubList_noEnd() throws Exception {

        String text = "This is a simple text that I'm making up just for fun... or well for the sake of the test!";

        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text);

        layoutTokens.stream().forEach(layoutToken -> layoutToken.setOffset(layoutToken.getOffset() + 1000));

        List<LayoutToken> result = LayoutTokensUtil.subListByOffset(layoutTokens, 1005);

        assertThat(result, hasSize(43));
        assertThat(result.get(0).getText(), is("is"));
        assertThat(Iterables.getLast(result).getText(), is("!"));

    }

    @Test
    public void testMaterialNameWithHypenInFormula_shouldNotDehypenise() throws Exception {

        String text = "based \n"
                +
                "(Nd 1-x Ce x ) 2 Fe 14-y Co y B nanostructured magnets"; // codespell:ignore nd

        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text);

        layoutTokens.stream().forEach(layoutToken -> layoutToken.setOffset(layoutToken.getOffset() + 1000));
        layoutTokens.get(4).setY(406.746);
        layoutTokens.get(4).setX(55.754000000000005);

        layoutTokens.get(6).setSubscript(true);
        layoutTokens.get(6).setY(410.506);
        layoutTokens.get(6).setX(65.2255);

        layoutTokens.get(7).setSubscript(true);
        layoutTokens.get(7).setY(410.506);
        layoutTokens.get(7).setX(67.66675);

        layoutTokens.get(8).setSubscript(true);
        layoutTokens.get(8).setY(410.538);
        layoutTokens.get(8).setX(70.108);

        layoutTokens.get(10).setY(406.76);
        layoutTokens.get(10).setX(73.3461);

        layoutTokens.get(12).setSubscript(true);

        layoutTokens.get(21).setSubscript(true);

        List<LayoutToken> result = LayoutTokensUtil.dehyphenize(layoutTokens);

        assertThat(result.get(7).getText(), is("-"));

        System.out.println(result);
    }

    /**
     * Elsevier CRediT statements: the en dash is set in another font and its VPOS is slightly lower than the
     * words' one (values from 10.1016/j.psj.2024.104119). It must not be taken for a line-end hyphen.
     */
    private static List<LayoutToken> spacedDashTokens(String input) {
        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);
        for (LayoutToken token : layoutTokens) {
            if (token.getText().equals("-")) {
                token.setY(352.7365);
                token.setHeight(7.2687);
            } else {
                token.setY(352.6647);
                token.setHeight(8.8468);
            }
        }
        return layoutTokens;
    }

    @Test
    public void testDoesRequireDehyphenization_spacedDashWithOffsetCoordinates_shouldReturnFalse() throws Exception {
        List<LayoutToken> layoutTokens = spacedDashTokens("Writing - original draft");

        assertThat(layoutTokens.get(2).getText(), is("-"));
        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 2), is(false));
        assertThat(LayoutTokensUtil.normalizeDehyphenizeText(layoutTokens), is("Writing - original draft"));
    }

    @Test
    public void testDoesRequireDehyphenization_dashWithoutSpaceAfterWithOffsetCoordinates_shouldReturnFalse()
            throws Exception {
        List<LayoutToken> layoutTokens = spacedDashTokens("Writing -original draft");

        assertThat(layoutTokens.get(2).getText(), is("-"));
        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 2), is(false));
        assertThat(LayoutTokensUtil.normalizeDehyphenizeText(layoutTokens), is("Writing -original draft"));
    }

    @Test
    public void testDoesRequireDehyphenization_dashFollowedByNextLineWithoutNewlineToken_shouldReturnTrue()
            throws Exception {
        List<LayoutToken> layoutTokens = spacedDashTokens("supercondu- ctors");
        // the next word is one line below (no newline token between them)
        layoutTokens.get(layoutTokens.size() - 1).setY(352.6647 + 10.43);

        assertThat(layoutTokens.get(1).getText(), is("-"));
        assertThat(LayoutTokensUtil.doesRequireDehypenisation(layoutTokens, 1), is(true));
        assertThat(LayoutTokensUtil.normalizeDehyphenizeText(layoutTokens), is("superconductors"));
    }

    @Test
    public void testIsWhitespaceToken() {
        assertThat(LayoutTokensUtil.isWhitespaceToken(new LayoutToken(" ")), is(true));
        assertThat(LayoutTokensUtil.isWhitespaceToken(new LayoutToken("\n")), is(true));
        assertThat(LayoutTokensUtil.isWhitespaceToken(new LayoutToken("word")), is(false));
        assertThat(LayoutTokensUtil.isWhitespaceToken(new LayoutToken((String) null)), is(false));
        assertThat(LayoutTokensUtil.isWhitespaceToken(null), is(false));
    }

    private static List<LayoutToken> tokensFromTexts(String... texts) {
        List<LayoutToken> tokens = new ArrayList<>();
        for (String text : texts) {
            tokens.add(new LayoutToken(text));
        }
        return tokens;
    }

    @Test
    public void testEnrichWithNewLineInfo_newLineToken_shouldFlagPreviousTokenAndBecomeSpace() throws Exception {
        List<LayoutToken> layoutTokens = tokensFromTexts("Hello", "\n", "world");

        List<LayoutToken> result = LayoutTokensUtil.enrichWithNewLineInfo(layoutTokens);

        assertThat(result, is(sameInstance(layoutTokens)));
        assertThat(result, hasSize(3));
        assertThat(result.get(0).getText(), is("Hello"));
        assertThat(result.get(0).isNewLineAfter(), is(true));
        assertThat(result.get(1).getText(), is(" "));
        assertThat(result.get(1).isNewLineAfter(), is(false));
        assertThat(result.get(2).getText(), is("world"));
        assertThat(result.get(2).isNewLineAfter(), is(false));
    }

    /**
     * With two consecutive new lines, the first one is itself followed by a new line.
     */
    @Test
    public void testEnrichWithNewLineInfo_consecutiveNewLineTokens_shouldFlagFirstNewLineToo() throws Exception {
        List<LayoutToken> layoutTokens = tokensFromTexts("Hello", " ", "\n", "\n", "world");

        LayoutTokensUtil.enrichWithNewLineInfo(layoutTokens);

        assertThat(LayoutTokensUtil.toText(layoutTokens), is("Hello   world"));
        assertThat(layoutTokens.get(0).isNewLineAfter(), is(false));
        assertThat(layoutTokens.get(1).isNewLineAfter(), is(true));
        assertThat(layoutTokens.get(2).isNewLineAfter(), is(true));
        assertThat(layoutTokens.get(3).isNewLineAfter(), is(false));
        assertThat(layoutTokens.get(4).isNewLineAfter(), is(false));
    }

    @Test
    public void testEnrichWithNewLineInfo_newLineAsLastToken_shouldFlagPreviousToken() throws Exception {
        List<LayoutToken> layoutTokens = tokensFromTexts("Hello", "\n");

        LayoutTokensUtil.enrichWithNewLineInfo(layoutTokens);

        assertThat(layoutTokens.get(0).isNewLineAfter(), is(true));
        assertThat(layoutTokens.get(1).getText(), is(" "));
        assertThat(layoutTokens.get(1).isNewLineAfter(), is(false));
    }

    @Test
    public void testEnrichWithNewLineInfo_noNewLineToken_shouldNotChangeTokens() throws Exception {
        List<LayoutToken> layoutTokens = tokensFromTexts("Hello", " ", "world");

        LayoutTokensUtil.enrichWithNewLineInfo(layoutTokens);

        assertThat(LayoutTokensUtil.toText(layoutTokens), is("Hello world"));
        assertThat(layoutTokens.get(0).isNewLineAfter(), is(false));
        assertThat(layoutTokens.get(1).isNewLineAfter(), is(false));
        assertThat(layoutTokens.get(2).isNewLineAfter(), is(false));
    }

    @Test
    public void testEnrichWithNewLineInfo_emptyList_shouldReturnSameEmptyList() throws Exception {
        List<LayoutToken> layoutTokens = new ArrayList<>();

        assertThat(LayoutTokensUtil.enrichWithNewLineInfo(layoutTokens), is(sameInstance(layoutTokens)));
        assertThat(layoutTokens, hasSize(0));
    }

    @Test
    public void testNoCoords_tokenWithoutCoordinates_shouldReturnTrue() throws Exception {
        assertThat(LayoutTokensUtil.noCoords(new LayoutToken("Hello")), is(true));
    }

    @Test
    public void testNoCoords_tokenWithPageAndWidth_shouldReturnFalse() throws Exception {
        LayoutToken token = new LayoutToken("Hello");
        token.setPage(1);
        token.setX(10);
        token.setY(100);
        token.setWidth(20);
        token.setHeight(10);

        assertThat(LayoutTokensUtil.noCoords(token), is(false));
    }

    @Test
    public void testNoCoords_tokenWithWidthButNoPage_shouldReturnTrue() throws Exception {
        LayoutToken token = new LayoutToken("Hello");
        token.setX(10);
        token.setY(100);
        token.setWidth(20);
        token.setHeight(10);

        assertThat(LayoutTokensUtil.noCoords(token), is(true));
    }

    @Test
    public void testNoCoords_tokenWithPageButZeroOrNegativeWidth_shouldReturnTrue() throws Exception {
        LayoutToken token = new LayoutToken("\n");
        token.setPage(1);
        token.setX(10);
        token.setY(100);
        token.setHeight(10);

        token.setWidth(0);
        assertThat(LayoutTokensUtil.noCoords(token), is(true));

        token.setWidth(-1);
        assertThat(LayoutTokensUtil.noCoords(token), is(true));
    }

    @Test
    public void testSpaceyToken_simpleSpace_shouldReturnTrue() throws Exception {
        assertThat(LayoutTokensUtil.spaceyToken(" "), is(true));
    }

    /**
     * The space characters are expected to be normalised into a simple space before, so nothing else matches
     */
    @Test
    public void testSpaceyToken_otherTokens_shouldReturnFalse() throws Exception {
        assertThat(LayoutTokensUtil.spaceyToken(" "), is(false));
        assertThat(LayoutTokensUtil.spaceyToken("\t"), is(false));
        assertThat(LayoutTokensUtil.spaceyToken("\n"), is(false));
        assertThat(LayoutTokensUtil.spaceyToken("  "), is(false));
        assertThat(LayoutTokensUtil.spaceyToken(""), is(false));
        assertThat(LayoutTokensUtil.spaceyToken("a"), is(false));
    }

    @Test
    public void testNewLineToken_lineFeed_shouldReturnTrue() throws Exception {
        assertThat(LayoutTokensUtil.newLineToken("\n"), is(true));
    }

    /**
     * The new line characters are expected to be normalised into a line feed before, so nothing else matches
     */
    @Test
    public void testNewLineToken_otherTokens_shouldReturnFalse() throws Exception {
        assertThat(LayoutTokensUtil.newLineToken("\r"), is(false));
        assertThat(LayoutTokensUtil.newLineToken("\r\n"), is(false));
        assertThat(LayoutTokensUtil.newLineToken("\n\n"), is(false));
        assertThat(LayoutTokensUtil.newLineToken(" "), is(false));
        assertThat(LayoutTokensUtil.newLineToken(""), is(false));
        assertThat(LayoutTokensUtil.newLineToken("a"), is(false));
    }

    @Test
    public void testContainsToken_existingToken_shouldReturnTrue() throws Exception {
        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance()
                .tokenizeWithLayoutToken("Smith et al. (2019) and Doe (2020)");

        assertThat(LayoutTokensUtil.containsToken(layoutTokens, "Smith"), is(true));
        assertThat(LayoutTokensUtil.containsToken(layoutTokens, "2020"), is(true));
        assertThat(LayoutTokensUtil.containsToken(layoutTokens, "("), is(true));
        assertThat(LayoutTokensUtil.containsToken(layoutTokens, " "), is(true));
    }

    /**
     * The text must be exactly the text of one token: no partial match, no match over several tokens, same case
     */
    @Test
    public void testContainsToken_notAToken_shouldReturnFalse() throws Exception {
        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance()
                .tokenizeWithLayoutToken("Smith et al. (2019) and Doe (2020)");

        assertThat(LayoutTokensUtil.containsToken(layoutTokens, "Miller"), is(false));
        assertThat(LayoutTokensUtil.containsToken(layoutTokens, "Smi"), is(false));
        assertThat(LayoutTokensUtil.containsToken(layoutTokens, "et al"), is(false));
        assertThat(LayoutTokensUtil.containsToken(layoutTokens, "smith"), is(false));
    }

    @Test
    public void testContainsToken_emptyList_shouldReturnFalse() throws Exception {
        assertThat(LayoutTokensUtil.containsToken(new ArrayList<>(), "Smith"), is(false));
    }

    @Test
    public void testTokenPos_existingToken_shouldReturnIndexOfFirstOccurrence() throws Exception {
        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance()
                .tokenizeWithLayoutToken("Smith et al. (2019) and Doe (2020)");

        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, "Smith"), is(0));
        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, "al"), is(4));
        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, "2019"), is(8));
        // several occurrences: the first one is returned
        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, " "), is(1));
        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, "("), is(7));
    }

    @Test
    public void testTokenPos_notAToken_shouldReturnMinusOne() throws Exception {
        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance()
                .tokenizeWithLayoutToken("Smith et al. (2019) and Doe (2020)");

        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, "Miller"), is(-1));
        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, "201"), is(-1));
        assertThat(LayoutTokensUtil.tokenPos(new ArrayList<>(), "Smith"), is(-1));
    }

    @Test
    public void testTokenPos_pattern_shouldReturnIndexOfFirstMatchingToken() throws Exception {
        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance()
                .tokenizeWithLayoutToken("Smith et al. (2019) and Doe (2020)");

        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, Pattern.compile("\\d{4}")), is(8));
        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, Pattern.compile("[()]")), is(7));
        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, Pattern.compile("[A-Z][a-z]+")), is(0));
        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, Pattern.compile("D.*")), is(13));
    }

    /**
     * The pattern must match the whole text of a token
     */
    @Test
    public void testTokenPos_patternMatchingOnlyPartOfAToken_shouldReturnMinusOne() throws Exception {
        List<LayoutToken> layoutTokens = GrobidAnalyzer.getInstance()
                .tokenizeWithLayoutToken("Smith et al. (2019) and Doe (2020)");

        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, Pattern.compile("\\d{2}")), is(-1));
        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, Pattern.compile("mit")), is(-1));
        assertThat(LayoutTokensUtil.tokenPos(layoutTokens, Pattern.compile("et al")), is(-1));
        assertThat(LayoutTokensUtil.tokenPos(new ArrayList<>(), Pattern.compile(".*")), is(-1));
    }

    /**
     * A box of 10 high on page 1, starting at the given y
     */
    private static BoundingBox lineBox(double y) {
        return BoundingBox.fromPointAndDimensions(1, 50, y, 200, 10);
    }

    @Test
    public void testTooFarAwayVertically_nullEmptyOrSingleBox_shouldReturnFalse() throws Exception {
        assertThat(LayoutTokensUtil.tooFarAwayVertically(null, 100), is(false));
        assertThat(LayoutTokensUtil.tooFarAwayVertically(new ArrayList<>(), 100), is(false));
        assertThat(LayoutTokensUtil.tooFarAwayVertically(Arrays.asList(lineBox(100)), 100), is(false));
    }

    @Test
    public void testTooFarAwayVertically_consecutiveLines_shouldReturnFalse() throws Exception {
        List<BoundingBox> boxes = Arrays.asList(lineBox(100), lineBox(112), lineBox(124));

        assertThat(LayoutTokensUtil.tooFarAwayVertically(boxes, 100), is(false));
    }

    @Test
    public void testTooFarAwayVertically_gapOverDistance_shouldReturnTrue() throws Exception {
        // the second box ends at y = 122, the third one starts 101 lower
        List<BoundingBox> boxes = Arrays.asList(lineBox(100), lineBox(112), lineBox(223));

        assertThat(LayoutTokensUtil.tooFarAwayVertically(boxes, 100), is(true));
    }

    /**
     * The gap may be in any direction: here the second box is above the first one
     */
    @Test
    public void testTooFarAwayVertically_gapOverDistanceUpwards_shouldReturnTrue() throws Exception {
        List<BoundingBox> boxes = Arrays.asList(lineBox(400), lineBox(100));

        assertThat(LayoutTokensUtil.tooFarAwayVertically(boxes, 100), is(true));
    }

    @Test
    public void testTooFarAwayVertically_gapEqualToDistance_shouldReturnFalse() throws Exception {
        // the first box ends at y = 110, the second one starts exactly 100 lower
        List<BoundingBox> boxes = Arrays.asList(lineBox(100), lineBox(210));

        assertThat(LayoutTokensUtil.tooFarAwayVertically(boxes, 100), is(false));
    }

    /**
     * Only the consecutive boxes are compared: the first and the last one can be far from each other
     */
    @Test
    public void testTooFarAwayVertically_farBoxesWithBoxInBetween_shouldReturnFalse() throws Exception {
        List<BoundingBox> boxes = Arrays.asList(lineBox(100), lineBox(170), lineBox(240));

        assertThat(LayoutTokensUtil.tooFarAwayVertically(boxes, 100), is(false));
    }

    private static final BiPredicate<String, String> KNOWN = (left, right) -> (left + right).equals("Groningen");

    @Test
    public void testDehyphenizeKnownWords_lineBreakFromCoordinates_shouldJoinKnownWordOnly() {
        // no newline token: the line break is only visible in the coordinates
        assertThat(dehyphenized(token("Gronin", 100), token("-", 100), token("gen", 112)), is("Groningen"));
        assertThat(dehyphenized(token("Yuseong", 100), token("-", 100), token("gu", 112)), is("Yuseong-gu"));
        assertThat(
                dehyphenized(token("Yuseong", 100), token("-", 100), token(" ", 100), token("gu", 112)),
                is("Yuseong-gu"));
    }

    @Test
    public void testDehyphenizeKnownWords_sameLine_shouldNotChange() {
        assertThat(dehyphenized(token("Gronin", 100), token("-", 100), token("gen", 100)), is("Gronin-gen"));
        assertThat(
                dehyphenized(token("Gronin", 100), token("-", 100), token(" ", 100), token("gen", 100)),
                is("Gronin- gen"));
    }

    @Test
    public void testDehyphenizeKnownWords_postcode_shouldCloseTheGap() {
        assertThat(
                dehyphenized(token("F", 100), token("-", 100), token("\n", -1), token("75015", 112)),
                is("F-75015"));
    }

    @Test
    public void testDehyphenizeKnownWords_hyphenWithoutWordBefore_shouldNotChange() {
        // the hyphen opens a labelled segment: the other half of the word is not in these tokens
        assertThat(dehyphenized(token("-", 100), token("\n", -1), token("lands", 112)), is("- lands"));
        assertThat(dehyphenized(token("Gronin", 100), token("-", 100), token("\n", -1)), is("Gronin-"));
    }

    private static String dehyphenized(LayoutToken... tokens) {
        return LayoutTokensUtil.normalizeDehyphenizeText(Arrays.asList(tokens), KNOWN);
    }

    private static LayoutToken token(String text, double y) {
        LayoutToken token = new LayoutToken(text);
        token.setY(y);
        token.setHeight(10);
        return token;
    }
}
