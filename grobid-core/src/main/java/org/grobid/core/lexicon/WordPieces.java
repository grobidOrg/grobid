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

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.Normalizer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import org.grobid.core.exceptions.GrobidResourceException;

/**
 * Word pieces of a multilingual tokenizer with their log probabilities (unigram language model). They tell how
 * plausible a character sequence is as a word, in many languages and also for words that no lexicon lists.
 * There is no neural model involved, only the vocabulary.
 */
public class WordPieces {
    // marks the beginning of a word
    private static final char WORD_START = '\u2581';
    // same penalty as sentencepiece for a character without a piece
    private static final double UNKNOWN_PENALTY = 10.0;

    private final Map<String, Float> pieces;
    private final int maxLength;
    private final double unknownScore;

    WordPieces(Map<String, Float> pieces) {
        this.pieces = pieces;
        int longest = 1;
        double lowest = 0.0;
        for (Map.Entry<String, Float> piece : pieces.entrySet()) {
            longest = Math.max(longest, piece.getKey().length());
            lowest = Math.min(lowest, piece.getValue());
        }
        this.maxLength = longest;
        this.unknownScore = lowest - UNKNOWN_PENALTY;
    }

    /**
     * @param file one piece per line, with its log probability after a tab
     */
    public static WordPieces load(File file) {
        Map<String, Float> pieces = new HashMap<>();
        try (BufferedReader reader = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
            String line;
            while ((line = reader.readLine()) != null) {
                int tab = line.indexOf('\t');
                pieces.put(line.substring(0, tab), Float.valueOf(line.substring(tab + 1)));
            }
        } catch (IOException | RuntimeException e) {
            throw new GrobidResourceException("Cannot read the word pieces " + file.getAbsolutePath(), e);
        }
        return new WordPieces(pieces);
    }

    /**
     * Whether the two parts are more likely one word than two. The second part must not be a word itself:
     * a name with a hyphen often ends with a frequent short word (Yuseong-gu, Bunkyo-ku, Gif-sur-Yvette), and the
     * probabilities alone would join it.
     */
    public boolean isOneWord(String left, String right) {
        String first = Normalizer.normalize(left, Normalizer.Form.NFKC);
        String second = Normalizer.normalize(right, Normalizer.Form.NFKC);
        if (pieces.containsKey(WORD_START + second)) {
            return false;
        }
        return score(WORD_START + first + second) > score(WORD_START + first + WORD_START + second);
    }

    /** The log probability of the best segmentation in pieces. */
    private double score(String text) {
        double[] best = new double[text.length() + 1];
        Arrays.fill(best, Double.NEGATIVE_INFINITY);
        best[0] = 0.0;
        for (int start = 0; start < text.length(); start++) {
            int lastEnd = Math.min(text.length(), start + maxLength);
            for (int end = start + 1; end <= lastEnd; end++) {
                Float piece = pieces.get(text.substring(start, end));
                if (piece == null && end > start + 1) {
                    continue;
                }
                double score = best[start] + (piece == null ? unknownScore : piece);
                best[end] = Math.max(best[end], score);
            }
        }
        return best[text.length()];
    }
}
