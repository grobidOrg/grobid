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

import org.grobid.core.data.Figure;
import org.grobid.core.document.Document;
import org.grobid.core.document.DocumentPiece;
import org.grobid.core.engines.label.SegmentationLabels;
import org.grobid.core.layout.BoundingBox;
import org.grobid.core.layout.LayoutToken;

/**
 * Merging of the figures and tables built from typed areas with those found by the fulltext model:
 * placement in the body or the annex, removal of captionless duplicates, and ids.
 */
final class TypedAreaMerger {

    private static final int MIN_FIGURE_CAPTION_CHARS = 10;
    private static final double MIN_DUPLICATE_FIGURE_COVERAGE = 0.5;

    private TypedAreaMerger() {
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
