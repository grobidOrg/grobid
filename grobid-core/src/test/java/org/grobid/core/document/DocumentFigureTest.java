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
import static org.junit.Assert.assertNull;

import java.util.List;
import java.util.TreeSet;

import org.junit.Test;

import org.grobid.core.data.Figure;
import org.grobid.core.layout.Block;
import org.grobid.core.layout.BoundingBox;
import org.grobid.core.layout.GraphicObject;
import org.grobid.core.layout.GraphicObjectType;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.layout.Page;

public class DocumentFigureTest {

    private static final int[][] HASH_ORDERS = {
            {0, 1, 2}, {0, 2, 1}, {1, 0, 2}, {1, 2, 0}, {2, 0, 1}, {2, 1, 0}
    };

    @Test
    public void testFirstCaptionWinsWhenTwoCaptionsCompeteForOneBitmap() {
        for (int[] hashes : HASH_ORDERS) {
            Document doc = newDocument(1);
            GraphicObject bitmap = addGraphic(doc, 1, 60, 60, 100, 100, GraphicObjectType.BITMAP);
            Figure above = addCaption(doc, 1, 60, 40, hashes[0]);
            Figure below = addCaption(doc, 1, 60, 170, hashes[1]);
            doc.setFigures(List.of(above, below));
            doc.assignGraphicObjectsToFigures();

            assertEquals(List.of(bitmap), above.getGraphicObjects());
            assertNull(below.getGraphicObjects());
        }
    }

    @Test
    public void testFirstCaptionWinsWhenThreeCaptionsCompeteForOneBitmap() {
        for (int[] hashes : HASH_ORDERS) {
            Document doc = newDocument(1);
            GraphicObject bitmap = addGraphic(doc, 1, 60, 60, 100, 100, GraphicObjectType.BITMAP);
            Figure above = addCaption(doc, 1, 60, 40, hashes[0]);
            Figure below = addCaption(doc, 1, 60, 170, hashes[1]);
            Figure right = addCaption(doc, 1, 170, 100, hashes[2]);
            doc.setFigures(List.of(above, below, right));
            doc.assignGraphicObjectsToFigures();

            assertEquals(List.of(bitmap), above.getGraphicObjects());
            assertNull(below.getGraphicObjects());
            assertNull(right.getGraphicObjects());
        }
    }

    @Test
    public void testCompetingCaptionsOnDifferentPagesKeepTheirOwnPageBitmap() {
        for (int[] hashes : HASH_ORDERS) {
            Document doc = newDocument(2);
            GraphicObject firstBitmap = addGraphic(doc, 1, 60, 60, 100, 100, GraphicObjectType.BITMAP);
            GraphicObject secondBitmap = addGraphic(doc, 2, 60, 60, 100, 100, GraphicObjectType.BITMAP);
            Figure firstAbove = addCaption(doc, 1, 60, 40, hashes[0]);
            Figure firstBelow = addCaption(doc, 1, 60, 170, hashes[1]);
            Figure secondAbove = addCaption(doc, 2, 60, 40, hashes[1]);
            Figure secondBelow = addCaption(doc, 2, 60, 170, hashes[0]);
            doc.setFigures(List.of(firstAbove, firstBelow, secondAbove, secondBelow));
            doc.assignGraphicObjectsToFigures();

            assertEquals(List.of(firstBitmap), firstAbove.getGraphicObjects());
            assertNull(firstBelow.getGraphicObjects());
            assertEquals(List.of(secondBitmap), secondAbove.getGraphicObjects());
            assertNull(secondBelow.getGraphicObjects());
        }
    }

    @Test
    public void testUncontestedCaptionGetsItsBitmap() {
        Document doc = newDocument(1);
        GraphicObject bitmap = addGraphic(doc, 1, 60, 60, 100, 100, GraphicObjectType.BITMAP);
        Figure figure = addCaption(doc, 1, 60, 170, 0);
        doc.setFigures(List.of(figure));
        doc.assignGraphicObjectsToFigures();

        assertEquals(List.of(bitmap), figure.getGraphicObjects());
    }

    @Test
    public void testCaptionWithoutNearbyBitmapGetsNoGraphic() {
        Document doc = newDocument(1);
        addGraphic(doc, 1, 60, 200, 100, 100, GraphicObjectType.BITMAP);
        Figure figure = addCaption(doc, 1, 60, 40, 0);
        doc.setFigures(List.of(figure));
        doc.assignGraphicObjectsToFigures();

        assertNull(figure.getGraphicObjects());
    }

    @Test
    public void testVectorBoxesAreAssignedInDocumentOrder() {
        for (int[] hashes : HASH_ORDERS) {
            Document doc = newDocument(1);
            GraphicObject between = addGraphic(doc, 1, 60, 60, 100, 100, GraphicObjectType.VECTOR_BOX);
            GraphicObject lower = addGraphic(doc, 1, 60, 200, 100, 60, GraphicObjectType.VECTOR_BOX);
            Figure above = addCaption(doc, 1, 60, 40, hashes[0]);
            Figure below = addCaption(doc, 1, 60, 170, hashes[1]);
            doc.setFigures(List.of(above, below));
            doc.assignGraphicObjectsToFigures();

            assertEquals(List.of(between), above.getGraphicObjects());
            assertEquals(List.of(lower), below.getGraphicObjects());
        }
    }

    private static Document newDocument(int pageCount) {
        Document doc = new Document();
        for (int number = 1; number <= pageCount; number++) {
            Page page = new Page(number);
            page.setMainArea(BoundingBox.fromPointAndDimensions(number, 0, 0, 400, 400));
            doc.addPage(page);
        }
        return doc;
    }

    private static GraphicObject addGraphic(
            Document doc,
            int page,
            int x,
            int y,
            int width,
            int height,
            GraphicObjectType type) {
        GraphicObject graphic = new GraphicObject(
                BoundingBox.fromPointAndDimensions(page, x, y, width, height), type);
        doc.imagesPerPage.put(page, graphic);
        return graphic;
    }

    private static Figure addCaption(Document doc, int page, int x, int y, int hash) {
        LayoutToken token = new LayoutToken("Figure.");
        token.setPage(page);
        token.setX(x);
        token.setY(y);
        token.setWidth(50);
        token.setHeight(10);
        Block block = new Block();
        block.addToken(token);
        doc.addBlock(block);

        Figure figure = new Figure() {
            @Override
            public int hashCode() {
                return hash;
            }
        };
        figure.setPage(page);
        figure.setBlockPtrs(new TreeSet<>(List.of(doc.getBlocks().size() - 1)));
        figure.setLayoutTokens(block.getTokens());
        return figure;
    }
}
