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

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;

import org.grobid.core.layout.LayoutToken;

/**
 * The words as printed in a document, to tell whether a hyphen at the end of a line splits a word or belongs to it:
 * the same word is often printed on one line elsewhere in the document. This does not depend on the language.
 * The case is ignored. The words are collected at the first question, most documents never need them.
 */
public class DocumentWords {
    private final List<LayoutToken> tokens;
    private Set<String> words = null;
    private Set<String> hyphenated = null;

    public DocumentWords(List<LayoutToken> tokens) {
        this.tokens = tokens;
    }

    /** Whether the document prints the two parts as one word, without a hyphen. */
    public boolean hasJoined(String left, String right) {
        collect();
        return words.contains(normalize(left + right));
    }

    /** Whether the document prints the two parts on one line with a hyphen in between. */
    public boolean hasHyphenated(String left, String right) {
        collect();
        return hyphenated.contains(normalize(left + "-" + right));
    }

    private void collect() {
        if (words != null) {
            return;
        }
        Set<String> foundWords = new HashSet<>();
        Set<String> foundHyphenated = new HashSet<>();
        if (tokens != null) {
            // the last token that is not a space or a new line
            LayoutToken previous = null;
            for (int i = 0; i < tokens.size(); i++) {
                LayoutToken token = tokens.get(i);
                if (token.getText() == null || LayoutTokensUtil.isWhitespaceToken(token)) {
                    continue;
                }
                if (StringUtils.isAlpha(token.getText())) {
                    boolean beforeHyphen = i + 1 < tokens.size() && isHyphen(tokens.get(i + 1));
                    // the two halves of a split word are not words
                    if (!beforeHyphen && !isHyphen(previous)) {
                        foundWords.add(normalize(token.getText()));
                    }
                    if (beforeHyphen
                            && i + 2 < tokens.size()
                            && StringUtils.isAlpha(tokens.get(i + 2).getText())
                            && LayoutTokensUtil.isOnSameLine(tokens.get(i + 1), tokens.get(i + 2))) {
                        foundHyphenated.add(normalize(token.getText() + "-" + tokens.get(i + 2).getText()));
                    }
                }
                previous = token;
            }
        }
        hyphenated = foundHyphenated;
        words = foundWords;
    }

    private static boolean isHyphen(LayoutToken token) {
        return token != null && "-".equals(token.getText());
    }

    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT);
    }
}
