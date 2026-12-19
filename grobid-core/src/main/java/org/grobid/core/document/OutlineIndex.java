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
package org.grobid.core.document;

import java.text.Normalizer;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Exact lookup of a section title in the PDF outline (bookmarks), giving the depth of the outline
 * entry that carries the same title.
 *
 * The outline comes straight from the PDF and cannot be trusted: it can be huge, absurdly deep,
 * unrelated to the document, or carry megabyte-long titles. So this class does the least possible
 * with it:
 * <ul>
 *   <li>an outline beyond {@link #MAX_ENTRIES} entries or {@link #MAX_DEPTH} levels is ignored as
 *   a whole, and a title beyond {@link #MAX_LABEL_LENGTH} characters is never indexed;</li>
 *   <li>titles are compared for equality on a normalised key (see {@link #key(String)}), there is
 *   no similarity scoring;</li>
 *   <li>a title carried by entries at different depths is ambiguous and never matches.</li>
 * </ul>
 * Building the index is one iterative pass over the outline, a lookup is one hash access.
 */
public class OutlineIndex {

    /** Maximum number of entries an outline may have to be used at all. */
    public static final int MAX_ENTRIES = 10000;

    /** Maximum nesting depth an outline may have to be used at all. */
    public static final int MAX_DEPTH = 32;

    /** Maximum length, in characters, of a title that can be matched. */
    public static final int MAX_LABEL_LENGTH = 500;

    /** Returned by {@link #depthOf(String)} when no outline entry carries the title. */
    public static final int NOT_FOUND = -1;

    /** Returned by {@link #depthOf(String)} when entries at different depths carry the title. */
    public static final int AMBIGUOUS = -2;

    private static final OutlineIndex EMPTY = new OutlineIndex(Collections.emptyMap());

    // normalised title -> depth of the entries carrying it, or AMBIGUOUS
    private final Map<String, Integer> depthByKey;

    private OutlineIndex(Map<String, Integer> depthByKey) {
        this.depthByKey = depthByKey;
    }

    /**
     * Index the entries below {@code root}. The children of the root are at depth 1. Returns an
     * empty index when there is no outline or when it exceeds the size limits.
     */
    public static OutlineIndex of(DocumentNode root) {
        if (root == null || root.getChildren() == null) {
            return EMPTY;
        }

        Map<String, Integer> depthByKey = new HashMap<>();
        Deque<DocumentNode> nodes = new ArrayDeque<>();
        Deque<Integer> depths = new ArrayDeque<>();
        nodes.push(root);
        depths.push(0);
        int nbEntries = 0;

        while (!nodes.isEmpty()) {
            DocumentNode node = nodes.pop();
            int depth = depths.pop();

            if (depth > 0) {
                // the entry count also stops a hand-built tree that would contain a cycle
                if (++nbEntries > MAX_ENTRIES || depth > MAX_DEPTH) {
                    return EMPTY;
                }
                String key = key(node.getLabel());
                if (key != null) {
                    Integer known = depthByKey.get(key);
                    if (known == null) {
                        depthByKey.put(key, depth);
                    } else if (known != depth) {
                        depthByKey.put(key, AMBIGUOUS);
                    }
                }
            }

            List<DocumentNode> children = node.getChildren();
            if (children != null) {
                for (DocumentNode child : children) {
                    if (child != null) {
                        nodes.push(child);
                        depths.push(depth + 1);
                    }
                }
            }
        }
        return depthByKey.isEmpty() ? EMPTY : new OutlineIndex(depthByKey);
    }

    public boolean isEmpty() {
        return depthByKey.isEmpty();
    }

    /**
     * Depth of the outline entries carrying exactly this title (after normalisation), or
     * {@link #NOT_FOUND}, or {@link #AMBIGUOUS} when the title appears at several depths.
     */
    public int depthOf(String title) {
        String key = key(title);
        if (key == null) {
            return NOT_FOUND;
        }
        Integer depth = depthByKey.get(key);
        return depth == null ? NOT_FOUND : depth;
    }

    /**
     * Comparison key of a title: its letters and digits only, in lower case, after Unicode
     * compatibility normalisation. Two titles match when their keys are equal. Dropping everything
     * else absorbs the only differences expected between a bookmark and the same title in the
     * page text: spacing (including non-breaking spaces), soft and line-break hyphens, the
     * separator after a section number ("2.1|Title", "2.1. Title", "2.1 Title"), ligatures and
     * letter case.
     *
     * @return the key, or null when the title is missing, too long or has no letter or digit
     */
    static String key(String title) {
        if (title == null || title.length() > MAX_LABEL_LENGTH) {
            return null;
        }
        String normalised = Normalizer.normalize(title, Normalizer.Form.NFKC);
        StringBuilder key = new StringBuilder(normalised.length());
        for (int i = 0; i < normalised.length();) {
            int codePoint = normalised.codePointAt(i);
            if (Character.isLetterOrDigit(codePoint)) {
                key.appendCodePoint(Character.toLowerCase(codePoint));
            }
            i += Character.charCount(codePoint);
        }
        return key.length() == 0 ? null : key.toString();
    }
}
