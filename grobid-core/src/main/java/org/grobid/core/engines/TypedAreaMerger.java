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
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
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
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.utilities.LayoutTokensUtil;

/**
 * Merging of the figures and tables built from typed areas with those found by the fulltext model:
 * attachment of the model ones to the typed ones, placement in the body or the annex, removal of
 * captionless duplicates, and ids.
 */
final class TypedAreaMerger {

    private static final Logger LOGGER = LoggerFactory.getLogger(TypedAreaMerger.class);

    private static final int MIN_FIGURE_CAPTION_CHARS = 10;
    private static final double MIN_DUPLICATE_FIGURE_COVERAGE = 0.5;

    private TypedAreaMerger() {
    }

    /** Largest vertical gap, in lines of the model item, between a model item and the typed area it joins. */
    private static final double MAX_ATTACH_GAP_LINES = 2.0;
    /** Smallest horizontal overlap, as a share of the narrower box, for a model item to join a typed area. */
    private static final double MIN_ATTACH_HORIZONTAL_OVERLAP = 0.5;
    private static final double DEFAULT_LINE_HEIGHT = 10.0;

    /** What became of the figures or tables found by the fulltext model, see {@link #attachToTypedObjects}. */
    static final class AttachResult {
        final List<Figure> attached = new ArrayList<>();
        final List<Figure> unattached = new ArrayList<>();
        /** model items that gave its head, label and caption to a typed figure or table without one */
        int asCaption = 0;
        /** model items added to the notes of a typed table that already had a caption */
        int asNote = 0;
        /** model items appended to the caption of a typed figure that already had one */
        int asCaptionText = 0;
    }

    /**
     * Attach each figure or table found by the fulltext model to the typed figure or table directly
     * above or below it on the same page, whatever their types (the notes under a table are often
     * labelled as a figure). The typed object takes the head, label and caption of the model item if
     * it has none; otherwise the model item text goes to the notes of a typed table, or to the
     * caption of a typed figure. Model items with no typed object close enough are left unattached.
     */
    static AttachResult attachToTypedObjects(List<? extends Figure> modelItems, List<? extends Figure> typedObjects) {
        AttachResult result = new AttachResult();
        if (CollectionUtils.isEmpty(modelItems)) {
            return result;
        }
        for (Figure item : modelItems) {
            Figure target = CollectionUtils.isEmpty(typedObjects) ? null : findAttachTarget(item, typedObjects);
            if (target == null) {
                result.unattached.add(item);
                LOGGER.debug(
                        "Not attached to a typed area: {} (page {}): {}",
                        item instanceof Table ? "table" : "figure",
                        item.getPage(),
                        text(item.getLayoutTokens()));
            } else {
                attach(item, target, result);
                result.attached.add(item);
            }
        }
        return result;
    }

    /**
     * The typed object a model item joins: on the same page, overlapping it horizontally for at least
     * half of the narrower of the two, and separated from it vertically by at most two lines of the
     * model item; the closest one if several qualify, null if none.
     */
    static Figure findAttachTarget(Figure item, List<? extends Figure> typedObjects) {
        List<LayoutToken> tokens = item.getLayoutTokens();
        if (CollectionUtils.isEmpty(tokens)) {
            return null;
        }
        double maxGap = MAX_ATTACH_GAP_LINES * lineHeight(tokens);
        Figure best = null;
        double bestGap = Double.MAX_VALUE;
        for (BoundingBox itemBox : tokenBoxesByPage(tokens).values()) {
            for (Figure typed : typedObjects) {
                BoundingBox areaBox = typed.getTypedAreaBox();
                if (areaBox == null || areaBox.getPage() != itemBox.getPage()) {
                    continue;
                }
                if (horizontalOverlap(itemBox, areaBox) < MIN_ATTACH_HORIZONTAL_OVERLAP) {
                    continue;
                }
                double gap = verticalGap(itemBox, areaBox);
                if (gap <= maxGap && gap < bestGap) {
                    bestGap = gap;
                    best = typed;
                }
            }
        }
        return best;
    }

    private static void attach(Figure item, Figure target, AttachResult result) {
        boolean targetHasCaption = StringUtils.isNotBlank(target.getHeader())
                || StringUtils.isNotBlank(target.getCaption());
        boolean itemHasCaption = StringUtils.isNotBlank(item.getHeader())
                || StringUtils.isNotBlank(item.getCaption());
        if (!targetHasCaption && itemHasCaption) {
            target.setHeader(new StringBuilder(item.getHeader()));
            target.setLabel(new StringBuilder(item.getLabel()));
            target.setCaption(new StringBuilder(item.getCaption()));
            target.setCaptionLayoutTokens(new ArrayList<>(item.getCaptionLayoutTokens()));
            target.setLabeledCaption(item.getLabeledCaption());
            if (item instanceof Table && target instanceof Table) {
                Table itemTable = (Table) item;
                if (StringUtils.isNotBlank(itemTable.getNote())) {
                    appendNote((Table) target, itemTable.getNoteLayoutTokens(), itemTable.getNote());
                }
            }
            result.asCaption++;
        } else if (target instanceof Table) {
            appendNote((Table) target, item.getLayoutTokens(), null);
            result.asNote++;
        } else if (!targetHasCaption) {
            // nothing labelled as head or caption in the model item: its whole text is the caption
            target.setCaption(new StringBuilder(text(item.getLayoutTokens())));
            target.setCaptionLayoutTokens(new ArrayList<>(item.getLayoutTokens()));
            target.setLabeledCaption(null);
            result.asCaption++;
        } else {
            target.appendCaption(" " + text(item.getLayoutTokens()));
            if (target.getCaptionLayoutTokens() == null) {
                target.setCaptionLayoutTokens(new ArrayList<>());
            }
            target.appendCaptionLayoutTokens(item.getLayoutTokens());
            // the labelled caption no longer matches the caption tokens
            target.setLabeledCaption(null);
            result.asCaptionText++;
        }
        // the typed object now also covers the model item on the page
        target.addLayoutTokens(item.getLayoutTokens());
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
