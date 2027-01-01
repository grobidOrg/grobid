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
package org.grobid.core.document

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class OutlineIndexTest {
    // root -> title -> { methods -> data , results -> findings }
    private fun articleOutline(): DocumentNode {
        val root = DocumentNode()
        val title = DocumentNode("Some Article Title", null)
        val methods = DocumentNode("2 Methods", null)
        val data = DocumentNode("2.1 Data", null)
        val results = DocumentNode("3 Results", null)
        val findings = DocumentNode("3.1 Findings", null)
        root.addChild(title)
        title.addChild(methods)
        methods.addChild(data)
        title.addChild(results)
        results.addChild(findings)
        return root
    }

    @Test
    fun testDepthOf_childrenOfTheRootAreDepth1() {
        val index = OutlineIndex.of(articleOutline())

        assertEquals(1, index.depthOf("Some Article Title"))
        assertEquals(2, index.depthOf("2 Methods"))
        assertEquals(3, index.depthOf("2.1 Data"))
        assertEquals(3, index.depthOf("3.1 Findings"))
    }

    @Test
    fun testDepthOf_onlyTheSameTitleMatches() {
        val index = OutlineIndex.of(articleOutline())

        // no partial, approximate or number-less match
        assertEquals(OutlineIndex.NOT_FOUND, index.depthOf("Methods"))
        assertEquals(OutlineIndex.NOT_FOUND, index.depthOf("2 Method"))
        assertEquals(OutlineIndex.NOT_FOUND, index.depthOf("2 Methods and materials"))
        assertEquals(OutlineIndex.NOT_FOUND, index.depthOf("Nonexistent section"))
        assertEquals(OutlineIndex.NOT_FOUND, index.depthOf(null))
        assertEquals(OutlineIndex.NOT_FOUND, index.depthOf(" - "))
    }

    @Test
    fun testDepthOf_ignoresSpacingPunctuationCaseAndLigatures() {
        // Outline labels from pdfalto carry non-breaking spaces, soft hyphens and '|' number
        // separators; the section head produced from LayoutTokens has none of these.
        val root = DocumentNode()
        root.addChild(DocumentNode("4.1 Extraction\u00A0and\u00A0isolation", null))
        root.addChild(DocumentNode("2.2.1|Synthesis of tert-\u00ADButoxy acetic acid", null))
        root.addChild(DocumentNode("1|INTRODUCTION", null))
        root.addChild(DocumentNode("3 Classification", null))
        val index = OutlineIndex.of(root)

        assertEquals(1, index.depthOf("4.1 Extraction and isolation"))
        assertEquals(1, index.depthOf("2.2.1 Synthesis of tert-Butoxy acetic acid"))
        assertEquals(1, index.depthOf("1. Introduction"))
        assertEquals(1, index.depthOf("3 Classi\uFB01cation"))
    }

    @Test
    fun testDepthOf_titleAtSeveralDepthsIsAmbiguous() {
        val root = DocumentNode()
        val study1 = DocumentNode("Study 1", null)
        val study2 = DocumentNode("Study 2", null)
        root.addChild(study1)
        root.addChild(study2)
        // same title at the same depth: the depth is still certain
        study1.addChild(DocumentNode("Method", null))
        study2.addChild(DocumentNode("Method", null))
        // same title at two depths: it cannot be told which entry a head corresponds to
        root.addChild(DocumentNode("Results", null))
        study2.addChild(DocumentNode("Results", null))
        val index = OutlineIndex.of(root)

        assertEquals(2, index.depthOf("Method"))
        assertEquals(OutlineIndex.AMBIGUOUS, index.depthOf("Results"))
    }

    @Test
    fun testOf_noOutline_isEmpty() {
        assertTrue(OutlineIndex.of(null).isEmpty)
        assertTrue(OutlineIndex.of(DocumentNode()).isEmpty)
        assertFalse(OutlineIndex.of(articleOutline()).isEmpty)
    }

    @Test
    fun testOf_tooManyEntries_isEmpty() {
        val root = DocumentNode()
        for (i in 0..OutlineIndex.MAX_ENTRIES) {
            root.addChild(DocumentNode("Section $i", null))
        }

        assertTrue(OutlineIndex.of(root).isEmpty)
    }

    @Test
    fun testOf_tooDeep_isEmpty() {
        val root = DocumentNode()
        var node = root
        for (i in 0..OutlineIndex.MAX_DEPTH) {
            val child = DocumentNode("Level $i", null)
            node.addChild(child)
            node = child
        }

        assertTrue(OutlineIndex.of(root).isEmpty)
    }

    @Test
    fun testOf_cyclicTree_isEmpty() {
        val root = DocumentNode()
        val a = DocumentNode("A", null)
        val b = DocumentNode("B", null)
        root.addChild(a)
        a.addChild(b)
        b.addChild(a)

        assertTrue(OutlineIndex.of(root).isEmpty)
    }

    @Test
    fun testDepthOf_overlongTitleNeverMatches() {
        val longTitle = "x".repeat(OutlineIndex.MAX_LABEL_LENGTH + 1)
        val root = DocumentNode()
        root.addChild(DocumentNode(longTitle, null))
        root.addChild(DocumentNode("1 Introduction", null))
        val index = OutlineIndex.of(root)

        assertEquals(OutlineIndex.NOT_FOUND, index.depthOf(longTitle))
        assertEquals(1, index.depthOf("1 Introduction"))
    }
}
