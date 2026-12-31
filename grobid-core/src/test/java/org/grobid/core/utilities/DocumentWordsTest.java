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

import java.util.Arrays;

import org.junit.Test;

public class DocumentWordsTest {

    @Test
    public void testJoinedWord_ignoresCase() {
        DocumentWords words = words("the", " ", "UNIVERSITY", " ", "of");
        assertThat(words.hasJoined("Univer", "sity"), is(true));
        assertThat(words.hasHyphenated("Univer", "sity"), is(false));
    }

    @Test
    public void testHalvesOfSplitWords_areNotWords() {
        // neither half counts, and a hyphen at the end of a line is no evidence either way
        DocumentWords words = words("a", " ", "neuro", "-", "\n", "logical", " ", "b");
        assertThat(words.hasJoined("neu", "ro"), is(false));
        assertThat(words.hasJoined("logi", "cal"), is(false));
        assertThat(words.hasJoined("neuro", "logical"), is(false));
        assertThat(words.hasHyphenated("neuro", "logical"), is(false));
    }

    @Test
    public void testHyphenatedWord_onOneLine() {
        DocumentWords words = words("in", " ", "Yuseong", "-", "gu", ",");
        assertThat(words.hasHyphenated("Yuseong", "gu"), is(true));
        assertThat(words.hasJoined("Yuseong", "gu"), is(false));
    }

    @Test
    public void testNoTokens() {
        assertThat(new DocumentWords(null).hasJoined("a", "b"), is(false));
        assertThat(new DocumentWords(null).hasHyphenated("a", "b"), is(false));
    }

    private static DocumentWords words(String... texts) {
        return new DocumentWords(LayoutTokensUtil.getLayoutTokensForTokenizedText(Arrays.asList(texts)));
    }
}
