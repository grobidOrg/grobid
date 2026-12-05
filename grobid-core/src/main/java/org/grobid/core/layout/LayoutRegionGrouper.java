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
package org.grobid.core.layout;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Turns the boxes of a PP-DocLayout detector into GROBID typed areas: one figure or table
 * area per caption, plus the page headers, footers and numbers as paratext.
 *
 * The detector fires on each panel of a composite figure, so a six-panel figure comes as
 * six boxes. Every figure (table) box is assigned to its nearest figure (table) caption on
 * the same page, and the boxes sharing a caption are merged with it into one area. A box
 * with no caption within {@link #MAX_CAPTION_DISTANCE} stays an area on its own, so
 * uncaptioned artwork is kept. Before that, boxes smaller than {@link #MIN_BOX_AREA} and
 * boxes contained in a larger box of the same kind are dropped.
 *
 * This is the "grouping" strategy of the caption merging step of the grobid-alignment
 * pipeline (lm-inference local/caption_merging.py), with the same label sets and limits,
 * so detection inside GROBID produces the areas that were evaluated with that pipeline.
 */
public class LayoutRegionGrouper {

    /** Minimum box area in square points (MINIMUM_VECTOR_BOX_AREA of the vector graphic boxes). */
    public static final double MIN_BOX_AREA = 3000;

    /** Farthest a caption can be from a box, edge to edge in points, to take it in its area. */
    public static final double MAX_CAPTION_DISTANCE = 400.0;

    static final Set<String> FIGURE_LABELS = Set.of("figure", "image", "chart");
    static final Set<String> FIGURE_CAPTION_LABELS = Set.of("figure_title", "chart_title");
    static final Set<String> TABLE_LABELS = Set.of("table");
    static final Set<String> TABLE_CAPTION_LABELS = Set.of("table_title");
    static final Set<String> PARATEXT_LABELS = Set.of("header", "header_image", "footer", "number");

    /** A box in whole points, the precision of the area files the pipeline produced. */
    private static final class Box {
        final int page;
        final double x1;
        final double y1;
        final double x2;
        final double y2;

        Box(int page, double x1, double y1, double x2, double y2) {
            this.page = page;
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
        }

        static Box of(LayoutRegion region) {
            // truncated like the pipeline did when it wrote the detector output
            double x = (int) region.getX();
            double y = (int) region.getY();
            return new Box(region.getPage(), x, y, x + (int) region.getWidth(), y + (int) region.getHeight());
        }

        double area() {
            return (x2 - x1) * (y2 - y1);
        }

        boolean contains(Box inner) {
            return x1 <= inner.x1 && y1 <= inner.y1 && x2 >= inner.x2 && y2 >= inner.y2;
        }

        /** Edge-to-edge distance, 0 when the boxes touch or overlap. */
        double gap(Box other) {
            double dx = Math.max(0.0, Math.max(other.x1 - x2, x1 - other.x2));
            double dy = Math.max(0.0, Math.max(other.y1 - y2, y1 - other.y2));
            return Math.sqrt(dx * dx + dy * dy);
        }

        TypedArea toTypedArea(AreaType type) {
            return new TypedArea(page, (int) x1, (int) y1, (int) (x2 - x1), (int) (y2 - y1), type);
        }
    }

    private LayoutRegionGrouper() {
    }

    public static List<TypedArea> toTypedAreas(List<LayoutRegion> regions) {
        List<Box> figures = new ArrayList<>();
        List<Box> figureCaptions = new ArrayList<>();
        List<Box> tables = new ArrayList<>();
        List<Box> tableCaptions = new ArrayList<>();
        List<Box> paratexts = new ArrayList<>();
        for (LayoutRegion region : regions) {
            String label = region.getLabel() == null ? "" : region.getLabel().toLowerCase();
            Box box = Box.of(region);
            if (FIGURE_LABELS.contains(label)) {
                figures.add(box);
            } else if (FIGURE_CAPTION_LABELS.contains(label)) {
                figureCaptions.add(box);
            } else if (TABLE_LABELS.contains(label)) {
                tables.add(box);
            } else if (TABLE_CAPTION_LABELS.contains(label)) {
                tableCaptions.add(box);
            } else if (PARATEXT_LABELS.contains(label)) {
                paratexts.add(box);
            }
        }

        List<TypedArea> areas = new ArrayList<>();
        for (Box box : group(figures, figureCaptions)) {
            areas.add(box.toTypedArea(AreaType.FIGURE));
        }
        for (Box box : group(tables, tableCaptions)) {
            areas.add(box.toTypedArea(AreaType.TABLE));
        }
        for (Box box : paratexts) {
            areas.add(box.toTypedArea(AreaType.PARATEXT));
        }
        // stable: areas at the same height keep the figure, table, paratext order
        areas.sort(Comparator.comparingInt(TypedArea::getPage).thenComparingDouble(TypedArea::getY));
        return areas;
    }

    /** One box per caption holding all the boxes nearest to it, then the boxes with no caption. */
    private static List<Box> group(List<Box> boxes, List<Box> captions) {
        Map<Integer, List<Box>> groups = new TreeMap<>();
        List<Box> orphans = new ArrayList<>();
        for (Box box : prefilter(boxes)) {
            int best = -1;
            double bestDistance = 0;
            for (int i = 0; i < captions.size(); i++) {
                Box caption = captions.get(i);
                if (caption.page != box.page) {
                    continue;
                }
                double distance = box.gap(caption);
                if (best < 0 || distance < bestDistance) {
                    best = i;
                    bestDistance = distance;
                }
            }
            if (best >= 0 && bestDistance <= MAX_CAPTION_DISTANCE) {
                groups.computeIfAbsent(best, k -> new ArrayList<>()).add(box);
            } else {
                orphans.add(box);
            }
        }

        List<Box> merged = new ArrayList<>();
        for (Map.Entry<Integer, List<Box>> group : groups.entrySet()) {
            List<Box> members = new ArrayList<>(group.getValue());
            members.add(captions.get(group.getKey()));
            merged.add(union(members));
        }
        merged.addAll(orphans);
        return merged;
    }

    private static List<Box> prefilter(List<Box> boxes) {
        List<Box> kept = new ArrayList<>();
        for (Box box : boxes) {
            if (box.area() >= MIN_BOX_AREA) {
                kept.add(box);
            }
        }
        List<Box> result = new ArrayList<>();
        for (Box box : kept) {
            boolean contained = false;
            for (Box other : kept) {
                if (other != box && other.page == box.page && other.area() > box.area() && other.contains(box)) {
                    contained = true;
                    break;
                }
            }
            if (!contained) {
                result.add(box);
            }
        }
        return result;
    }

    private static Box union(List<Box> boxes) {
        double x1 = Double.MAX_VALUE;
        double y1 = Double.MAX_VALUE;
        double x2 = -Double.MAX_VALUE;
        double y2 = -Double.MAX_VALUE;
        for (Box box : boxes) {
            x1 = Math.min(x1, box.x1);
            y1 = Math.min(y1, box.y1);
            x2 = Math.max(x2, box.x2);
            y2 = Math.max(y2, box.y2);
        }
        return new Box(boxes.get(0).page, x1, y1, x2, y2);
    }
}
