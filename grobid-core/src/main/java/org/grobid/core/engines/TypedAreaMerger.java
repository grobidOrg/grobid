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

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.grobid.core.data.Figure;
import org.grobid.core.data.Table;
import org.grobid.core.document.Document;
import org.grobid.core.document.DocumentPiece;
import org.grobid.core.engines.label.SegmentationLabels;
import org.grobid.core.layout.BoundingBox;
import org.grobid.core.layout.GraphicObject;
import org.grobid.core.layout.GraphicObjectType;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.layout.Page;
import org.grobid.core.layout.TypedArea;
import org.grobid.core.utilities.LayoutTokensUtil;

/**
 * Merging of the figures and tables built from typed areas with those found by the fulltext model:
 * attachment of the model ones to the typed ones, placement in the body or the annex, removal of
 * captionless duplicates, order and ids.
 *
 * <p>An instance holds the state of one document: the typed figures and tables, the large PDF
 * bitmaps outside every typed area (figure regions the detector missed), and the captions kept
 * as figures, so that a caption continued on the next page or in a later call finds them.
 */
final class TypedAreaMerger {

    private static final Logger LOGGER = LoggerFactory.getLogger(TypedAreaMerger.class);

    private static final int MIN_FIGURE_CAPTION_CHARS = 10;
    private static final double MIN_DUPLICATE_FIGURE_COVERAGE = 0.5;

    /** Largest vertical gap, in lines of the model item, between a model item and the typed area it joins. */
    private static final double MAX_ATTACH_GAP_LINES = 2.0;
    /** Largest vertical gap, in lines, between a labelled caption and a captionless typed area it joins. */
    private static final double MAX_LABELLED_CAPTION_GAP_LINES = 6.0;
    /** Smallest horizontal overlap, as a share of the narrower box, for a model item to join a typed area. */
    private static final double MIN_ATTACH_HORIZONTAL_OVERLAP = 0.5;
    private static final double DEFAULT_LINE_HEIGHT = 10.0;

    /** Smallest side, in points, of a PDF bitmap taken as a figure region; publisher logos and icons are smaller. */
    private static final double MIN_BITMAP_SIDE = 50.0;
    /** Smallest share of the page covered by a PDF bitmap taken as a figure region. */
    private static final double MIN_BITMAP_PAGE_SHARE = 0.02;
    /**
     * Largest size of a graphic shared by typed figure areas, as a multiple of the box around all
     * the areas sharing it: a larger one is a page frame or background, not a graphic of the figure.
     */
    private static final double MAX_SHARED_GRAPHIC_RATIO = 1.2;

    /** Largest share of the page covered by a PDF bitmap taken as a figure region (page backgrounds, scans). */
    private static final double MAX_BITMAP_PAGE_SHARE = 0.9;

    /** Share of the page height, at its bottom and at the top of the next page, where a caption is cut. */
    private static final double PAGE_EDGE_SHARE = 0.3;
    /** Largest width difference, as a share of the caption width, of the continuation of a caption. */
    private static final double MAX_CONTINUATION_WIDTH_DIFFERENCE = 0.15;
    /** Smallest horizontal overlap, as a share of the narrower box, of the continuation of a caption. */
    private static final double MIN_CONTINUATION_HORIZONTAL_OVERLAP = 0.8;

    /**
     * A "Figure N" or "Table N" label at the start of a text, with an optional "continued" after it:
     * the kind, the number (with its optional S of the supplementary items) and the "continued".
     */
    private static final Pattern LEADING_LABEL = Pattern.compile(
            "^\\s*(fig(?:ure)?|tab(?:le)?)\\s*\\.?\\s*(s?\\d{1,2})[a-z]?\\b\\s*([.:|])?\\s*(\\(?continued\\)?)?\\s*[.:]?",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    /** The "(Figure N) continued on next page" line at the bottom of a page where a caption or table is cut. */
    private static final Pattern CONTINUED_ON_NEXT_PAGE = Pattern.compile(
            "(?:(?:fig(?:ure)?|tab(?:le)?)\\s*\\.?\\s*s?\\d+[a-z]?\\s*[.:]?\\s*)?\\(?continued\\)?\\s*on\\s+(?:the\\s+)?next\\s+page",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CHARACTER_CLASS);

    /** The end of a complete sentence: a caption ending so is not cut at a page break. */
    private static final Pattern SENTENCE_END = Pattern.compile("[.!?][\"'\u201D\u2019)\\]]*$");

    /** The typed figures and tables. */
    private final List<Figure> typedObjects = new ArrayList<>();
    /** Large PDF bitmaps outside every typed area, each a figure region without a caption. */
    private final List<Figure> bitmapRegions = new ArrayList<>();
    /** The bitmap regions a caption was bound to: only these become figures. */
    private final List<Figure> boundBitmapRegions = new ArrayList<>();
    /** The model items and fragments kept as figures or tables because they carry a label. */
    private final List<Figure> keptCaptions = new ArrayList<>();
    /** Page number to {width, height}. */
    private final Map<Integer, double[]> pageSizes;
    /** Page number to the boxes of its printed tokens, whitespace left out. */
    private final Map<Integer, List<BoundingBox>> printedBoxes;

    TypedAreaMerger(
            List<? extends Figure> typedFigures,
            List<? extends Figure> typedTables,
            List<Figure> bitmapRegions,
            Map<Integer, double[]> pageSizes) {
        this(typedFigures, typedTables, bitmapRegions, pageSizes, null);
    }

    TypedAreaMerger(
            List<? extends Figure> typedFigures,
            List<? extends Figure> typedTables,
            List<Figure> bitmapRegions,
            Map<Integer, double[]> pageSizes,
            Map<Integer, List<BoundingBox>> printedBoxes) {
        this.printedBoxes = printedBoxes != null ? printedBoxes : Collections.emptyMap();
        if (typedFigures != null) {
            this.typedObjects.addAll(typedFigures);
        }
        if (typedTables != null) {
            this.typedObjects.addAll(typedTables);
        }
        if (bitmapRegions != null) {
            this.bitmapRegions.addAll(bitmapRegions);
        }
        this.pageSizes = pageSizes != null ? pageSizes : Collections.emptyMap();
    }

    /**
     * The merger of a document: its typed figures and tables, and, when figure areas were given,
     * its large bitmaps outside every typed area.
     */
    static TypedAreaMerger forDocument(
            Document doc,
            List<? extends Figure> typedFigures,
            List<? extends Figure> typedTables) {
        Map<Integer, double[]> pageSizes = new HashMap<>();
        if (doc.getPages() != null) {
            for (Page page : doc.getPages()) {
                pageSizes.put(page.getNumber(), new double[]{page.getWidth(), page.getHeight()});
            }
        }
        List<Figure> regions = new ArrayList<>();
        if (!doc.getFigureAreas().isEmpty()) {
            List<TypedArea> areas = new ArrayList<>(doc.getFigureAreas());
            areas.addAll(doc.getTableAreas());
            areas.addAll(doc.getIgnoredAreas());
            regions = freeBitmapRegions(doc.getImages(), areas, pageSizes);
        }
        return new TypedAreaMerger(typedFigures, typedTables, regions, pageSizes, printedBoxes(doc.getTokenizations()));
    }

    /** The boxes of the printed tokens of each page, whitespace and tokens without coordinates left out. */
    static Map<Integer, List<BoundingBox>> printedBoxes(List<LayoutToken> tokens) {
        Map<Integer, List<BoundingBox>> boxes = new HashMap<>();
        if (tokens == null) {
            return boxes;
        }
        for (LayoutToken token : tokens) {
            if (LayoutTokensUtil.isWhitespaceToken(token) || LayoutTokensUtil.noCoords(token)) {
                continue;
            }
            boxes.computeIfAbsent(token.getPage(), page -> new ArrayList<>())
                    .add(
                            BoundingBox.fromPointAndDimensions(
                                    token.getPage(),
                                    token.getX(),
                                    token.getY(),
                                    token.getWidth(),
                                    token.getHeight()));
        }
        return boxes;
    }

    /**
     * The bitmaps large enough to be a figure, smaller than the page, and outside every typed area,
     * each as a figure region without a caption. Logos, icons and other publisher material are
     * smaller than {@link #MIN_BITMAP_SIDE}; a bitmap covering the page is a background or a scan.
     */
    static List<Figure> freeBitmapRegions(
            List<GraphicObject> graphics,
            List<TypedArea> areas,
            Map<Integer, double[]> pageSizes) {
        List<Figure> regions = new ArrayList<>();
        if (CollectionUtils.isEmpty(graphics)) {
            return regions;
        }
        for (GraphicObject graphic : graphics) {
            if (graphic.getType() != GraphicObjectType.BITMAP || graphic.getBoundingBox() == null) {
                continue;
            }
            BoundingBox box = graphic.getBoundingBox();
            double[] size = pageSizes.get(box.getPage());
            if (size == null || size[0] <= 0 || size[1] <= 0) {
                continue;
            }
            double pageShare = box.area() / (size[0] * size[1]);
            if (Math.min(box.getWidth(), box.getHeight()) < MIN_BITMAP_SIDE
                    || pageShare < MIN_BITMAP_PAGE_SHARE
                    || pageShare > MAX_BITMAP_PAGE_SHARE) {
                continue;
            }
            boolean inArea = false;
            for (TypedArea area : areas) {
                if (area.intersects(box)) {
                    inArea = true;
                    break;
                }
            }
            if (inArea) {
                continue;
            }
            Figure region = new Figure();
            List<GraphicObject> regionGraphics = new ArrayList<>();
            regionGraphics.add(graphic);
            region.setGraphicObjects(regionGraphics);
            region.setTypedAreaBox(box);
            region.setPage(box.getPage());
            regions.add(region);
        }
        return regions;
    }

    // ------------------------------------------------------------------ labels

    /** A leading "Figure N" / "Table N" label, see {@link #LEADING_LABEL}. */
    static final class ItemLabel {
        final boolean table;
        /** upper-cased number, e.g. "3" or "S2" */
        final String number;
        final boolean continued;
        /**
         * whether it reads as the label of a caption rather than a mention in running text ("Figure
         * 3 shows"): punctuation after the number, "continued", nothing after it, or a capitalised word
         */
        final boolean captionLike;
        /** number of characters of the label, with its punctuation, at the start of the text */
        final int end;

        ItemLabel(boolean table, String number, boolean continued, boolean captionLike, int end) {
            this.table = table;
            this.number = number;
            this.continued = continued;
            this.captionLike = captionLike;
            this.end = end;
        }

        boolean sameAs(ItemLabel other) {
            return other != null && table == other.table && number.equals(other.number);
        }
    }

    /** The label at the start of a text, or null if it has none. */
    static ItemLabel readLabel(String text) {
        if (StringUtils.isBlank(text)) {
            return null;
        }
        Matcher matcher = LEADING_LABEL.matcher(text);
        if (!matcher.find()) {
            return null;
        }
        boolean table = matcher.group(1).toLowerCase().startsWith("tab");
        String number = matcher.group(2).toUpperCase();
        boolean continued = matcher.group(4) != null;
        String rest = text.substring(matcher.end()).trim();
        boolean captionLike = matcher.group(3) != null
                || continued
                || rest.isEmpty()
                || Character.isUpperCase(rest.codePointAt(0));
        return new ItemLabel(table, number, continued, captionLike, matcher.end());
    }

    /** The label of a figure or table: from its head, else its label and type, else its caption. */
    static ItemLabel objectLabel(Figure object) {
        ItemLabel label = readLabel(object.getHeader());
        if (label != null) {
            return label;
        }
        String number = StringUtils.trimToEmpty(object.getLabel()).replaceAll("[^\\p{Alnum}]", "");
        if (StringUtils.isNotEmpty(number)) {
            return new ItemLabel(object instanceof Table, number.toUpperCase(), false, true, 0);
        }
        label = readLabel(object.getCaption());
        return label != null && !label.continued ? label : null;
    }

    // ------------------------------------------------------------------ merge

    /** What became of the figures or tables found by the fulltext model, see {@link #merge}. */
    static final class MergeResult {
        /** model items whose whole content joined a typed object: to be removed from their list */
        final List<Figure> attached = new ArrayList<>();
        /** model items to turn back into text */
        final List<Figure> toRevert = new ArrayList<>();
        /** parts of model items on another page than their caption, to turn back into text */
        final List<List<LayoutToken>> fragmentsToRevert = new ArrayList<>();
        /** labelled parts of model figures on another page than their caption, kept as figures */
        final List<Figure> newFigures = new ArrayList<>();
        /** joined a typed object without caption, as its caption */
        int asCaption = 0;
        /** joined the notes of a typed table that already had a caption */
        int asNote = 0;
        /** appended to the caption of a typed figure that already had one */
        int asCaptionText = 0;
        /** "Figure N continued" joined figure N */
        int byNumber = 0;
        /** captions of a legend list joined the captionless typed objects in order */
        int byOrder = 0;
        /** captions that joined a PDF bitmap outside the typed areas */
        int toBitmap = 0;
        /** captions continued at the top of the next page */
        int nextPage = 0;
        /** labelled captions kept as caption-only figures or tables */
        int keptLabelled = 0;
        /** parts of model items split at a page break */
        int fragments = 0;
    }

    /** A model item, or the part of it on one page. */
    private static final class Piece {
        final Figure item;
        /** whether this is the part kept in the model item itself */
        final boolean main;
        final List<LayoutToken> tokens;
        final BoundingBox box;
        final ItemLabel label;
        Figure boundTo = null;

        Piece(Figure item, boolean main, List<LayoutToken> tokens) {
            this.item = item;
            this.main = main;
            this.tokens = tokens;
            Map<Integer, BoundingBox> boxes = tokenBoxesByPage(tokens);
            this.box = boxes.size() == 1 ? boxes.values().iterator().next() : null;
            this.label = readLabel(LayoutTokensUtil.toText(tokens));
        }

        /** whether it starts with the label of a caption, other than "continued" */
        boolean labelled() {
            return label != null && !label.continued && label.captionLike;
        }

        boolean continued() {
            return label != null && label.continued;
        }
    }

    /**
     * Merge the figures or tables found by the fulltext model with the typed ones, in this order:
     * <ol>
     * <li>model items are split at page breaks: the part on the page of the caption stays in the
     * item, the other parts are judged on their own (only when unattached items go back to text);</li>
     * <li>a labelled caption joins the typed object, or the large free bitmap, directly above or
     * below it that has no caption or the same label;</li>
     * <li>"Figure N continued" joins figure N wherever it is;</li>
     * <li>the labelled captions left, when as many as the captionless typed objects of their kind
     * (a legend list), join them in order;</li>
     * <li>an unlabelled item joins the typed object directly below it, or above it when that one
     * has no caption yet; otherwise, at the top of a page, the caption cut at the bottom of the
     * previous page with the same width;</li>
     * <li>labelled captions left are kept as caption-only figures; the rest goes back to text when
     * {@code revertUnattached}, else is kept.</li>
     * </ol>
     * The label of a caption is read once: it becomes the head and label, never part of the caption.
     */
    MergeResult merge(List<? extends Figure> items, boolean revertUnattached) {
        MergeResult result = new MergeResult();
        if (CollectionUtils.isEmpty(items)) {
            return result;
        }
        List<Piece> pieces = new ArrayList<>();
        for (Figure item : items) {
            List<Piece> itemPieces = split(item, revertUnattached);
            result.fragments += itemPieces.size() - 1;
            pieces.addAll(itemPieces);
        }

        // labelled captions, by position
        for (Piece piece : pieces) {
            if (!piece.labelled()) {
                continue;
            }
            List<Figure> candidates = new ArrayList<>();
            for (Figure object : typedObjects) {
                if (!hasCaption(object) || piece.label.sameAs(objectLabel(object))) {
                    candidates.add(object);
                }
            }
            if (!piece.label.table) {
                for (Figure region : bitmapRegions) {
                    if (!boundBitmapRegions.contains(region)) {
                        candidates.add(region);
                    }
                }
            }
            Figure target = closestObject(piece, candidates, object -> true);
            if (target != null) {
                if (bitmapRegions.contains(target)) {
                    boundBitmapRegions.add(target);
                    result.toBitmap++;
                }
                bind(piece, target, result);
            }
        }

        // labelled captions left, a little further from a captionless object
        for (Piece piece : pieces) {
            if (!piece.labelled() || piece.boundTo != null) {
                continue;
            }
            List<Figure> candidates = typedObjects.stream()
                    .filter(object -> !hasCaption(object))
                    .collect(Collectors.toList());
            Figure target = closestObject(piece.tokens, candidates, object -> true, MAX_LABELLED_CAPTION_GAP_LINES);
            if (target != null) {
                bind(piece, target, result);
            }
        }

        // "Figure N continued", by number
        for (Piece piece : pieces) {
            if (!piece.continued()) {
                continue;
            }
            Figure target = findByLabel(piece.label);
            if (target != null) {
                // "Figure N continued on next page" holds its label: what is left of it is text
                List<LayoutToken> withoutMarkers = withoutContinuedMarkers(piece.tokens);
                appendText(
                        target,
                        withoutMarkers.size() != piece.tokens.size()
                                ? withoutMarkers
                                : withoutLabel(piece));
                cover(target, piece);
                piece.boundTo = target;
                result.byNumber++;
            }
        }

        // legend lists, by order
        bindByOrder(pieces, false, result);
        bindByOrder(pieces, true, result);

        // unlabelled items, by position, then as the continuation of a caption cut at a page break
        for (Piece piece : pieces) {
            if (piece.labelled() || piece.continued() || piece.boundTo != null) {
                continue;
            }
            List<Figure> candidates = new ArrayList<>(typedObjects);
            candidates.addAll(boundBitmapRegions);
            // above an object that already has its caption is the text before it, not part of it
            Figure target = closestObject(
                    piece,
                    candidates,
                    object -> !hasCaption(object) || !isAbove(piece.box, object.getTypedAreaBox()));
            if (target != null) {
                bind(piece, target, result);
                continue;
            }
            target = captionCutOnPreviousPage(piece);
            if (target != null) {
                appendText(target, piece.tokens);
                cover(target, piece);
                piece.boundTo = target;
                result.nextPage++;
            }
        }

        // what is left
        Set<Figure> mainBound = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Piece piece : pieces) {
            if (piece.boundTo != null) {
                if (piece.main) {
                    mainBound.add(piece.item);
                }
                continue;
            }
            if (piece.main) {
                if (piece.labelled()) {
                    keptCaptions.add(piece.item);
                    result.keptLabelled++;
                } else if (revertUnattached) {
                    result.toRevert.add(piece.item);
                    logUnattached(piece);
                }
            } else if (piece.labelled() && !(piece.item instanceof Table)) {
                Figure figure = new Figure();
                figure.setLayoutTokens(new ArrayList<>(piece.tokens));
                figure.setPage(piece.box != null ? piece.box.getPage() : piece.item.getPage());
                setCaption(figure, piece);
                keptCaptions.add(figure);
                result.newFigures.add(figure);
                result.keptLabelled++;
            } else {
                result.fragmentsToRevert.add(piece.tokens);
                logUnattached(piece);
            }
        }
        result.attached.addAll(mainBound);
        return result;
    }

    /** The typed figures, not the tables. */
    private List<Figure> typedFigures() {
        return typedObjects.stream().filter(object -> !(object instanceof Table)).collect(Collectors.toList());
    }

    /**
     * Merge the typed figures, and bitmap regions with a caption, that are panels of one figure (see
     * {@link #panelGroups}) into the one with the caption, or the first one: it takes the graphics,
     * tokens and box of the others. Returns the figures merged into another one.
     */
    List<Figure> mergePanels() {
        List<Figure> figures = typedFigures();
        figures.addAll(boundBitmapRegions);
        List<Figure> absorbed = new ArrayList<>();
        for (List<Figure> group : panelGroups(figures, printedBoxes)) {
            if (group.size() < 2) {
                continue;
            }
            Figure lead = group.stream().filter(TypedAreaMerger::hasCaption).findFirst().orElse(group.get(0));
            for (Figure panel : group) {
                if (panel != lead) {
                    absorb(lead, panel);
                    absorbed.add(panel);
                }
            }
        }
        Set<Figure> gone = Collections.newSetFromMap(new IdentityHashMap<>());
        gone.addAll(absorbed);
        typedObjects.removeIf(gone::contains);
        boundBitmapRegions.removeIf(gone::contains);
        return absorbed;
    }

    /** Add the graphics, tokens and box of a panel to the figure it belongs to. */
    private static void absorb(Figure lead, Figure panel) {
        List<GraphicObject> graphics = lead.getGraphicObjects() != null
                ? new ArrayList<>(lead.getGraphicObjects())
                : new ArrayList<>();
        Set<GraphicObject> present = Collections.newSetFromMap(new IdentityHashMap<>());
        present.addAll(graphics);
        if (panel.getGraphicObjects() != null) {
            for (GraphicObject graphic : panel.getGraphicObjects()) {
                if (present.add(graphic)) {
                    graphics.add(graphic);
                }
            }
        }
        lead.setGraphicObjects(graphics);
        if (CollectionUtils.isNotEmpty(panel.getLayoutTokens())) {
            lead.addLayoutTokens(panel.getLayoutTokens());
        }
        if (lead.getTypedAreaBox() != null && panel.getTypedAreaBox() != null) {
            lead.setTypedAreaBox(lead.getTypedAreaBox().boundBox(panel.getTypedAreaBox()));
        }
    }

    /**
     * Groups of figures that are panels of one figure, each in reading order, groups in the order of
     * their first figure. Two figures on the same page are linked when they share a graphic (no larger
     * than all the figures sharing it), or when they are aligned and nothing is printed between them:
     * no token and no other figure. Panels are separated by whitespace, figures by their caption or
     * by text. No distance is involved: links are only taken from the closest, and a group never gets
     * two figures with a caption, as two captions are two figures.
     */
    static List<List<Figure>> panelGroups(List<Figure> figures, Map<Integer, List<BoundingBox>> printedBoxes) {
        List<Figure> sorted = new ArrayList<>(figures);
        sorted.sort(POSITION_ORDER);
        int size = sorted.size();
        int[] parent = new int[size];
        int[] captions = new int[size];
        for (int i = 0; i < size; i++) {
            parent[i] = i;
            captions[i] = hasCaption(sorted.get(i)) ? 1 : 0;
        }
        Map<GraphicObject, BoundingBox> sharingBoxes = sharingBoxes(sorted);
        List<double[]> links = new ArrayList<>();
        for (int i = 0; i < size; i++) {
            BoundingBox first = sorted.get(i).getTypedAreaBox();
            for (int j = i + 1; j < size; j++) {
                BoundingBox second = sorted.get(j).getTypedAreaBox();
                if (first == null || second == null || first.getPage() != second.getPage()) {
                    continue;
                }
                // the gap only orders the links, closest first
                double gap = alignedGap(first, second);
                if (shareGraphic(sorted.get(i), sorted.get(j), sharingBoxes)
                        || nothingPrintedBetween(first, second, sorted, printedBoxes)) {
                    links.add(new double[]{gap, i, j});
                }
            }
        }
        links.sort(Comparator.comparingDouble(link -> link[0]));
        for (double[] link : links) {
            int first = root(parent, (int) link[1]);
            int second = root(parent, (int) link[2]);
            if (first != second && captions[first] + captions[second] <= 1) {
                parent[second] = first;
                captions[first] += captions[second];
            }
        }
        Map<Integer, List<Figure>> groups = new LinkedHashMap<>();
        for (int i = 0; i < size; i++) {
            groups.computeIfAbsent(root(parent, i), key -> new ArrayList<>()).add(sorted.get(i));
        }
        List<List<Figure>> result = new ArrayList<>(groups.values());
        result.sort(Comparator.comparing(group -> group.get(0), POSITION_ORDER));
        return result;
    }

    /**
     * Whether two aligned boxes have nothing printed between them: no token outside the figures and
     * no other figure in the strip that separates them. False when they are not aligned.
     */
    private static boolean nothingPrintedBetween(
            BoundingBox first,
            BoundingBox second,
            List<Figure> figures,
            Map<Integer, List<BoundingBox>> printedBoxes) {
        double[] strip = stripBetween(first, second);
        if (strip == null) {
            return false;
        }
        if (strip[2] <= strip[0] || strip[3] <= strip[1]) {
            // touching or overlapping
            return true;
        }
        for (Figure figure : figures) {
            BoundingBox box = figure.getTypedAreaBox();
            if (box != null && box != first && box != second && box.getPage() == first.getPage()
                    && centerIn(box, strip)) {
                return false;
            }
        }
        for (BoundingBox token : printedBoxes.getOrDefault(first.getPage(), Collections.emptyList())) {
            if (centerIn(token, strip) && !insideAFigure(token, figures)) {
                return false;
            }
        }
        return true;
    }

    /**
     * The strip between two boxes aligned on one axis, over their common extent, as {x1, y1, x2, y2};
     * x2 <= x1 or y2 <= y1 when they touch or overlap; null when they are not aligned.
     */
    private static double[] stripBetween(BoundingBox first, BoundingBox second) {
        double left = Math.max(first.getX(), second.getX());
        double right = Math.min(first.getX2(), second.getX2());
        double top = Math.max(first.getY(), second.getY());
        double bottom = Math.min(first.getY2(), second.getY2());
        if (right > left) {
            BoundingBox upper = first.getY() <= second.getY() ? first : second;
            BoundingBox lower = upper == first ? second : first;
            return new double[]{left, upper.getY2(), right, lower.getY()};
        }
        if (bottom > top) {
            BoundingBox leftBox = first.getX() <= second.getX() ? first : second;
            BoundingBox rightBox = leftBox == first ? second : first;
            return new double[]{leftBox.getX2(), top, rightBox.getX(), bottom};
        }
        return null;
    }

    private static boolean centerIn(BoundingBox box, double[] strip) {
        double x = box.getX() + box.getWidth() / 2;
        double y = box.getY() + box.getHeight() / 2;
        return x >= strip[0] && x <= strip[2] && y >= strip[1] && y <= strip[3];
    }

    private static boolean insideAFigure(BoundingBox token, List<Figure> figures) {
        double x = token.getX() + token.getWidth() / 2;
        double y = token.getY() + token.getHeight() / 2;
        for (Figure figure : figures) {
            BoundingBox box = figure.getTypedAreaBox();
            if (box != null && box.getPage() == token.getPage()
                    && x >= box.getX() && x <= box.getX2() && y >= box.getY() && y <= box.getY2()) {
                return true;
            }
        }
        return false;
    }

    private static int root(int[] parent, int i) {
        while (parent[i] != i) {
            parent[i] = parent[parent[i]];
            i = parent[i];
        }
        return i;
    }

    /**
     * Gap between two boxes overlapping on one axis, along the other axis (0 when they overlap);
     * infinite when they do not overlap on either axis.
     */
    private static double alignedGap(BoundingBox first, BoundingBox second) {
        double horizontalOverlap = Math.min(first.getX2(), second.getX2()) - Math.max(first.getX(), second.getX());
        double verticalOverlap = Math.min(first.getY2(), second.getY2()) - Math.max(first.getY(), second.getY());
        if (horizontalOverlap > 0) {
            return verticalGap(first, second);
        }
        if (verticalOverlap > 0) {
            return Math.max(0, Math.max(second.getX() - first.getX2(), first.getX() - second.getX2()));
        }
        return Double.MAX_VALUE;
    }

    /** For each graphic, the box around all the figures that hold it. */
    private static Map<GraphicObject, BoundingBox> sharingBoxes(List<Figure> figures) {
        Map<GraphicObject, BoundingBox> boxes = new IdentityHashMap<>();
        for (Figure figure : figures) {
            BoundingBox area = figure.getTypedAreaBox();
            if (area == null || figure.getGraphicObjects() == null) {
                continue;
            }
            for (GraphicObject graphic : figure.getGraphicObjects()) {
                BoundingBox box = boxes.get(graphic);
                boxes.put(graphic, box == null || box.getPage() != area.getPage() ? area : box.boundBox(area));
            }
        }
        return boxes;
    }

    /** Whether two figures share a graphic no larger than all the figures sharing it. */
    private static boolean shareGraphic(Figure first, Figure second, Map<GraphicObject, BoundingBox> sharingBoxes) {
        if (CollectionUtils.isEmpty(first.getGraphicObjects()) || CollectionUtils.isEmpty(second.getGraphicObjects())) {
            return false;
        }
        Set<GraphicObject> firstGraphics = Collections.newSetFromMap(new IdentityHashMap<>());
        firstGraphics.addAll(first.getGraphicObjects());
        for (GraphicObject graphic : second.getGraphicObjects()) {
            BoundingBox sharing = sharingBoxes.get(graphic);
            if (firstGraphics.contains(graphic) && graphic.getBoundingBox() != null && sharing != null
                    && graphic.getBoundingBox().area() <= MAX_SHARED_GRAPHIC_RATIO * sharing.area()) {
                return true;
            }
        }
        return false;
    }

    /** The bitmap regions a caption was bound to, each now a figure. */
    List<Figure> boundBitmapFigures() {
        return new ArrayList<>(boundBitmapRegions);
    }

    /**
     * Remove the "Figure N continued on next page" lines from the captions and table notes of the
     * typed objects, the bound bitmap regions and the kept captions.
     */
    void removeContinuedMarkers() {
        List<Figure> objects = new ArrayList<>(typedObjects);
        objects.addAll(boundBitmapRegions);
        objects.addAll(keptCaptions);
        for (Figure object : objects) {
            removeContinuedMarkers(object);
        }
    }

    static void removeContinuedMarkers(Figure object) {
        List<LayoutToken> captionTokens = object.getCaptionLayoutTokens();
        if (CollectionUtils.isNotEmpty(captionTokens)) {
            List<LayoutToken> cleaned = withoutContinuedMarkers(captionTokens);
            if (cleaned.size() != captionTokens.size()) {
                object.setCaptionLayoutTokens(cleaned);
                object.setCaption(new StringBuilder(text(cleaned)));
                object.setLabeledCaption(null);
            }
        } else if (object.getCaption() != null && CONTINUED_ON_NEXT_PAGE.matcher(object.getCaption()).find()) {
            object.setCaption(
                    new StringBuilder(
                            StringUtils.normalizeSpace(
                                    CONTINUED_ON_NEXT_PAGE.matcher(object.getCaption()).replaceAll(" "))));
        }
        if (object instanceof Table) {
            Table table = (Table) object;
            List<LayoutToken> noteTokens = table.getNoteLayoutTokens();
            if (CollectionUtils.isNotEmpty(noteTokens)) {
                List<LayoutToken> cleaned = withoutContinuedMarkers(noteTokens);
                if (cleaned.size() != noteTokens.size()) {
                    table.setNoteLayoutTokens(cleaned);
                    table.setNote(new StringBuilder(text(cleaned)));
                    table.setLabeledNote(null);
                }
            }
        }
    }

    /**
     * Split a model item at page breaks. The part on the page where its caption starts stays in the
     * item, which is trimmed to it; the parts on other pages become pieces of their own.
     */
    private static List<Piece> split(Figure item, boolean splitPages) {
        List<LayoutToken> tokens = item.getLayoutTokens() != null ? item.getLayoutTokens() : new ArrayList<>();
        Map<Integer, List<LayoutToken>> byPage = tokensByPage(tokens);
        List<Piece> pieces = new ArrayList<>();
        if (!splitPages || byPage.size() <= 1) {
            pieces.add(new Piece(item, true, tokens));
            return pieces;
        }
        int mainPage = byPage.keySet().iterator().next();
        if (CollectionUtils.isNotEmpty(item.getCaptionLayoutTokens())) {
            for (LayoutToken token : item.getCaptionLayoutTokens()) {
                if (!LayoutTokensUtil.isWhitespaceToken(token) && byPage.containsKey(token.getPage())) {
                    mainPage = token.getPage();
                    break;
                }
            }
        }
        Set<LayoutToken> moved = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Map.Entry<Integer, List<LayoutToken>> entry : byPage.entrySet()) {
            if (entry.getKey() != mainPage) {
                moved.addAll(entry.getValue());
            }
        }
        trim(item, moved);
        pieces.add(new Piece(item, true, item.getLayoutTokens()));
        for (Map.Entry<Integer, List<LayoutToken>> entry : byPage.entrySet()) {
            if (entry.getKey() != mainPage) {
                pieces.add(new Piece(item, false, entry.getValue()));
            }
        }
        return pieces;
    }

    /** Tokens grouped by page in their order; whitespace goes with the token before it. */
    private static Map<Integer, List<LayoutToken>> tokensByPage(List<LayoutToken> tokens) {
        Map<Integer, List<LayoutToken>> byPage = new LinkedHashMap<>();
        List<LayoutToken> leading = new ArrayList<>();
        Integer current = null;
        for (LayoutToken token : tokens) {
            if (LayoutTokensUtil.isWhitespaceToken(token) || token.getPage() < 1) {
                if (current == null) {
                    leading.add(token);
                } else {
                    byPage.get(current).add(token);
                }
                continue;
            }
            current = token.getPage();
            List<LayoutToken> pageTokens = byPage.computeIfAbsent(current, page -> new ArrayList<>());
            if (!leading.isEmpty()) {
                pageTokens.addAll(leading);
                leading.clear();
            }
            pageTokens.add(token);
        }
        return byPage;
    }

    /** Remove the given tokens from every token list and text of a model item. */
    private static void trim(Figure item, Set<LayoutToken> moved) {
        item.setLayoutTokens(without(item.getLayoutTokens(), moved));
        List<LayoutToken> captionTokens = item.getCaptionLayoutTokens();
        if (CollectionUtils.isNotEmpty(captionTokens)) {
            List<LayoutToken> kept = without(captionTokens, moved);
            if (kept.size() != captionTokens.size()) {
                item.setCaptionLayoutTokens(kept);
                item.setCaption(new StringBuilder(text(kept)));
                item.setLabeledCaption(null);
            }
        }
        if (item instanceof Table) {
            Table table = (Table) item;
            table.getContentTokens().removeIf(moved::contains);
            List<LayoutToken> noteTokens = table.getNoteLayoutTokens();
            if (CollectionUtils.isNotEmpty(noteTokens)) {
                List<LayoutToken> kept = without(noteTokens, moved);
                if (kept.size() != noteTokens.size()) {
                    table.setNoteLayoutTokens(kept);
                    table.setNote(new StringBuilder(text(kept)));
                    table.setLabeledNote(null);
                }
            }
        }
    }

    private static List<LayoutToken> without(List<LayoutToken> tokens, Set<LayoutToken> removed) {
        List<LayoutToken> kept = new ArrayList<>();
        if (tokens != null) {
            for (LayoutToken token : tokens) {
                if (!removed.contains(token)) {
                    kept.add(token);
                }
            }
        }
        return kept;
    }

    /**
     * Bind a piece to an object next to it: as its caption when it has none (for a table, only a
     * piece with a label or a model caption), else to the notes of a table or the end of the caption
     * of a figure.
     */
    private static void bind(Piece piece, Figure target, MergeResult result) {
        boolean pieceHasCaption = piece.labelled()
                || (piece.main && hasCaption(piece.item));
        if (!hasCaption(target) && (pieceHasCaption || !(target instanceof Table))) {
            setCaption(target, piece);
            if (piece.main && piece.item instanceof Table && target instanceof Table) {
                Table itemTable = (Table) piece.item;
                if (StringUtils.isNotBlank(itemTable.getNote())) {
                    appendNote((Table) target, itemTable.getNoteLayoutTokens(), itemTable.getNote());
                }
            }
            result.asCaption++;
        } else if (target instanceof Table) {
            appendNote((Table) target, withoutLabel(piece), null);
            result.asNote++;
        } else {
            appendText(target, withoutLabel(piece));
            result.asCaptionText++;
        }
        cover(target, piece);
        piece.boundTo = target;
    }

    /**
     * Give an object without caption the head, label and caption of a piece. The model ones are
     * taken when the piece is a whole model item with a head, else they are read from its text.
     */
    private static void setCaption(Figure target, Piece piece) {
        Figure item = piece.item;
        if (piece.main && StringUtils.isNotBlank(item.getHeader())) {
            target.setHeader(new StringBuilder(item.getHeader()));
            target.setLabel(new StringBuilder(StringUtils.defaultString(item.getLabel())));
            target.setCaption(new StringBuilder(StringUtils.defaultString(item.getCaption())));
            target.setCaptionLayoutTokens(
                    item.getCaptionLayoutTokens() != null
                            ? new ArrayList<>(item.getCaptionLayoutTokens())
                            : new ArrayList<>());
            target.setLabeledCaption(item.getLabeledCaption());
            return;
        }
        List<LayoutToken> captionTokens = piece.tokens;
        if (piece.labelled() || piece.continued()) {
            int labelTokens = tokenCountUpTo(piece.tokens, piece.label.end);
            target.setHeader(new StringBuilder(text(piece.tokens.subList(0, labelTokens))));
            target.setLabel(new StringBuilder(piece.label.number));
            captionTokens = piece.tokens.subList(labelTokens, piece.tokens.size());
        }
        captionTokens = withoutContinuedMarkers(captionTokens);
        target.setCaption(new StringBuilder(text(captionTokens)));
        target.setCaptionLayoutTokens(new ArrayList<>(captionTokens));
        target.setLabeledCaption(null);
    }

    /**
     * The object now also covers the piece on the page, when they are on the same page: a caption
     * bound across pages (legend list, continuation) stays out of the coordinates of the object.
     */
    private static void cover(Figure target, Piece piece) {
        BoundingBox position = position(target);
        if (piece.box != null && position != null && position.getPage() == piece.box.getPage()) {
            target.addLayoutTokens(piece.tokens);
        }
    }

    /** Append tokens to the caption of an object. */
    private static void appendText(Figure target, List<LayoutToken> tokens) {
        String text = text(tokens);
        if (StringUtils.isBlank(text)) {
            return;
        }
        if (StringUtils.isNotBlank(target.getCaption())) {
            target.appendCaption(" ");
        }
        target.appendCaption(text);
        if (target.getCaptionLayoutTokens() == null) {
            target.setCaptionLayoutTokens(new ArrayList<>());
        }
        target.appendCaptionLayoutTokens(tokens);
        // the labelled caption no longer matches the caption tokens
        target.setLabeledCaption(null);
    }

    /** The tokens of a piece after its label. */
    private static List<LayoutToken> withoutLabel(Piece piece) {
        if (!piece.labelled() && !piece.continued()) {
            return piece.tokens;
        }
        return piece.tokens.subList(tokenCountUpTo(piece.tokens, piece.label.end), piece.tokens.size());
    }

    /** Number of leading tokens whose text lies within the first {@code offset} characters. */
    private static int tokenCountUpTo(List<LayoutToken> tokens, int offset) {
        int position = 0;
        int count = 0;
        for (LayoutToken token : tokens) {
            String tokenText = StringUtils.defaultString(token.getText());
            if (position + tokenText.length() > offset) {
                break;
            }
            position += tokenText.length();
            count++;
        }
        return count;
    }

    /** The tokens without those of the "Figure N continued on next page" lines. */
    static List<LayoutToken> withoutContinuedMarkers(List<LayoutToken> tokens) {
        String text = LayoutTokensUtil.toText(tokens);
        Matcher matcher = CONTINUED_ON_NEXT_PAGE.matcher(text);
        List<int[]> spans = new ArrayList<>();
        while (matcher.find()) {
            spans.add(new int[]{matcher.start(), matcher.end()});
        }
        if (spans.isEmpty()) {
            return tokens;
        }
        List<LayoutToken> kept = new ArrayList<>();
        int position = 0;
        for (LayoutToken token : tokens) {
            int start = position;
            position += StringUtils.defaultString(token.getText()).length();
            boolean inSpan = false;
            for (int[] span : spans) {
                if (start < span[1] && position > span[0]) {
                    inSpan = true;
                    break;
                }
            }
            if (!inSpan) {
                kept.add(token);
            }
        }
        return kept;
    }

    /** The typed object, bound bitmap region or kept caption with this label, null if none. */
    private Figure findByLabel(ItemLabel label) {
        List<Figure> objects = new ArrayList<>(typedObjects);
        objects.addAll(boundBitmapRegions);
        objects.addAll(keptCaptions);
        for (Figure object : objects) {
            if (label.sameAs(objectLabel(object))) {
                return object;
            }
        }
        return null;
    }

    /**
     * Bind, in order, the labelled captions of one kind left unbound to the captionless typed
     * objects of the same kind, when there are as many of each: a legend list, whose figures or
     * tables are on other pages.
     */
    private void bindByOrder(List<Piece> pieces, boolean tables, MergeResult result) {
        List<Piece> captions = pieces.stream()
                .filter(piece -> piece.boundTo == null && piece.labelled() && piece.label.table == tables)
                .collect(Collectors.toList());
        if (captions.isEmpty()) {
            return;
        }
        List<Figure> captionless;
        if (tables) {
            captionless = typedObjects.stream()
                    .filter(object -> !hasCaption(object) && object instanceof Table)
                    .sorted(POSITION_ORDER)
                    .collect(Collectors.toList());
        } else {
            // the panels of one figure count once: the caption goes to the first of them
            captionless = panelGroups(typedFigures(), printedBoxes).stream()
                    .filter(group -> group.stream().noneMatch(TypedAreaMerger::hasCaption))
                    .map(group -> group.get(0))
                    .collect(Collectors.toList());
        }
        if (captionless.size() != captions.size()) {
            return;
        }
        captions.sort(
                Comparator.comparing((Piece piece) -> piece.label.number.startsWith("S"))
                        .thenComparingInt(piece -> Integer.parseInt(piece.label.number.replaceAll("\\D", ""))));
        for (int i = 1; i < captions.size(); i++) {
            if (captions.get(i).label.number.equals(captions.get(i - 1).label.number)) {
                return;
            }
        }
        for (int i = 0; i < captions.size(); i++) {
            bind(captions.get(i), captionless.get(i), result);
            result.byOrder++;
        }
    }

    /**
     * The object whose caption is cut at the bottom of the previous page and continues with this
     * piece: the piece is at the top of its page, the caption ends at the bottom of the previous
     * one, in the middle of a sentence, and both have about the same width and horizontal position.
     */
    private Figure captionCutOnPreviousPage(Piece piece) {
        if (piece.box == null || piece.box.getPage() <= 1) {
            return null;
        }
        double[] size = pageSizes.get(piece.box.getPage());
        double[] previousSize = pageSizes.get(piece.box.getPage() - 1);
        if (size == null || previousSize == null || piece.box.getY() > PAGE_EDGE_SHARE * size[1]) {
            return null;
        }
        List<Figure> objects = new ArrayList<>(typedObjects);
        objects.addAll(boundBitmapRegions);
        objects.addAll(keptCaptions);
        Figure best = null;
        double bestBottom = -1;
        for (Figure object : objects) {
            if (CollectionUtils.isEmpty(object.getCaptionLayoutTokens())) {
                continue;
            }
            BoundingBox captionBox = tokenBoxesByPage(object.getCaptionLayoutTokens()).get(piece.box.getPage() - 1);
            if (captionBox == null || captionBox.getY2() < (1 - PAGE_EDGE_SHARE) * previousSize[1]) {
                continue;
            }
            // the caption must end on that page, in the middle of a sentence
            LayoutToken last = lastNonWhitespace(object.getCaptionLayoutTokens());
            if (last == null || last.getPage() != piece.box.getPage() - 1
                    || SENTENCE_END.matcher(text(withoutContinuedMarkers(object.getCaptionLayoutTokens()))).find()) {
                continue;
            }
            if (Math.abs(captionBox.getWidth() - piece.box.getWidth()) > MAX_CONTINUATION_WIDTH_DIFFERENCE
                    * captionBox.getWidth()
                    || horizontalOverlap(captionBox, piece.box) < MIN_CONTINUATION_HORIZONTAL_OVERLAP) {
                continue;
            }
            if (captionBox.getY2() > bestBottom) {
                bestBottom = captionBox.getY2();
                best = object;
            }
        }
        return best;
    }

    private static LayoutToken lastNonWhitespace(List<LayoutToken> tokens) {
        for (int i = tokens.size() - 1; i >= 0; i--) {
            if (!LayoutTokensUtil.isWhitespaceToken(tokens.get(i)) && !LayoutTokensUtil.noCoords(tokens.get(i))) {
                return tokens.get(i);
            }
        }
        return null;
    }

    private static void logUnattached(Piece piece) {
        LOGGER.debug(
                "Not attached to a typed area: {} (page {}): {}",
                piece.item instanceof Table ? "table" : "figure",
                piece.box != null ? piece.box.getPage() : piece.item.getPage(),
                text(piece.tokens));
    }

    private static boolean hasCaption(Figure object) {
        return StringUtils.isNotBlank(object.getHeader()) || StringUtils.isNotBlank(object.getCaption());
    }

    /** Whether a box lies above another one, its middle higher than the top of the other. */
    private static boolean isAbove(BoundingBox box, BoundingBox other) {
        if (box == null || other == null) {
            return false;
        }
        return box.getY() + box.getHeight() / 2 < other.getY();
    }

    /**
     * The typed object a model item joins: on the same page, overlapping it horizontally for at least
     * half of the narrower of the two, and separated from it vertically by at most two lines of the
     * model item; the closest one if several qualify, null if none.
     */
    static Figure findAttachTarget(Figure item, List<? extends Figure> typedObjects) {
        if (CollectionUtils.isEmpty(item.getLayoutTokens()) || CollectionUtils.isEmpty(typedObjects)) {
            return null;
        }
        return closestObject(item.getLayoutTokens(), typedObjects, object -> true, MAX_ATTACH_GAP_LINES);
    }

    private static Figure closestObject(Piece piece, List<? extends Figure> objects, Predicate<Figure> allowed) {
        if (CollectionUtils.isEmpty(piece.tokens) || CollectionUtils.isEmpty(objects)) {
            return null;
        }
        return closestObject(piece.tokens, objects, allowed, MAX_ATTACH_GAP_LINES);
    }

    private static Figure closestObject(
            List<LayoutToken> tokens,
            List<? extends Figure> objects,
            Predicate<Figure> allowed,
            double maxGapLines) {
        double maxGap = maxGapLines * lineHeight(tokens);
        Figure best = null;
        double bestGap = Double.MAX_VALUE;
        for (BoundingBox itemBox : tokenBoxesByPage(tokens).values()) {
            for (Figure object : objects) {
                BoundingBox areaBox = object.getTypedAreaBox();
                if (areaBox == null || areaBox.getPage() != itemBox.getPage() || !allowed.test(object)) {
                    continue;
                }
                if (horizontalOverlap(itemBox, areaBox) < MIN_ATTACH_HORIZONTAL_OVERLAP) {
                    continue;
                }
                double gap = verticalGap(itemBox, areaBox);
                if (gap <= maxGap && gap < bestGap) {
                    bestGap = gap;
                    best = object;
                }
            }
        }
        return best;
    }

    private static void appendNote(Table table, List<LayoutToken> tokens, String noteText) {
        List<LayoutToken> noteTokens = tokens == null ? Collections.emptyList() : tokens;
        String text = noteText != null ? noteText.trim() : text(noteTokens);
        if (StringUtils.isBlank(text)) {
            return;
        }
        if (table.getNote() == null) {
            table.setNote(new StringBuilder());
        }
        if (StringUtils.isNotBlank(table.getNote())) {
            table.appendNote(" ");
        }
        table.appendNote(text);
        for (LayoutToken token : noteTokens) {
            table.addNoteLayoutToken(token);
        }
        // the labelled note no longer matches the note tokens
        table.setLabeledNote(null);
    }

    private static String text(List<LayoutToken> tokens) {
        return LayoutTokensUtil.normalizeText(LayoutTokensUtil.toText(tokens)).trim();
    }

    /** Union of the boxes of the tokens on each page, whitespace and tokens without coordinates left out. */
    private static Map<Integer, BoundingBox> tokenBoxesByPage(List<LayoutToken> tokens) {
        Map<Integer, BoundingBox> boxes = new HashMap<>();
        for (LayoutToken token : tokens) {
            if (LayoutTokensUtil.isWhitespaceToken(token) || LayoutTokensUtil.noCoords(token)) {
                continue;
            }
            BoundingBox box = BoundingBox.fromPointAndDimensions(
                    token.getPage(),
                    token.getX(),
                    token.getY(),
                    token.getWidth(),
                    token.getHeight());
            boxes.merge(token.getPage(), box, BoundingBox::boundBox);
        }
        return boxes;
    }

    /** Median height of the tokens, the default line height when none has one. */
    private static double lineHeight(List<LayoutToken> tokens) {
        List<Double> heights = tokens.stream()
                .filter(token -> !LayoutTokensUtil.isWhitespaceToken(token) && token.getHeight() > 0)
                .map(LayoutToken::getHeight)
                .sorted()
                .collect(Collectors.toList());
        return heights.isEmpty() ? DEFAULT_LINE_HEIGHT : heights.get(heights.size() / 2);
    }

    /** Vertical distance between two boxes, 0 when they overlap vertically. */
    private static double verticalGap(BoundingBox first, BoundingBox second) {
        return Math.max(0, Math.max(second.getY() - first.getY2(), first.getY() - second.getY2()));
    }

    /** Horizontal overlap of two boxes as a share of the narrower one. */
    private static double horizontalOverlap(BoundingBox first, BoundingBox second) {
        double overlap = Math.min(first.getX2(), second.getX2()) - Math.max(first.getX(), second.getX());
        double narrower = Math.min(first.getWidth(), second.getWidth());
        if (overlap <= 0 || narrower <= 0) {
            return 0;
        }
        return overlap / narrower;
    }

    // ------------------------------------------------------------------ order and ids

    /** Where a figure or table is: its typed area, else its first graphic, else its first token. */
    static BoundingBox position(Figure figure) {
        if (figure.getTypedAreaBox() != null) {
            return figure.getTypedAreaBox();
        }
        BoundingBox graphicBox = firstBoundingBox(figure);
        if (graphicBox != null) {
            return graphicBox;
        }
        if (figure.getLayoutTokens() != null) {
            for (LayoutToken token : figure.getLayoutTokens()) {
                if (!LayoutTokensUtil.isWhitespaceToken(token) && !LayoutTokensUtil.noCoords(token)) {
                    return BoundingBox.fromPointAndDimensions(
                            token.getPage(),
                            token.getX(),
                            token.getY(),
                            token.getWidth(),
                            token.getHeight());
                }
            }
        }
        return null;
    }

    /** Reading order of figures and tables: page, then top, then left; unknown positions last. */
    static final Comparator<Figure> POSITION_ORDER = Comparator.comparing(
            TypedAreaMerger::position,
            Comparator.nullsLast(
                    Comparator.comparingInt(BoundingBox::getPage)
                            .thenComparingDouble(BoundingBox::getY)
                            .thenComparingDouble(BoundingBox::getX)));

    /** Sort figures or tables by position, see {@link #POSITION_ORDER}. */
    static void sortByPosition(List<? extends Figure> figures) {
        if (figures != null) {
            figures.sort(POSITION_ORDER);
        }
    }

    /** Number the figures or tables 0, 1, 2... in the order of the body list, then the annex list. */
    static void numberInOrder(List<? extends Figure> body, List<? extends Figure> annex) {
        int next = 0;
        if (body != null) {
            for (Figure figure : body) {
                figure.setId(String.valueOf(next++));
            }
        }
        if (annex != null) {
            for (Figure figure : annex) {
                figure.setId(String.valueOf(next++));
            }
        }
    }

    /**
     * Where the ANNEX segment begins, as {page, y}, or null when the document has no annex.
     *
     * Typed areas come from a detector and carry page coordinates but no position in the token
     * stream, and a region that is pure artwork captures no tokens at all, so the body/annex
     * decision has to be made geometrically rather than by token index.
     */
    static double[] annexStartPosition(Document doc) {
        SortedSet<DocumentPiece> annexParts = doc.getDocumentPart(SegmentationLabels.ANNEX);
        if (CollectionUtils.isEmpty(annexParts)) {
            return null;
        }
        List<LayoutToken> tokenizations = doc.getTokenizations();
        if (CollectionUtils.isEmpty(tokenizations)) {
            return null;
        }
        int firstTokenPos = Integer.MAX_VALUE;
        for (DocumentPiece piece : annexParts) {
            firstTokenPos = Math.min(firstTokenPos, piece.getLeft().getTokenDocPos());
        }
        if (firstTokenPos < 0 || firstTokenPos >= tokenizations.size()) {
            return null;
        }
        LayoutToken first = tokenizations.get(firstTokenPos);
        return new double[]{first.getPage(), first.getY()};
    }

    /** First graphic bounding box of a figure or table, or null if it has none. */
    static BoundingBox firstBoundingBox(Figure figure) {
        if (CollectionUtils.isEmpty(figure.getGraphicObjects())) {
            return null;
        }
        return figure.getGraphicObjects().get(0).getBoundingBox();
    }

    /**
     * Give an id to every figure (or table) that has none, numbering after the highest id already
     * assigned in the body and annex lists, body first, so the ids of the native ones are kept and
     * stay unique.
     */
    static void assignMissingIds(List<? extends Figure> body, List<? extends Figure> annex) {
        List<Figure> all = new ArrayList<>();
        if (body != null) {
            all.addAll(body);
        }
        if (annex != null) {
            all.addAll(annex);
        }
        int next = 0;
        for (Figure figure : all) {
            if (figure.getId() != null) {
                try {
                    next = Math.max(next, Integer.parseInt(figure.getId()) + 1);
                } catch (NumberFormatException e) {
                    // non-numeric ids cannot collide with the numbers given here
                }
            }
        }
        for (Figure figure : all) {
            if (figure.getId() == null) {
                figure.setId(String.valueOf(next++));
            }
        }
    }

    /** Find captionless figures covered by a caption-bearing figure on the same page. */
    static Set<Figure> findCaptionlessDuplicateFigures(List<Figure> figures) {
        Set<Figure> duplicates = Collections.newSetFromMap(new IdentityHashMap<>());
        if (CollectionUtils.size(figures) < 2) {
            return duplicates;
        }
        List<Figure> captionedFigures = figures.stream()
                .filter(TypedAreaMerger::hasUsableCaption)
                .collect(Collectors.toList());
        for (Figure candidate : figures) {
            if (hasUsableCaption(candidate) || CollectionUtils.isEmpty(candidate.getCoordinates())) {
                continue;
            }
            for (Figure captioned : captionedFigures) {
                if (sameFigure(candidate, captioned)) {
                    duplicates.add(candidate);
                    break;
                }
            }
        }
        return duplicates;
    }

    private static boolean hasUsableCaption(Figure figure) {
        return figure != null && StringUtils.trimToEmpty(figure.getCaption()).length() >= MIN_FIGURE_CAPTION_CHARS;
    }

    /**
     * Union of a figure's boxes on each page it appears on. A figure is compared as one
     * region per page, not box by box: a typed area spans the panels of a whole figure
     * while the native figure carries one box per panel, so no individual pair need reach
     * the coverage threshold even when the two clearly describe the same figure.
     */
    private static Map<Integer, BoundingBox> pageBoxes(Figure figure) {
        Map<Integer, BoundingBox> boxes = new HashMap<>();
        for (BoundingBox box : figure.getCoordinates()) {
            boxes.merge(box.getPage(), box, BoundingBox::boundBox);
        }
        return boxes;
    }

    private static boolean sameFigure(Figure first, Figure second) {
        Map<Integer, BoundingBox> secondBoxes = pageBoxes(second);
        for (Map.Entry<Integer, BoundingBox> entry : pageBoxes(first).entrySet()) {
            BoundingBox firstBox = entry.getValue();
            BoundingBox secondBox = secondBoxes.get(entry.getKey());
            if (secondBox == null) {
                continue;
            }
            double intersectionWidth = Math.min(firstBox.getX2(), secondBox.getX2())
                    - Math.max(firstBox.getX(), secondBox.getX());
            double intersectionHeight = Math.min(firstBox.getY2(), secondBox.getY2())
                    - Math.max(firstBox.getY(), secondBox.getY());
            if (intersectionWidth <= 0 || intersectionHeight <= 0) {
                continue;
            }
            double smallerArea = Math.min(firstBox.area(), secondBox.area());
            if (smallerArea > 0
                    && intersectionWidth * intersectionHeight / smallerArea >= MIN_DUPLICATE_FIGURE_COVERAGE) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a region lies at or after the start of the annex. Unknown position counts as
     * body: the body is where a figure belongs unless we can show otherwise.
     */
    static boolean startsAfter(BoundingBox box, double[] annexStart) {
        if (annexStart == null || box == null) {
            return false;
        }
        if (box.getPage() != (int) annexStart[0]) {
            return box.getPage() > annexStart[0];
        }
        return box.getY() >= annexStart[1];
    }
}
