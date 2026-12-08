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
import static org.hamcrest.MatcherAssert.assertThat;

import org.junit.Test;

/**
 * {@link UnicodeUtil#normaliseTextAndRemoveSpaces(String)} is applied by the trainers to the token column
 * of the feature files and to the tokens of the annotated TEI, so that both sides can be aligned: the
 * token is normalised as by {@link UnicodeUtil#normaliseText(String)}, then spaces and new lines are
 * removed.
 */
public class UnicodeUtilNormaliseSpacesTest {

    /** Tokens of a feature file are already normalised and have no space: nothing changes. */
    @Test
    public void normaliseTextAndRemoveSpaces_plainTokens_shouldBeUnchanged() {
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("Abstract"), is("Abstract"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("e-mail:"), is("e-mail:"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("(2019)"), is("(2019)"));
        assertThat(
                UnicodeUtil.normaliseTextAndRemoveSpaces("10.1016/j.cell.2020.01.001"),
                is("10.1016/j.cell.2020.01.001"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("Müller"), is("Müller"));
    }

    @Test
    public void normaliseTextAndRemoveSpaces_emptyString_shouldReturnEmptyString() {
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces(""), is(""));
    }

    @Test
    public void normaliseTextAndRemoveSpaces_spaces_shouldBeRemoved() {
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a b"), is("ab"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces(" Abstract "), is("Abstract"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("et  al."), is("etal."));
    }

    @Test
    public void normaliseTextAndRemoveSpaces_newLines_shouldBeRemoved() {
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a\nb"), is("ab"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("Abstract\n"), is("Abstract"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a\r\nb"), is("ab"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a\rb"), is("ab"));
    }

    @Test
    public void normaliseTextAndRemoveSpaces_onlySpacesAndNewLines_shouldReturnEmptyString() {
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces(" "), is(""));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("\n"), is(""));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces(" \n \n"), is(""));
    }

    /** The Unicode spaces are first normalised to a simple space, so they are removed too. */
    @Test
    public void normaliseTextAndRemoveSpaces_unicodeSpacesAndTabulation_shouldBeRemoved() {
        // no-break space, thin space, narrow no-break space, ideographic space
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a b"), is("ab"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a b"), is("ab"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a b"), is("ab"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a　b"), is("ab"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a\tb"), is("ab"));
    }

    /** The Unicode line breaks are first normalised to a line feed, so they are removed too. */
    @Test
    public void normaliseTextAndRemoveSpaces_unicodeLineBreaks_shouldBeRemoved() {
        // form feed, line tabulation, next line
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a\fb"), is("ab"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a\u000Bb"), is("ab"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a\u0085b"), is("ab"));
    }

    @Test
    public void normaliseTextAndRemoveSpaces_unicodeDashes_shouldBecomeHyphenMinus() {
        // en dash, em dash, minus sign, non-breaking hyphen
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("12–34"), is("12-34"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a—b"), is("a-b"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("−5"), is("-5"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("state‑of"), is("state-of"));
    }

    @Test
    public void normaliseTextAndRemoveSpaces_bulletsLinesAndParentheses_shouldBeNormalised() {
        // black circle, fullwidth low line, divides, fullwidth parentheses
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("●"), is("•"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a＿b"), is("a_b"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a∣b"), is("a|b"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("（2019）"), is("(2019)"));
    }

    /** As in normaliseText, a middle dot inside a word is kept and an isolated one becomes a bullet. */
    @Test
    public void normaliseTextAndRemoveSpaces_middleDot_shouldFollowNormaliseTextRule() {
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("intel·ligència"), is("intel·ligència"));
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("·"), is("•"));
    }

    /**
     * The normalisation comes before the removal of the spaces: a middle dot surrounded by spaces is a
     * bullet, although it ends up between two letters in the result.
     */
    @Test
    public void normaliseTextAndRemoveSpaces_middleDotBetweenSpaces_shouldBecomeBulletBeforeSpacesAreRemoved() {
        assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces("a · b"), is("a•b"));
    }

    @Test
    public void normaliseTextAndRemoveSpaces_severalNormalisationsInOneToken_shouldAllApply() {
        assertThat(
                UnicodeUtil.normaliseTextAndRemoveSpaces("（pp. 12–34）\n"),
                is("(pp.12-34)"));
    }

    /** Without space to remove, the result is the one of normaliseText. */
    @Test
    public void normaliseTextAndRemoveSpaces_tokenWithoutSpace_shouldBeSameAsNormaliseText() {
        String[] tokens = {"Abstract", "12–34", "●", "CuSO4·5H2O", "（a）", "a＿b"};
        for (String token : tokens) {
            assertThat(UnicodeUtil.normaliseTextAndRemoveSpaces(token), is(UnicodeUtil.normaliseText(token)));
        }
    }
}
