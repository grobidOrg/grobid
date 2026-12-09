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
import static org.hamcrest.CoreMatchers.not;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.startsWith;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import org.grobid.core.layout.BoundingBox;
import org.grobid.core.layout.LayoutToken;

/**
 * {@link BoundingBoxCalculator} merges consecutive tokens into line boxes: a token joins the box of the
 * previous token when it is on the same page, starts at most EPS_X = 15 after the end of the previous
 * token (and not before its start), and when the top and the bottom of the two tokens differ by less
 * than EPS_Y = 4. The coordinates used here are exactly representable as double.
 */
public class BoundingBoxCalculatorTest {

    private static LayoutToken token(String text, int page, double x, double y, double width, double height) {
        LayoutToken token = new LayoutToken(text);
        token.setPage(page);
        token.setX(x);
        token.setY(y);
        token.setWidth(width);
        token.setHeight(height);
        return token;
    }

    /** A token on page 1, 10 high. */
    private static LayoutToken token(String text, double x, double y, double width) {
        return token(text, 1, x, y, width, 10);
    }

    private static BoundingBox box(int page, double x1, double y1, double x2, double y2) {
        return BoundingBox.fromTwoPoints(page, x1, y1, x2, y2);
    }

    // calculate

    @Test
    public void calculate_null_shouldReturnEmptyList() {
        assertThat(BoundingBoxCalculator.calculate(null), is(empty()));
    }

    @Test
    public void calculate_emptyList_shouldReturnEmptyList() {
        assertThat(BoundingBoxCalculator.calculate(new ArrayList<>()), is(empty()));
    }

    @Test
    public void calculate_singleToken_shouldReturnTokenBox() {
        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(Arrays.asList(token("Hello", 3, 10, 100, 20, 10)));

        assertThat(boxes, hasSize(1));
        assertThat(boxes.get(0), is(box(3, 10, 100, 30, 110)));
    }

    @Test
    public void calculate_tokensOnOneLine_shouldBeMergedIntoOneBox() {
        List<LayoutToken> tokens = Arrays.asList(
                token("Hello", 10, 100, 20),
                token(" ", 30, 100, 3),
                token("big", 33, 100, 12),
                token(" ", 45, 100, 3),
                token("world", 48, 100, 22));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(1));
        assertThat(boxes.get(0), is(box(1, 10, 100, 70, 110)));
    }

    /** The merged box covers the highest top and the lowest bottom of the tokens of the line. */
    @Test
    public void calculate_tokensOfDifferentHeightsOnOneLine_shouldReturnEnclosingBox() {
        List<LayoutToken> tokens = Arrays.asList(
                token("x", 1, 10, 100, 20, 10),
                token("2", 1, 30, 98, 5, 9),
                token("y", 1, 35, 101, 20, 9.5));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(1));
        assertThat(boxes.get(0), is(box(1, 10, 98, 55, 110.5)));
    }

    @Test
    public void calculate_horizontalGapJustUnderEpsX_shouldMerge() {
        // the first token ends at x = 30, the second one starts 14.5 further
        List<LayoutToken> tokens = Arrays.asList(token("Hello", 10, 100, 20), token("world", 44.5, 100, 20));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(1));
        assertThat(boxes.get(0), is(box(1, 10, 100, 64.5, 110)));
    }

    /** The threshold is strict: a gap of exactly EPS_X starts a new box. */
    @Test
    public void calculate_horizontalGapEqualToEpsX_shouldNotMerge() {
        List<LayoutToken> tokens = Arrays.asList(token("Hello", 10, 100, 20), token("world", 45, 100, 20));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(2));
        assertThat(boxes.get(0), is(box(1, 10, 100, 30, 110)));
        assertThat(boxes.get(1), is(box(1, 45, 100, 65, 110)));
    }

    @Test
    public void calculate_horizontalGapJustOverEpsX_shouldNotMerge() {
        List<LayoutToken> tokens = Arrays.asList(token("Hello", 10, 100, 20), token("world", 45.5, 100, 20));

        assertThat(BoundingBoxCalculator.calculate(tokens), hasSize(2));
    }

    /** The gap is measured from the previous token, not from the start of the merged box. */
    @Test
    public void calculate_chainOfTokensEachWithinEpsX_shouldMergeAll() {
        List<LayoutToken> tokens = Arrays.asList(
                token("one", 10, 100, 20),
                token("two", 40, 100, 20),
                token("three", 70, 100, 20),
                token("four", 100, 100, 20));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(1));
        assertThat(boxes.get(0), is(box(1, 10, 100, 120, 110)));
    }

    /** A token overlapping the previous one horizontally (negative gap) still belongs to the same box. */
    @Test
    public void calculate_tokenOverlappingPreviousOne_shouldMerge() {
        List<LayoutToken> tokens = Arrays.asList(token("Hello", 10, 100, 20), token("world", 25, 100, 20));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(1));
        assertThat(boxes.get(0), is(box(1, 10, 100, 45, 110)));
    }

    /** A token starting on the left of the previous one does not follow it, even at the same height. */
    @Test
    public void calculate_tokenStartingBeforePreviousOne_shouldNotMerge() {
        List<LayoutToken> tokens = Arrays.asList(token("world", 40, 100, 20), token("Hello", 10, 100, 20));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(2));
        assertThat(boxes.get(0), is(box(1, 40, 100, 60, 110)));
        assertThat(boxes.get(1), is(box(1, 10, 100, 30, 110)));
    }

    @Test
    public void calculate_verticalShiftJustUnderEpsY_shouldMerge() {
        List<LayoutToken> tokens = Arrays.asList(token("Hello", 10, 100, 20), token("world", 35, 103.5, 20));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(1));
        assertThat(boxes.get(0), is(box(1, 10, 100, 55, 113.5)));
    }

    /** The threshold is strict: a vertical shift of exactly EPS_Y starts a new box. */
    @Test
    public void calculate_verticalShiftEqualToEpsY_shouldNotMerge() {
        List<LayoutToken> tokens = Arrays.asList(token("Hello", 10, 100, 20), token("world", 35, 104, 20));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(2));
        assertThat(boxes.get(0), is(box(1, 10, 100, 30, 110)));
        assertThat(boxes.get(1), is(box(1, 35, 104, 55, 114)));
    }

    @Test
    public void calculate_verticalShiftUpwardsEqualToEpsY_shouldNotMerge() {
        List<LayoutToken> tokens = Arrays.asList(token("Hello", 10, 100, 20), token("world", 35, 96, 20));

        assertThat(BoundingBoxCalculator.calculate(tokens), hasSize(2));
    }

    /** Same top, but the bottoms differ: the bottom is compared with the same EPS_Y threshold as the top. */
    @Test
    public void calculate_sameTopAndBottomDifferenceAroundEpsY_shouldMergeOnlyUnderThreshold() {
        List<LayoutToken> justUnder = Arrays.asList(
                token("Hello", 1, 10, 100, 20, 10),
                token("world", 1, 35, 100, 20, 13.5));
        List<LayoutToken> equal = Arrays.asList(
                token("Hello", 1, 10, 100, 20, 10),
                token("world", 1, 35, 100, 20, 14));

        assertThat(BoundingBoxCalculator.calculate(justUnder), hasSize(1));
        assertThat(BoundingBoxCalculator.calculate(equal), hasSize(2));
    }

    @Test
    public void calculate_lineChange_shouldReturnOneBoxPerLine() {
        List<LayoutToken> tokens = Arrays.asList(
                token("First", 10, 100, 20),
                token("line", 35, 100, 20),
                token("second", 10, 112, 25),
                token("line", 40, 112, 20));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(2));
        assertThat(boxes.get(0), is(box(1, 10, 100, 55, 110)));
        assertThat(boxes.get(1), is(box(1, 10, 112, 60, 122)));
    }

    /** Tokens at the same position of two consecutive pages are never merged. */
    @Test
    public void calculate_pageChange_shouldReturnOneBoxPerPage() {
        List<LayoutToken> tokens = Arrays.asList(
                token("end", 1, 10, 100, 20, 10),
                token("start", 2, 32, 100, 20, 10));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(2));
        assertThat(boxes.get(0), is(box(1, 10, 100, 30, 110)));
        assertThat(boxes.get(1), is(box(2, 32, 100, 52, 110)));
    }

    /** Tokens without width or without height are dropped before the grouping and do not break a line. */
    @Test
    public void calculate_zeroSizeTokensInsideLine_shouldBeIgnored() {
        List<LayoutToken> tokens = Arrays.asList(
                token("Hello", 1, 10, 100, 20, 10),
                token("\n", 1, 500, 700, 0, 10),
                token(" ", 1, 500, 700, 3, 0),
                token("world", 1, 35, 100, 20, 10));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(1));
        assertThat(boxes.get(0), is(box(1, 10, 100, 55, 110)));
    }

    @Test
    public void calculate_zeroSizeFirstToken_shouldStartFromFirstSizedToken() {
        List<LayoutToken> tokens = Arrays.asList(
                token(" ", 1, 500, 700, 0, 0),
                token("Hello", 1, 10, 100, 20, 10),
                token("world", 1, 35, 100, 20, 10));

        List<BoundingBox> boxes = BoundingBoxCalculator.calculate(tokens);

        assertThat(boxes, hasSize(1));
        assertThat(boxes.get(0), is(box(1, 10, 100, 55, 110)));
    }

    @Test
    public void calculate_onlyZeroSizeTokens_shouldReturnEmptyList() {
        List<LayoutToken> tokens = Arrays.asList(
                token("a", 1, 10, 100, 0, 10),
                token("b", 1, 35, 100, 20, 0));

        assertThat(BoundingBoxCalculator.calculate(tokens), is(empty()));
    }

    /** Tokens created from text only have no size, so they do not produce any box. */
    @Test
    public void calculate_tokensWithoutCoordinates_shouldReturnEmptyList() {
        List<LayoutToken> tokens = Arrays
                .asList(new LayoutToken("Hello"), new LayoutToken(" "), new LayoutToken("world"));

        assertThat(BoundingBoxCalculator.calculate(tokens), is(empty()));
    }

    @Test
    public void calculate_shouldNotModifyInputList() {
        List<LayoutToken> tokens = new ArrayList<>(Arrays.asList(
                token("Hello", 1, 10, 100, 20, 10),
                token(" ", 1, 30, 100, 0, 0),
                token("world", 1, 35, 100, 20, 10)));

        BoundingBoxCalculator.calculate(tokens);

        assertThat(tokens, hasSize(3));
    }

    // calculateOneBox

    @Test
    public void calculateOneBox_null_shouldReturnNull() {
        assertThat(BoundingBoxCalculator.calculateOneBox(null), is(nullValue()));
        assertThat(BoundingBoxCalculator.calculateOneBox(null, true), is(nullValue()));
        assertThat(BoundingBoxCalculator.calculateOneBox(null, false), is(nullValue()));
    }

    @Test
    public void calculateOneBox_emptyList_shouldReturnNull() {
        assertThat(BoundingBoxCalculator.calculateOneBox(new ArrayList<>()), is(nullValue()));
        assertThat(BoundingBoxCalculator.calculateOneBox(new ArrayList<>(), true), is(nullValue()));
    }

    @Test
    public void calculateOneBox_tokensWithoutCoordinates_shouldReturnNull() {
        List<LayoutToken> tokens = Arrays
                .asList(new LayoutToken("Hello"), new LayoutToken(" "), new LayoutToken("world"));

        assertThat(BoundingBoxCalculator.calculateOneBox(tokens), is(nullValue()));
        assertThat(BoundingBoxCalculator.calculateOneBox(tokens, true), is(nullValue()));
    }

    @Test
    public void calculateOneBox_singleToken_shouldReturnTokenBox() {
        List<LayoutToken> tokens = Arrays.asList(token("Hello", 3, 10, 100, 20, 10));

        assertThat(BoundingBoxCalculator.calculateOneBox(tokens), is(box(3, 10, 100, 30, 110)));
    }

    /** Unlike calculate(), there is no proximity condition: all the tokens of the page end up in one box. */
    @Test
    public void calculateOneBox_tokensOnSeveralLines_shouldReturnEnclosingBox() {
        List<LayoutToken> tokens = Arrays.asList(
                token("First", 50, 100, 20),
                token("line", 300, 100, 20),
                token("second", 10, 112, 25),
                token("line", 40, 112, 20));

        assertThat(BoundingBoxCalculator.calculateOneBox(tokens), is(box(1, 10, 100, 320, 122)));
        assertThat(BoundingBoxCalculator.calculateOneBox(tokens, true), is(box(1, 10, 100, 320, 122)));
    }

    /** Tokens without page or without width are skipped, wherever they are in the sequence. */
    @Test
    public void calculateOneBox_tokensWithoutCoordinatesMixedIn_shouldBeSkipped() {
        List<LayoutToken> tokens = Arrays.asList(
                new LayoutToken(" "),
                token("Hello", 1, 10, 100, 20, 10),
                token("\n", 1, 500, 700, 0, 10),
                token("ghost", -1, 600, 800, 20, 10),
                token("world", 1, 35, 100, 20, 10));

        assertThat(BoundingBoxCalculator.calculateOneBox(tokens), is(box(1, 10, 100, 55, 110)));
    }

    @Test(expected = IllegalStateException.class)
    public void calculateOneBox_tokensOnDifferentPages_shouldThrowIllegalStateException() {
        List<LayoutToken> tokens = Arrays.asList(
                token("end", 1, 10, 100, 20, 10),
                token("start", 2, 10, 50, 20, 10));

        BoundingBoxCalculator.calculateOneBox(tokens);
    }

    @Test(expected = IllegalStateException.class)
    public void calculateOneBox_tokensOnDifferentPagesNotIgnored_shouldThrowIllegalStateException() {
        List<LayoutToken> tokens = Arrays.asList(
                token("end", 1, 10, 100, 20, 10),
                token("start", 2, 10, 50, 20, 10));

        BoundingBoxCalculator.calculateOneBox(tokens, false);
    }

    /** The page of the first token with coordinates wins: the tokens of the other pages are left out. */
    @Test
    public void calculateOneBox_tokensOnDifferentPagesIgnored_shouldReturnBoxOfFirstPage() {
        List<LayoutToken> tokens = Arrays.asList(
                token("end", 1, 10, 700, 20, 10),
                token("of", 1, 35, 700, 10, 10),
                token("start", 2, 300, 50, 20, 10),
                token("page", 1, 50, 700, 20, 10));

        assertThat(BoundingBoxCalculator.calculateOneBox(tokens, true), is(box(1, 10, 700, 70, 710)));
    }

    // LayoutTokensUtil.getCoordsString / getCoordsStringForOneBox
    // The decimal separator of the coordinates currently follows the JVM default locale, so only the
    // number of boxes and their page prefix are checked here.

    @Test
    public void getCoordsString_twoLinesOnOnePage_shouldReturnTwoBoxesPrefixedByPage() {
        List<LayoutToken> tokens = Arrays.asList(
                token("First", 3, 10, 100, 20, 10),
                token("line", 3, 35, 100, 20, 10),
                token("second", 3, 10, 112, 25, 10),
                token("line", 3, 40, 112, 20, 10));

        String[] boxes = LayoutTokensUtil.getCoordsString(tokens).split(";");

        assertThat(boxes.length, is(2));
        assertThat(boxes[0], startsWith("3,"));
        assertThat(boxes[1], startsWith("3,"));
    }

    @Test
    public void getCoordsString_tokensOnTwoPages_shouldReturnOneBoxPerPage() {
        List<LayoutToken> tokens = Arrays.asList(
                token("end", 7, 10, 700, 20, 10),
                token("start", 8, 10, 50, 20, 10),
                token("page", 8, 35, 50, 20, 10));

        String[] boxes = LayoutTokensUtil.getCoordsString(tokens).split(";");

        assertThat(boxes.length, is(2));
        assertThat(boxes[0], startsWith("7,"));
        assertThat(boxes[1], startsWith("8,"));
    }

    @Test
    public void getCoordsString_singleLine_shouldReturnOneBoxWithoutSeparator() {
        List<LayoutToken> tokens = Arrays.asList(
                token("Hello", 3, 10, 100, 20, 10),
                token("world", 3, 35, 100, 20, 10));

        String coords = LayoutTokensUtil.getCoordsString(tokens);

        assertThat(coords, startsWith("3,"));
        assertThat(coords, not(containsString(";")));
    }

    @Test
    public void getCoordsString_noTokenWithCoordinates_shouldReturnEmptyString() {
        assertThat(LayoutTokensUtil.getCoordsString(new ArrayList<>()), is(""));
        assertThat(LayoutTokensUtil.getCoordsString(Arrays.asList(new LayoutToken("Hello"))), is(""));
        assertThat(LayoutTokensUtil.getCoordsString(null), is(""));
    }

    @Test
    public void getCoordsStringForOneBox_twoLinesOnOnePage_shouldReturnOneBoxPrefixedByPage() {
        List<LayoutToken> tokens = Arrays.asList(
                token("First", 3, 10, 100, 20, 10),
                token("line", 3, 35, 100, 20, 10),
                token("second", 3, 10, 112, 25, 10),
                token("line", 3, 40, 112, 20, 10));

        String coords = LayoutTokensUtil.getCoordsStringForOneBox(tokens);

        assertThat(coords, startsWith("3,"));
        assertThat(coords, not(containsString(";")));
    }

    /** The tokens of another page are ignored rather than raising an exception. */
    @Test
    public void getCoordsStringForOneBox_tokensOnTwoPages_shouldReturnBoxOfFirstPage() {
        List<LayoutToken> tokens = Arrays.asList(
                token("end", 7, 10, 700, 20, 10),
                token("start", 8, 10, 50, 20, 10));

        String coords = LayoutTokensUtil.getCoordsStringForOneBox(tokens);

        assertThat(coords, startsWith("7,"));
        assertThat(coords, not(containsString(";")));
    }

    @Test
    public void getCoordsStringForOneBox_noTokenWithCoordinates_shouldReturnNull() {
        assertThat(LayoutTokensUtil.getCoordsStringForOneBox(new ArrayList<>()), is(nullValue()));
        assertThat(LayoutTokensUtil.getCoordsStringForOneBox(Arrays.asList(new LayoutToken("Hello"))), is(nullValue()));
        assertThat(LayoutTokensUtil.getCoordsStringForOneBox(null), is(nullValue()));
    }
}
