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
package org.grobid.core.lang.impl;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.github.lfoppiano.blingfire.BlingFire;

import org.grobid.core.lang.Language;
import org.grobid.core.lang.SentenceDetector;
import org.grobid.core.utilities.OffsetPosition;
import org.grobid.core.utilities.SentenceUtilities;

/**
 * Implementation of sentence segmentation via Microsoft BlingFire.
 * Uses the built-in default model (no external sbd.bin file required).
 * BlingFire's sentence segmentation is language-agnostic.
 *
 * Sentence positions come from BlingFire's native offsets rather than from searching the returned
 * sentence strings in the input: BlingFire normalises the sentence text (e.g. a line break inside a
 * sentence becomes a space), so the returned strings are not always substrings of the input.
 */
public class BlingFireSentenceDetector implements SentenceDetector {

    /** Handle 0 selects BlingFire's built-in default sentence model. */
    private static final long DEFAULT_MODEL = 0L;

    @Override
    public List<OffsetPosition> detect(String text) {
        return detect(text, new Language(Language.EN));
    }

    @Override
    public List<OffsetPosition> detect(String text, Language lang) {
        if (text == null || text.isEmpty()) {
            return new ArrayList<>();
        }

        List<BlingFire.TokenWithOffset> sentences = BlingFire.textToSentencesWithOffsets(text, DEFAULT_MODEL);
        if (sentences.isEmpty()) {
            return new ArrayList<>();
        }

        // BlingFire offsets are UTF-8 byte offsets, the end offset being the last byte of the sentence
        int[] byteToChar = utf8ByteToCharIndex(text);
        List<OffsetPosition> result = new ArrayList<>();
        for (BlingFire.TokenWithOffset sentence : sentences) {
            int startByte = sentence.getStartOffset();
            int lastByte = sentence.getEndOffset();
            if (startByte < 0 || lastByte < startByte || lastByte >= byteToChar.length) {
                throw new IllegalStateException("BlingFire returned an invalid sentence offset ["
                        + startByte
                        + ", "
                        + lastByte
                        + "] for a text of "
                        + byteToChar.length
                        + " UTF-8 bytes");
            }
            int start = byteToChar[startByte];
            int lastChar = byteToChar[lastByte];
            int end = lastChar + Character.charCount(text.codePointAt(lastChar));
            result.add(new OffsetPosition(start, end));
        }

        // drop any empty/whitespace-only span and trim residual whitespace, consistent with the other segmenters
        return SentenceUtilities.trimAndFilterSentenceOffsets(text, result);
    }

    /**
     * Map each byte of the UTF-8 encoding of the text, as produced by {@code String.getBytes(UTF_8)}, to the
     * UTF-16 index of the character it belongs to. A lone surrogate is encoded by the JDK as a single
     * replacement byte.
     */
    static int[] utf8ByteToCharIndex(String text) {
        int byteLength = text.getBytes(StandardCharsets.UTF_8).length;
        int[] byteToChar = new int[byteLength];
        int b = 0;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int charCount = Character.charCount(cp);
            int nBytes;
            if (cp < 0x80 || (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE)) {
                nBytes = 1;
            } else if (cp < 0x800) {
                nBytes = 2;
            } else if (cp < 0x10000) {
                nBytes = 3;
            } else {
                nBytes = 4;
            }
            for (int k = 0; k < nBytes; k++) {
                byteToChar[b++] = i;
            }
            i += charCount;
        }
        return byteToChar;
    }
}
