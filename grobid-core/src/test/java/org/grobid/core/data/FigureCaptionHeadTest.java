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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import org.grobid.core.layout.LayoutToken;
import org.grobid.core.utilities.LayoutTokensUtil;

public class FigureCaptionHeadTest {

    private static List<LayoutToken> tokens(String... texts) {
        List<LayoutToken> tokens = new ArrayList<>();
        for (String text : texts) {
            tokens.add(new LayoutToken(text));
        }
        return tokens;
    }

    @Test
    public void dropsTheHeadAndItsPunctuation() {
        List<LayoutToken> caption = tokens("Figure", " ", "1", ".", " ", "The", " ", "J", " ", "domain");
        List<LayoutToken> result = Figure.withoutLeadingHead(caption, "Figure 1 ");
        assertEquals("The J domain", LayoutTokensUtil.toText(result));
    }

    @Test
    public void matchesAcrossSpacingAndPunctuationDifferences() {
        List<LayoutToken> caption = tokens("Fig", ".", "2", ":", " ", "Results");
        List<LayoutToken> result = Figure.withoutLeadingHead(caption, "Fig. 2 .");
        assertEquals("Results", LayoutTokensUtil.toText(result));
    }

    @Test
    public void keepsTheCaptionWhenItDoesNotStartWithTheHead() {
        List<LayoutToken> caption = tokens("Figure", " ", "2", " ", "shows");
        assertSame(caption, Figure.withoutLeadingHead(caption, "Figure 1"));
    }

    @Test
    public void keepsTheCaptionWhenATokenRunsPastTheHead() {
        // "1hTid" is one token: cutting inside it would lose text
        List<LayoutToken> caption = tokens("Figure", "1hTid", " ", "modulates");
        assertSame(caption, Figure.withoutLeadingHead(caption, "Figure 1"));
    }

    @Test
    public void keepsTheCaptionWhenOnlyTheHeadIsThere() {
        List<LayoutToken> caption = tokens("Figure", " ", "3", ".");
        assertSame(caption, Figure.withoutLeadingHead(caption, "Figure 3"));
    }

    @Test
    public void keepsTheCaptionWithoutAHead() {
        List<LayoutToken> caption = tokens("Results", " ", "of");
        assertSame(caption, Figure.withoutLeadingHead(caption, null));
        assertSame(caption, Figure.withoutLeadingHead(caption, " . "));
    }
}
