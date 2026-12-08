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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.SortedSet;

import org.junit.Before;
import org.junit.Test;

import org.grobid.core.layout.Block;
import org.grobid.core.layout.LayoutToken;

public class DocumentToDocumentPiecesTest {

    private Document doc;

    /** Two blocks of three tokens each: tokens 0-2 in block 0, tokens 3-5 in block 1. */
    @Before
    public void setUp() {
        doc = new Document();
        doc.tokenizations = new ArrayList<>();
        doc.blocks = new ArrayList<>();
        for (int b = 0; b < 2; b++) {
            Block block = new Block();
            block.setStartToken(b * 3);
            block.setEndToken(b * 3 + 2);
            for (int t = 0; t < 3; t++) {
                LayoutToken token = new LayoutToken("t" + (b * 3 + t));
                token.setBlockPtr(b);
                block.addToken(token);
                doc.tokenizations.add(token);
            }
            doc.blocks.add(block);
        }
    }

    private List<LayoutToken> tokens(int... positions) {
        List<LayoutToken> selection = new ArrayList<>();
        for (int position : positions) {
            selection.add(doc.tokenizations.get(position));
        }
        return selection;
    }

    private static int[] bounds(DocumentPiece piece) {
        return new int[]{
                piece.getLeft().getBlockPtr(), piece.getLeft().getTokenDocPos(), piece.getLeft().getTokenBlockPos(),
                piece.getRight().getBlockPtr(), piece.getRight().getTokenDocPos(), piece.getRight().getTokenBlockPos()
        };
    }

    @Test
    public void consecutiveTokensAcrossBlocksGiveOnePiece() {
        SortedSet<DocumentPiece> pieces = doc.toDocumentPieces(tokens(1, 2, 3, 4));

        assertEquals(1, pieces.size());
        assertEquals(Arrays.toString(new int[]{0, 1, 1, 1, 4, 1}), Arrays.toString(bounds(pieces.first())));
    }

    @Test
    public void aGapSplitsThePieces() {
        SortedSet<DocumentPiece> pieces = doc.toDocumentPieces(tokens(0, 1, 4, 5));

        assertEquals(2, pieces.size());
        assertEquals(Arrays.toString(new int[]{0, 0, 0, 0, 1, 1}), Arrays.toString(bounds(pieces.first())));
        assertEquals(Arrays.toString(new int[]{1, 4, 1, 1, 5, 2}), Arrays.toString(bounds(pieces.last())));
    }

    @Test
    public void tokensOutsideTheDocumentAreIgnored() {
        List<LayoutToken> selection = tokens(2);
        selection.add(new LayoutToken("t2"));

        SortedSet<DocumentPiece> pieces = doc.toDocumentPieces(selection);

        assertEquals(1, pieces.size());
        assertEquals(Arrays.toString(new int[]{0, 2, 2, 0, 2, 2}), Arrays.toString(bounds(pieces.first())));
    }

    @Test
    public void noTokensGiveNoPieces() {
        assertTrue(doc.toDocumentPieces(Collections.emptyList()).isEmpty());
        assertTrue(doc.toDocumentPieces(null).isEmpty());
    }
}
