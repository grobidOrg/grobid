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
package org.grobid.core.engines;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.data.Figure;
import org.grobid.core.data.Table;
import org.grobid.core.factory.GrobidFactory;
import org.grobid.core.layout.BoundingBox;
import org.grobid.core.layout.GraphicObject;
import org.grobid.core.layout.GraphicObjectType;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.main.LibraryLoader;

public class TypedAreaMergerTest {

    @BeforeClass
    public static void init() {
        LibraryLoader.load();
        GrobidFactory.getInstance().createEngine();
    }

    @Test
    public void dropsCaptionlessFigureCoveredByCaptionedFigure() {
        Figure captioned = figure(1, 10, 10, 200, 200, "Figure 1. A useful caption");
        Figure captionless = figure(1, 50, 50, 50, 50, null);
        Set<Figure> duplicates = TypedAreaMerger.findCaptionlessDuplicateFigures(
                Arrays.asList(captioned, captionless));
        assertTrue(duplicates.contains(captionless));
        assertFalse(duplicates.contains(captioned));
    }

    @Test
    public void keepsCaptionlessFigureWithoutCaptionedOverlap() {
        Figure captioned = figure(1, 10, 10, 50, 50, "Figure 1. A useful caption");
        Figure captionless = figure(1, 100, 100, 50, 50, null);
        assertTrue(
                TypedAreaMerger.findCaptionlessDuplicateFigures(
                        Arrays.asList(captioned, captionless)).isEmpty());
    }

    @Test
    public void keepsBothCaptionedOverlappingFigures() {
        Figure first = figure(1, 10, 10, 100, 100, "Figure 1. First caption");
        Figure second = figure(1, 20, 20, 100, 100, "Figure 2. Second caption");
        assertTrue(
                TypedAreaMerger.findCaptionlessDuplicateFigures(
                        Arrays.asList(first, second)).isEmpty());
    }

    @Test
    public void requiresHalfOfSmallerBoxToOverlap() {
        Figure captioned = figure(1, 0, 0, 100, 100, "Figure 1. A useful caption");
        Figure belowThreshold = figure(1, 90, 0, 100, 100, null);
        Figure atThreshold = figure(1, 50, 0, 100, 100, null);
        Set<Figure> duplicates = TypedAreaMerger.findCaptionlessDuplicateFigures(
                Arrays.asList(captioned, belowThreshold, atThreshold));
        assertFalse(duplicates.contains(belowThreshold));
        assertTrue(duplicates.contains(atThreshold));
    }

    /**
     * A multi-panel figure carries one box per panel, so a typed region sitting between
     * the panels overlaps none of them individually while clearly covering the same
     * figure. Comparing the per-page union catches it; comparing box by box does not.
     */
    @Test
    public void matchesAcrossThePerPageUnionOfPanelBoxes() {
        Figure captioned = multiBoxFigure(
                1,
                "Figure 1. A multi-panel caption",
                BoundingBox.fromPointAndDimensions(1, 0, 0, 10, 10),
                BoundingBox.fromPointAndDimensions(1, 90, 0, 10, 10));
        Figure captionless = figure(1, 40, 0, 20, 10, null);
        Set<Figure> duplicates = TypedAreaMerger.findCaptionlessDuplicateFigures(
                Arrays.asList(captioned, captionless));
        assertTrue(duplicates.contains(captionless));
        assertFalse(duplicates.contains(captioned));
    }

    @Test
    public void doesNotMergeBoxesAcrossPages() {
        Figure captioned = multiBoxFigure(
                1,
                "Figure 1. Spans two pages",
                BoundingBox.fromPointAndDimensions(1, 0, 0, 10, 10),
                BoundingBox.fromPointAndDimensions(2, 90, 0, 10, 10));
        Figure captionless = figure(2, 40, 0, 20, 10, null);
        assertTrue(
                TypedAreaMerger.findCaptionlessDuplicateFigures(
                        Arrays.asList(captioned, captionless)).isEmpty());
    }

    private static Figure multiBoxFigure(int page, String caption, BoundingBox... boxes) {
        Figure figure = new Figure();
        List<GraphicObject> objects = new ArrayList<>();
        for (BoundingBox box : boxes) {
            objects.add(new GraphicObject(box, GraphicObjectType.VECTOR_BOX));
        }
        figure.setGraphicObjects(objects);
        figure.setCaption(new StringBuilder(caption));
        return figure;
    }

    private static Figure figure(
            int page,
            double x,
            double y,
            double width,
            double height,
            String caption) {
        Figure figure = new Figure();
        BoundingBox box = BoundingBox.fromPointAndDimensions(page, x, y, width, height);
        figure.setGraphicObjects(
                Collections.singletonList(
                        new GraphicObject(box, GraphicObjectType.VECTOR_BOX)));
        if (caption != null) {
            figure.setCaption(new StringBuilder(caption));
        }
        return figure;
    }

    @Test
    public void assignsIdsToTypedFiguresAfterTheNativeOnes() {
        Figure nativeBody0 = withId("0");
        Figure nativeBody1 = withId("1");
        Figure typedBody = withId(null);
        Figure nativeAnnex = withId("2");
        Figure typedAnnex = withId(null);

        TypedAreaMerger.assignMissingIds(
                Arrays.asList(nativeBody0, nativeBody1, typedBody),
                Arrays.asList(nativeAnnex, typedAnnex));

        assertEquals("0", nativeBody0.getId());
        assertEquals("1", nativeBody1.getId());
        assertEquals("2", nativeAnnex.getId());
        assertEquals("3", typedBody.getId());
        assertEquals("4", typedAnnex.getId());
    }

    @Test
    public void assignsIdsWhenOnlyTypedTablesExist() {
        Table first = new Table();
        Table second = new Table();

        TypedAreaMerger.assignMissingIds(Arrays.asList(first, second), null);

        assertEquals("0", first.getId());
        assertEquals("1", second.getId());
        assertEquals("tab_1", second.getTeiId());
    }

    private static Figure withId(String id) {
        Figure figure = new Figure();
        figure.setId(id);
        return figure;
    }

    /** One line of words of a model figure or table, starting at (x, y), 8 points high. */
    private static List<LayoutToken> line(int page, double x, double y, String... words) {
        List<LayoutToken> tokens = new ArrayList<>();
        double currentX = x;
        for (String word : words) {
            if (!tokens.isEmpty()) {
                LayoutToken space = new LayoutToken(" ");
                space.setPage(page);
                tokens.add(space);
            }
            LayoutToken token = new LayoutToken(word);
            token.setPage(page);
            token.setX(currentX);
            token.setY(y);
            token.setWidth(5.0 * word.length());
            token.setHeight(8);
            tokens.add(token);
            currentX += 5.0 * word.length() + 3;
        }
        return tokens;
    }

    private static <T extends Figure> T modelItem(T item, List<LayoutToken> tokens, String header, String caption) {
        item.setLayoutTokens(tokens);
        if (header != null) {
            item.appendHeader(header);
        }
        if (caption != null) {
            item.appendCaption(caption);
            item.setCaptionLayoutTokens(new ArrayList<>(tokens));
        }
        return item;
    }

    private static <T extends Figure> T typedObject(
            T object,
            int page,
            double x,
            double y,
            double width,
            double height) {
        object.setTypedAreaBox(BoundingBox.fromPointAndDimensions(page, x, y, width, height));
        return object;
    }

    @Test
    public void tableNotesLabelledAsAFigureGoToTheNotesOfTheTypedTable() {
        Table typedTable = typedObject(new Table(), 6, 61, 62, 235, 122);
        typedTable.appendHeader("Table 3. Characteristics of sequences");
        Figure notes = modelItem(
                new Figure(),
                line(6, 61, 191, "Sequences", "for", "Infants", "5", "and", "7"),
                null,
                "Sequences for Infants 5 and 7");

        TypedAreaMerger.AttachResult result = TypedAreaMerger.attachToTypedObjects(
                Collections.singletonList(notes),
                Collections.singletonList(typedTable));

        assertEquals(1, result.attached.size());
        assertEquals(1, result.asNote);
        assertEquals("Sequences for Infants 5 and 7", typedTable.getNote());
        assertEquals("Table 3. Characteristics of sequences", typedTable.getHeader());
    }

    @Test
    public void aCaptionUnderACaptionlessTypedFigureBecomesItsCaption() {
        Figure typedFigure = typedObject(new Figure(), 3, 54, 58, 499, 300);
        Figure caption = modelItem(
                new Figure(),
                line(3, 54, 364, "Figure", "1.", "Lower", "abundance."),
                "Figure 1.",
                "Lower abundance.");
        caption.appendLabel("1");

        TypedAreaMerger.AttachResult result = TypedAreaMerger.attachToTypedObjects(
                Collections.singletonList(caption),
                Collections.singletonList(typedFigure));

        assertEquals(1, result.asCaption);
        assertEquals("Figure 1.", typedFigure.getHeader());
        assertEquals("1", typedFigure.getLabel());
        assertEquals("Lower abundance.", typedFigure.getCaption());
    }

    @Test
    public void textUnderACaptionedTypedFigureIsAppendedToItsCaption() {
        Figure typedFigure = typedObject(new Figure(), 3, 54, 58, 499, 300);
        typedFigure.appendCaption("Lower abundance.");
        Figure doi = modelItem(new Figure(), line(3, 54, 362, "doi:10.1371/journal.pone.0027858.g001"), null, null);

        TypedAreaMerger.AttachResult result = TypedAreaMerger.attachToTypedObjects(
                Collections.singletonList(doi),
                Collections.singletonList(typedFigure));

        assertEquals(1, result.asCaptionText);
        assertEquals("Lower abundance. doi:10.1371/journal.pone.0027858.g001", typedFigure.getCaption());
        assertNull(typedFigure.getLabeledCaption());
    }

    @Test
    public void anItemTooFarBelowStaysUnattached() {
        Table typedTable = typedObject(new Table(), 6, 61, 62, 235, 122);
        // 8-point lines: at most 16 points between the table and the item
        Figure far = modelItem(new Figure(), line(6, 61, 210, "Far", "away"), null, "Far away");

        TypedAreaMerger.AttachResult result = TypedAreaMerger.attachToTypedObjects(
                Collections.singletonList(far),
                Collections.singletonList(typedTable));

        assertEquals(1, result.unattached.size());
        assertTrue(typedTable.getNote().isEmpty());
    }

    @Test
    public void anItemInTheOtherColumnStaysUnattached() {
        Table typedTable = typedObject(new Table(), 6, 61, 62, 235, 122);
        Figure otherColumn = modelItem(new Figure(), line(6, 320, 190, "Other", "column"), null, "Other column");

        TypedAreaMerger.AttachResult result = TypedAreaMerger.attachToTypedObjects(
                Collections.singletonList(otherColumn),
                Collections.singletonList(typedTable));

        assertEquals(1, result.unattached.size());
    }

    @Test
    public void theClosestTypedObjectWins() {
        Figure above = typedObject(new Figure(), 4, 54, 100, 499, 200);
        Table below = typedObject(new Table(), 4, 54, 318, 499, 100);
        below.appendHeader("Table 2.");
        // the item ends at 314: 14 points under the figure, 4 points above the table
        Figure notes = modelItem(new Figure(), line(4, 54, 306, "Some", "text"), null, "Some text");

        assertSame(below, TypedAreaMerger.findAttachTarget(notes, Arrays.asList(above, below)));
    }
}
