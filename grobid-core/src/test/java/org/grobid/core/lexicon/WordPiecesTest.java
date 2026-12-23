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
package org.grobid.core.lexicon;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

import org.grobid.core.exceptions.GrobidResourceException;

public class WordPiecesTest {
    private static WordPieces pieces() {
        Map<String, Float> pieces = new HashMap<>();
        pieces.put("\u2581", -4f);
        pieces.put("\u2581gro", -6f);
        pieces.put("nin", -6f);
        pieces.put("gen", -5f);
        pieces.put("\u2581gu", -7f);
        pieces.put("gu", -5f);
        return new WordPieces(pieces);
    }

    @Test
    public void testIsOneWord_joinedIsMoreLikely_shouldBeTrue() {
        // the word costs one more piece when the second part starts a new word
        assertThat(pieces().isOneWord("gronin", "gen"), is(true));
    }

    @Test
    public void testIsOneWord_secondPartIsAWord_shouldBeFalse() {
        // the joined form is more likely here too, but "gu" is a word
        assertThat(pieces().isOneWord("gronin", "gu"), is(false));
    }

    @Test
    public void testIsOneWord_unknownCharacters_shouldNotFail() {
        assertThat(pieces().isOneWord("жж", "gen"), is(true));
    }

    @Test(expected = GrobidResourceException.class)
    public void testLoad_missingFile_shouldFail() {
        WordPieces.load(new File("no-such-file.pieces"));
    }
}
