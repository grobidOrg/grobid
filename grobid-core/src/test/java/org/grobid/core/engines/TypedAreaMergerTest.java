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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.data.Figure;
import org.grobid.core.data.Table;
import org.grobid.core.factory.GrobidFactory;
import org.grobid.core.layout.AreaType;
import org.grobid.core.layout.BoundingBox;
import org.grobid.core.layout.GraphicObject;
import org.grobid.core.layout.GraphicObjectType;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.layout.TypedArea;
import org.grobid.core.main.LibraryLoader;
import org.grobid.core.utilities.LayoutTokensUtil;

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
                "Figure 1. Spans two pages",
                BoundingBox.fromPointAndDimensions(1, 0, 0, 10, 10),
                BoundingBox.fromPointAndDimensions(2, 90, 0, 10, 10));
        Figure captionless = figure(2, 40, 0, 20, 10, null);
        assertTrue(
                TypedAreaMerger.findCaptionlessDuplicateFigures(
                        Arrays.asList(captioned, captionless)).isEmpty());
    }

    private static Figure multiBoxFigure(String caption, BoundingBox... boxes) {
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

    private static final Map<Integer, double[]> LETTER_PAGES = new HashMap<>();

    static {
        for (int page = 1; page <= 20; page++) {
            LETTER_PAGES.put(page, new double[]{612, 792});
        }
    }

    private static TypedAreaMerger merger(List<? extends Figure> typedObjects, Figure... bitmapRegions) {
        List<Figure> figures = new ArrayList<>();
        List<Table> tables = new ArrayList<>();
        for (Figure object : typedObjects) {
            if (object instanceof Table) {
                tables.add((Table) object);
            } else {
                figures.add(object);
            }
        }
        return new TypedAreaMerger(figures, tables, Arrays.asList(bitmapRegions), LETTER_PAGES);
    }

    private static Figure bitmapRegion(int page, double x, double y, double width, double height) {
        BoundingBox box = BoundingBox.fromPointAndDimensions(page, x, y, width, height);
        return TypedAreaMerger.freeBitmapRegions(
                Collections.singletonList(new GraphicObject(box, GraphicObjectType.BITMAP)),
                Collections.emptyList(),
                LETTER_PAGES).get(0);
    }

    private static List<LayoutToken> concat(List<LayoutToken> first, List<LayoutToken> second) {
        List<LayoutToken> tokens = new ArrayList<>(first);
        LayoutToken newline = new LayoutToken("\n");
        newline.setPage(first.get(first.size() - 1).getPage());
        tokens.add(newline);
        tokens.addAll(second);
        return tokens;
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

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedTable))
                .merge(Collections.singletonList(notes), true);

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

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedFigure))
                .merge(Collections.singletonList(caption), true);

        assertEquals(1, result.asCaption);
        assertEquals("Figure 1.", typedFigure.getHeader());
        assertEquals("1", typedFigure.getLabel());
        assertEquals("Lower abundance.", typedFigure.getCaption());
    }

    @Test
    public void theLabelReadFromTheTextIsNotRepeatedInTheCaption() {
        Figure typedFigure = typedObject(new Figure(), 3, 54, 58, 499, 300);
        // the model labelled the whole caption as text, with no head
        Figure caption = modelItem(new Figure(), line(3, 54, 364, "Figure", "1.", "Lower", "abundance."), null, null);

        merger(Collections.singletonList(typedFigure)).merge(Collections.singletonList(caption), true);

        assertEquals("Figure 1.", typedFigure.getHeader());
        assertEquals("1", typedFigure.getLabel());
        assertEquals("Lower abundance.", typedFigure.getCaption());
    }

    @Test
    public void textUnderACaptionedTypedFigureIsAppendedToItsCaption() {
        Figure typedFigure = typedObject(new Figure(), 3, 54, 58, 499, 300);
        typedFigure.appendCaption("Lower abundance.");
        Figure doi = modelItem(new Figure(), line(3, 54, 362, "doi:10.1371/journal.pone.0027858.g001"), null, null);

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedFigure))
                .merge(Collections.singletonList(doi), true);

        assertEquals(1, result.asCaptionText);
        assertEquals("Lower abundance. doi:10.1371/journal.pone.0027858.g001", typedFigure.getCaption());
        assertNull(typedFigure.getLabeledCaption());
    }

    @Test
    public void textJustAboveACaptionedTypedObjectGoesBackToText() {
        Table typedTable = typedObject(new Table(), 6, 61, 200, 235, 122);
        typedTable.appendHeader("Table 3.");
        Figure text = modelItem(new Figure(), line(6, 61, 188, "running", "text"), null, "running text");

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedTable))
                .merge(Collections.singletonList(text), true);

        assertEquals(Collections.singletonList(text), result.toRevert);
        assertTrue(typedTable.getNote().isEmpty());
    }

    @Test
    public void anItemTooFarBelowGoesBackToText() {
        Table typedTable = typedObject(new Table(), 6, 61, 62, 235, 122);
        // 8-point lines: at most 16 points between the table and the item
        Figure far = modelItem(new Figure(), line(6, 61, 210, "far", "away"), null, "far away");

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedTable))
                .merge(Collections.singletonList(far), true);

        assertEquals(Collections.singletonList(far), result.toRevert);
        assertTrue(typedTable.getNote().isEmpty());
    }

    @Test
    public void anItemInTheOtherColumnGoesBackToText() {
        Table typedTable = typedObject(new Table(), 6, 61, 62, 235, 122);
        Figure otherColumn = modelItem(new Figure(), line(6, 320, 190, "other", "column"), null, "other column");

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedTable))
                .merge(Collections.singletonList(otherColumn), true);

        assertEquals(Collections.singletonList(otherColumn), result.toRevert);
    }

    @Test
    public void unattachedItemsAreKeptWhenNoAreaOfTheirTypeWasGiven() {
        Table typedTable = typedObject(new Table(), 6, 61, 62, 235, 122);
        Figure far = modelItem(new Figure(), line(6, 61, 400, "far", "away"), null, "far away");

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedTable))
                .merge(Collections.singletonList(far), false);

        assertTrue(result.toRevert.isEmpty());
        assertTrue(result.attached.isEmpty());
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

    @Test
    public void aLabelledCaptionWithNothingNextToItGoesBackToText() {
        Figure typedFigure = typedObject(new Figure(), 3, 54, 58, 499, 300);
        typedFigure.appendHeader("Figure 1.");
        Figure caption = modelItem(new Figure(), line(5, 54, 600, "Figure", "2.", "Alone."), "Figure 2.", "Alone.");

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedFigure))
                .merge(Collections.singletonList(caption), true);

        assertEquals(Collections.singletonList(caption), result.toRevert);
        assertTrue(result.attached.isEmpty());
    }

    @Test
    public void runningTextMentioningAFigureIsNotACaption() {
        Figure typedFigure = typedObject(new Figure(), 3, 54, 58, 499, 300);
        Figure text = modelItem(new Figure(), line(5, 54, 600, "Figure", "3", "shows", "that"), null, null);

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedFigure))
                .merge(Collections.singletonList(text), true);

        assertEquals(Collections.singletonList(text), result.toRevert);
    }

    @Test
    public void aLabelledCaptionDoesNotJoinAnObjectWithAnotherLabel() {
        Figure typedFigure = typedObject(new Figure(), 3, 54, 58, 499, 300);
        typedFigure.appendHeader("Figure 1.");
        typedFigure.appendCaption("First.");
        Figure caption = modelItem(new Figure(), line(3, 54, 364, "Figure", "2.", "Second."), null, null);

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedFigure))
                .merge(Collections.singletonList(caption), true);

        assertEquals("First.", typedFigure.getCaption());
        assertEquals(Collections.singletonList(caption), result.toRevert);
    }

    @Test
    public void aContinuedCaptionJoinsTheFigureWithItsNumber() {
        Figure first = typedObject(new Figure(), 3, 54, 58, 499, 600);
        first.appendHeader("Figure 1.");
        first.appendCaption("First part.");
        Figure second = typedObject(new Figure(), 4, 54, 100, 499, 300);
        second.appendHeader("Figure 2.");
        second.appendCaption("Second.");
        // at the top of page 4, just above figure 2
        Figure continued = modelItem(
                new Figure(),
                line(4, 54, 88, "Figure", "1", "continued", "second", "part."),
                null,
                null);

        TypedAreaMerger.MergeResult result = merger(Arrays.asList(first, second))
                .merge(Collections.singletonList(continued), true);

        assertEquals(1, result.byNumber);
        assertEquals("First part. second part.", first.getCaption());
        assertEquals("Second.", second.getCaption());
    }

    @Test
    public void legendCaptionsJoinTheCaptionlessFiguresInOrder() {
        Figure firstFigure = typedObject(new Figure(), 10, 54, 58, 499, 300);
        Figure secondFigure = typedObject(new Figure(), 11, 54, 58, 499, 300);
        Figure secondCaption = modelItem(
                new Figure(),
                line(5, 54, 400, "Figure", "2", "Second", "legend."),
                null,
                null);
        Figure firstCaption = modelItem(new Figure(), line(5, 54, 300, "Figure", "1", "First", "legend."), null, null);

        TypedAreaMerger.MergeResult result = merger(Arrays.asList(secondFigure, firstFigure))
                .merge(Arrays.asList(secondCaption, firstCaption), true);

        assertEquals(2, result.byOrder);
        assertEquals("1", firstFigure.getLabel());
        assertEquals("First legend.", firstFigure.getCaption());
        assertEquals("2", secondFigure.getLabel());
        assertEquals("Second legend.", secondFigure.getCaption());
        // the legend is on another page: it stays out of the coordinates of the figure
        assertTrue(CollectionUtils.isEmpty(firstFigure.getLayoutTokens()));
        firstFigure.getCoordinates();
    }

    @Test
    public void legendCaptionsAreNotBoundWhenTheCountsDiffer() {
        Figure onlyFigure = typedObject(new Figure(), 10, 54, 58, 499, 300);
        Figure first = modelItem(new Figure(), line(5, 54, 300, "Figure", "1", "First", "legend."), null, null);
        Figure second = modelItem(new Figure(), line(5, 54, 400, "Figure", "2", "Second", "legend."), null, null);

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(onlyFigure))
                .merge(Arrays.asList(first, second), true);

        assertEquals(0, result.byOrder);
        assertEquals(Arrays.asList(first, second), result.toRevert);
        assertTrue(StringUtils.isBlank(onlyFigure.getCaption()));
    }

    @Test
    public void aCaptionUnderAFreeBitmapMakesAFigure() {
        Figure region = bitmapRegion(7, 58, 61, 496, 552);
        Figure caption = modelItem(new Figure(), line(7, 58, 625, "Figure", "5.", "The", "impact."), null, null);

        TypedAreaMerger merger = merger(Collections.emptyList(), region);
        TypedAreaMerger.MergeResult result = merger.merge(Collections.singletonList(caption), true);

        assertEquals(1, result.toBitmap);
        assertEquals(Collections.singletonList(region), merger.boundBitmapFigures());
        assertEquals("Figure 5.", region.getHeader());
        assertEquals("The impact.", region.getCaption());
        assertEquals(1, region.getGraphicObjects().size());
    }

    @Test
    public void aFreeBitmapWithoutCaptionIsNotAFigure() {
        Figure region = bitmapRegion(7, 58, 61, 496, 552);
        Figure text = modelItem(new Figure(), line(7, 58, 625, "running", "text"), null, null);

        TypedAreaMerger merger = merger(Collections.emptyList(), region);
        TypedAreaMerger.MergeResult result = merger.merge(Collections.singletonList(text), true);

        assertTrue(merger.boundBitmapFigures().isEmpty());
        assertEquals(Collections.singletonList(text), result.toRevert);
    }

    @Test
    public void onlyLargeBitmapsOutsideTheAreasAndSmallerThanThePageAreRegions() {
        List<GraphicObject> graphics = Arrays.asList(
                new GraphicObject(BoundingBox.fromPointAndDimensions(1, 56, 747, 20, 19), GraphicObjectType.BITMAP),
                new GraphicObject(BoundingBox.fromPointAndDimensions(1, 0, 0, 612, 792), GraphicObjectType.BITMAP),
                new GraphicObject(BoundingBox.fromPointAndDimensions(1, 58, 61, 300, 200),
                        GraphicObjectType.VECTOR_BOX),
                new GraphicObject(BoundingBox.fromPointAndDimensions(2, 58, 61, 300, 200), GraphicObjectType.BITMAP),
                new GraphicObject(BoundingBox.fromPointAndDimensions(3, 58, 61, 300, 200), GraphicObjectType.BITMAP));
        List<TypedArea> areas = Collections.singletonList(new TypedArea(2, 50, 50, 400, 300, AreaType.FIGURE));

        List<Figure> regions = TypedAreaMerger.freeBitmapRegions(graphics, areas, LETTER_PAGES);

        assertEquals(1, regions.size());
        assertEquals(3, regions.get(0).getPage());
    }

    @Test
    public void aModelItemIsSplitAtAPageBreak() {
        Figure region = bitmapRegion(7, 58, 61, 496, 552);
        List<LayoutToken> captionPart = line(7, 58, 625, "Figure", "5.", "The", "impact.");
        List<LayoutToken> bodyPart = line(8, 58, 140, "running", "text");
        Figure item = modelItem(new Figure(), concat(captionPart, bodyPart), null, null);

        TypedAreaMerger merger = merger(Collections.emptyList(), region);
        TypedAreaMerger.MergeResult result = merger.merge(Collections.singletonList(item), true);

        assertEquals(1, result.fragments);
        assertEquals("The impact.", region.getCaption());
        assertEquals(1, result.fragmentsToRevert.size());
        assertEquals("running text", LayoutTokensUtil.toText(result.fragmentsToRevert.get(0)).trim());
        assertEquals(Collections.singletonList(item), result.attached);
    }

    @Test
    public void aCaptionCutAtTheBottomOfAPageContinuesAtTheTopOfTheNext() {
        Figure typedFigure = typedObject(new Figure(), 7, 58, 61, 496, 552);
        typedFigure.appendHeader("Figure 5.");
        typedFigure.appendCaption("first words");
        typedFigure.setCaptionLayoutTokens(line(7, 58, 720, "first", "words"));
        Table continuation = modelItem(new Table(), line(8, 58, 64, "other", "words"), null, null);

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedFigure))
                .merge(Collections.singletonList(continuation), true);

        assertEquals(1, result.nextPage);
        assertEquals("first words other words", typedFigure.getCaption());
    }

    @Test
    public void aCaptionEndingWithAContinuedMarkerIsContinuedAtTheTopOfTheNextPage() {
        Figure typedFigure = typedObject(new Figure(), 7, 58, 61, 496, 552);
        typedFigure.appendHeader("Figure 3.");
        typedFigure.appendCaption("from the bootstrap Figure 3. Continued on next page");
        typedFigure.setCaptionLayoutTokens(
                line(
                        7,
                        58,
                        720,
                        "from",
                        "the",
                        "bootstrap",
                        "Figure",
                        "3.",
                        "Continued",
                        "on",
                        "next",
                        "page"));
        Table continuation = modelItem(
                new Table(),
                line(
                        8,
                        58,
                        64,
                        "distribution).",
                        "(E)",
                        "The",
                        "firing",
                        "rate",
                        "during",
                        "both",
                        "trials"),
                null,
                null);

        TypedAreaMerger merger = merger(Collections.singletonList(typedFigure));
        TypedAreaMerger.MergeResult result = merger.merge(Collections.singletonList(continuation), true);
        merger.removeContinuedMarkers();

        assertEquals(1, result.nextPage);
        assertEquals(
                "from the bootstrap distribution). (E) The firing rate during both trials",
                typedFigure.getCaption());
    }

    @Test
    public void aCompleteCaptionAtTheBottomOfAPageIsNotContinued() {
        Figure typedFigure = typedObject(new Figure(), 7, 58, 61, 496, 552);
        typedFigure.appendHeader("Figure 5.");
        typedFigure.appendCaption("first words.");
        typedFigure.setCaptionLayoutTokens(line(7, 58, 720, "first", "words."));
        Table text = modelItem(new Table(), line(8, 58, 64, "other", "words"), null, null);

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedFigure))
                .merge(Collections.singletonList(text), true);

        assertEquals(0, result.nextPage);
        assertEquals(Collections.singletonList(text), result.toRevert);
    }

    @Test
    public void aContinuedOnNextPageLineJoinsItsFigureWithoutLeavingText() {
        Table typedTable = typedObject(new Table(), 7, 58, 61, 496, 552);
        typedTable.appendHeader("Table 2.");
        typedTable.appendCaption("Strains.");
        Figure marker = modelItem(
                new Figure(),
                line(9, 58, 720, "Table", "2", "continued", "on", "next", "page"),
                null,
                null);

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedTable))
                .merge(Collections.singletonList(marker), true);

        assertEquals(1, result.byNumber);
        assertEquals("Strains.", typedTable.getCaption());
    }

    @Test
    public void theContinuedOnNextPageLinesAreRemovedFromTheCaptions() {
        Figure typedFigure = typedObject(new Figure(), 7, 58, 61, 496, 552);
        typedFigure.appendHeader("Figure 9.");
        typedFigure.appendCaption("Some caption. Figure 9 continued on next page");
        typedFigure.setCaptionLayoutTokens(
                line(
                        7,
                        58,
                        720,
                        "Some",
                        "caption.",
                        "Figure",
                        "9",
                        "continued",
                        "on",
                        "next",
                        "page"));

        merger(Collections.singletonList(typedFigure)).removeContinuedMarkers();

        assertEquals("Some caption.", typedFigure.getCaption());
    }

    @Test
    public void unlabelledTextNextToACaptionlessTableGoesToItsNotes() {
        Table typedTable = typedObject(new Table(), 13, 38, 54, 512, 600);
        Figure marker = modelItem(new Figure(), line(13, 38, 660, "Continued", "on", "next", "page"), null, null);

        TypedAreaMerger merger = merger(Collections.singletonList(typedTable));
        TypedAreaMerger.MergeResult result = merger.merge(Collections.singletonList(marker), true);
        merger.removeContinuedMarkers();

        assertEquals(1, result.asNote);
        assertTrue(StringUtils.isBlank(typedTable.getCaption()));
        assertEquals("", typedTable.getNote());
    }

    @Test
    public void aLabelledCaptionJoinsACaptionlessFigureAFewLinesAway() {
        Figure typedFigure = typedObject(new Figure(), 31, 113, 51, 385, 125);
        // 28 points under the figure: further than two lines, within six
        Figure caption = modelItem(new Figure(), line(31, 120, 204, "Figure", "1", "|", "The", "systems."), null, null);
        // unlabelled text at the same distance stays out
        Figure text = modelItem(new Figure(), line(31, 120, 23, "running", "text"), null, null);

        TypedAreaMerger.MergeResult result = merger(Collections.singletonList(typedFigure))
                .merge(Arrays.asList(caption, text), true);

        assertEquals("1", typedFigure.getLabel());
        assertEquals(Collections.singletonList(text), result.toRevert);
    }

    private static Figure panel(int page, double x, double y, double width, double height, GraphicObject... graphics) {
        Figure figure = typedObject(new Figure(), page, x, y, width, height);
        figure.setGraphicObjects(new ArrayList<>(Arrays.asList(graphics)));
        return figure;
    }

    @Test
    public void panelsSharingABitmapBecomeOneFigure() {
        GraphicObject bitmap = new GraphicObject(
                BoundingBox.fromPointAndDimensions(6, 72, 320, 385, 255), GraphicObjectType.BITMAP);
        // a 2 x 2 grid, 40 points between the rows: too far apart, but one bitmap
        Figure topLeft = panel(6, 66, 317, 189, 119, bitmap);
        Figure topRight = panel(6, 271, 317, 189, 118, bitmap);
        Figure bottomLeft = panel(6, 67, 476, 189, 99, bitmap);
        Figure bottomRight = panel(6, 271, 476, 188, 100, bitmap);

        TypedAreaMerger merger = merger(Arrays.asList(bottomRight, topLeft, bottomLeft, topRight));
        List<Figure> merged = merger.mergePanels();

        assertEquals(3, merged.size());
        assertFalse(merged.contains(topLeft));
        assertEquals(1, topLeft.getGraphicObjects().size());
        assertEquals(66, topLeft.getTypedAreaBox().getX(), 0.01);
        assertEquals(576, topLeft.getTypedAreaBox().getY2(), 0.01);
    }

    @Test
    public void aCaptionlessPanelNextToACaptionedFigureJoinsIt() {
        Figure left = panel(3, 54, 100, 200, 200);
        Figure right = panel(3, 264, 100, 200, 200);
        right.appendHeader("Figure 2.");

        List<Figure> merged = merger(Arrays.asList(left, right)).mergePanels();

        assertEquals(Collections.singletonList(left), merged);
        assertEquals(54, right.getTypedAreaBox().getX(), 0.01);
    }

    @Test
    public void twoCaptionedFiguresSideBySideStayTwoFigures() {
        Figure left = panel(3, 54, 100, 200, 200);
        left.appendHeader("Figure 1.");
        Figure right = panel(3, 264, 100, 200, 200);
        right.appendHeader("Figure 2.");
        // a captionless panel between them joins only one
        Figure middle = panel(3, 54, 305, 410, 50);

        List<Figure> merged = merger(Arrays.asList(left, right, middle)).mergePanels();

        assertEquals(Collections.singletonList(middle), merged);
    }

    /** A merger whose pages print the given tokens. */
    private static TypedAreaMerger mergerWithText(List<? extends Figure> typedObjects, List<LayoutToken> printed) {
        List<Figure> figures = new ArrayList<>();
        List<Table> tables = new ArrayList<>();
        for (Figure object : typedObjects) {
            if (object instanceof Table) {
                tables.add((Table) object);
            } else {
                figures.add(object);
            }
        }
        return new TypedAreaMerger(figures, tables, Collections.emptyList(), LETTER_PAGES,
                TypedAreaMerger.printedBoxes(printed));
    }

    @Test
    public void aPageFrameSharedByTwoFiguresDoesNotJoinThem() {
        GraphicObject frame = new GraphicObject(
                BoundingBox.fromPointAndDimensions(4, 37, 30, 538, 704), GraphicObjectType.VECTOR_BOX);
        Figure top = panel(4, 54, 60, 400, 100, frame);
        Figure bottom = panel(4, 54, 500, 400, 100, frame);
        List<LayoutToken> bodyText = line(4, 54, 300, "running", "text", "between", "the", "figures");

        assertTrue(mergerWithText(Arrays.asList(top, bottom), bodyText).mergePanels().isEmpty());
    }

    @Test
    public void panelsWithNothingPrintedBetweenJoinWhateverTheirDistance() {
        Figure top = panel(4, 54, 60, 400, 100);
        Figure bottom = panel(4, 54, 260, 400, 100);
        List<LayoutToken> elsewhere = line(4, 54, 400, "text", "below");

        assertEquals(
                Collections.singletonList(bottom),
                mergerWithText(Arrays.asList(top, bottom), elsewhere).mergePanels());
    }

    @Test
    public void textBetweenTwoAreasKeepsThemApartWhateverTheirDistance() {
        Figure top = panel(4, 54, 60, 400, 100);
        Figure bottom = panel(4, 54, 172, 400, 100);
        // one line in a 12-point gap
        List<LayoutToken> between = line(4, 54, 162, "text");

        assertTrue(mergerWithText(Arrays.asList(top, bottom), between).mergePanels().isEmpty());
    }

    @Test
    public void aFigureBetweenTwoAreasKeepsThemApart() {
        Figure top = panel(4, 54, 60, 400, 100);
        Figure middle = panel(4, 54, 200, 400, 100);
        middle.appendHeader("Figure 2.");
        Figure bottom = panel(4, 54, 340, 400, 100);
        top.appendHeader("Figure 1.");

        // the bottom area joins the middle figure next to it, never the top one across it
        assertEquals(
                Collections.singletonList(bottom),
                mergerWithText(Arrays.asList(top, middle, bottom), Collections.emptyList()).mergePanels());
        assertEquals(440, middle.getTypedAreaBox().getY2(), 0.01);
    }

    @Test
    public void theLegendOfAFigureSplitInPanelsJoinsThePanels() {
        GraphicObject bitmap = new GraphicObject(
                BoundingBox.fromPointAndDimensions(6, 72, 320, 385, 255), GraphicObjectType.BITMAP);
        Figure first = panel(6, 66, 317, 189, 119, bitmap);
        Figure second = panel(6, 271, 317, 189, 118, bitmap);
        Figure third = panel(6, 67, 476, 189, 99, bitmap);
        Figure legend = modelItem(new Figure(), line(7, 72, 75, "Figure", "1.", "Volcano", "plots."), null, null);

        TypedAreaMerger merger = merger(Arrays.asList(first, second, third));
        TypedAreaMerger.MergeResult result = merger.merge(Collections.singletonList(legend), true);
        List<Figure> merged = merger.mergePanels();

        assertEquals(1, result.byOrder);
        assertEquals("Volcano plots.", first.getCaption());
        assertEquals(Arrays.asList(second, third), merged);
    }

    @Test
    public void readsTheLabelsOfCaptions() {
        TypedAreaMerger.ItemLabel legend = TypedAreaMerger.readLabel("Figure 1 Distinct expression");
        assertEquals("1", legend.number);
        assertTrue(legend.captionLike);
        assertFalse(legend.table);

        TypedAreaMerger.ItemLabel supplementary = TypedAreaMerger.readLabel("Table S2: Primers");
        assertTrue(supplementary.table);
        assertEquals("S2", supplementary.number);
        assertTrue(supplementary.captionLike);

        TypedAreaMerger.ItemLabel continued = TypedAreaMerger.readLabel("Figure 2 continued (see file)");
        assertTrue(continued.continued);

        assertFalse(TypedAreaMerger.readLabel("Figure 3 shows that").captionLike);
        assertNull(TypedAreaMerger.readLabel("Tablet 3"));
        // a section title followed by a line number
        assertNull(TypedAreaMerger.readLabel("Figures 384 Figure 1 The systems"));
        assertNull(TypedAreaMerger.readLabel("The figure 3"));
    }

    @Test
    public void readsNonAsciiDigitsAsAsciiNumbers() {
        // full-width and Arabic-Indic digits: the ordering by number parses them
        assertEquals("3", TypedAreaMerger.readLabel("Figure \uFF13. Results").number);
        assertEquals("S12", TypedAreaMerger.readLabel("Table S\u0661\u0662: Primers").number);
    }

    @Test
    public void figuresAreSortedAndNumberedInReadingOrder() {
        Figure late = typedObject(new Figure(), 7, 58, 61, 100, 100);
        Figure early = typedObject(new Figure(), 3, 58, 400, 100, 100);
        Figure earliest = typedObject(new Figure(), 3, 58, 61, 100, 100);
        Figure annex = typedObject(new Figure(), 12, 58, 61, 100, 100);
        List<Figure> body = new ArrayList<>(Arrays.asList(late, early, earliest));
        List<Figure> annexes = new ArrayList<>(Collections.singletonList(annex));

        TypedAreaMerger.sortByPosition(body);
        TypedAreaMerger.numberInOrder(body, annexes);

        assertEquals(Arrays.asList(earliest, early, late), body);
        assertEquals("0", earliest.getId());
        assertEquals("2", late.getId());
        assertEquals("3", annex.getId());
    }
}
