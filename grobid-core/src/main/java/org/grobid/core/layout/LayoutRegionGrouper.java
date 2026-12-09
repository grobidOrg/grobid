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
import java.util.HashSet;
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
 * plus two rules the pipeline does not have:
 * <ul>
 * <li>a figure caption lying mostly inside a figure box is the title of a panel, not the
 * caption of the figure: it stays in the panel and the panels group with the captions
 * outside the boxes (when the page has some), so a chart with titled panels is not split
 * from its "Fig. N" caption;</li>
 * <li>paratext boxes on the same line are joined when nothing else was detected between
 * them, so the text between a running header and its page number ("8:2 • H.-T. Lee et al.")
 * does not reach the fulltext model.</li>
 * </ul>
 */
public class LayoutRegionGrouper {

    /** Minimum box area in square points (MINIMUM_VECTOR_BOX_AREA of the vector graphic boxes). */
    public static final double MIN_BOX_AREA = 3000;

    /** Farthest a caption can be from a box, edge to edge in points, to take it in its area. */
    public static final double MAX_CAPTION_DISTANCE = 400.0;

    /** Share of a caption's area inside a figure box above which it is the title of a panel. */
    public static final double PANEL_TITLE_INSIDE_RATIO = 0.5;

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

        /** Area shared with another box, 0 when they do not overlap. */
        double overlap(Box other) {
            double w = Math.min(x2, other.x2) - Math.max(x1, other.x1);
            double h = Math.min(y2, other.y2) - Math.max(y1, other.y1);
            return w > 0 && h > 0 ? w * h : 0.0;
        }

        boolean sameLine(Box other) {
            return page == other.page && Math.min(y2, other.y2) > Math.max(y1, other.y1);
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
        List<Box> others = new ArrayList<>();
        for (LayoutRegion region : regions) {
            String label = region.getLabel() == null ? "" : region.getLabel().toLowerCase();
            Box box = Box.of(region);
            if (PARATEXT_LABELS.contains(label)) {
                paratexts.add(box);
                continue;
            }
            others.add(box);
            if (FIGURE_LABELS.contains(label)) {
                figures.add(box);
            } else if (FIGURE_CAPTION_LABELS.contains(label)) {
                figureCaptions.add(box);
            } else if (TABLE_LABELS.contains(label)) {
                tables.add(box);
            } else if (TABLE_CAPTION_LABELS.contains(label)) {
                tableCaptions.add(box);
            }
        }

        List<TypedArea> areas = new ArrayList<>();
        List<Box> keptFigures = prefilter(figures);
        for (Box box : group(keptFigures, withoutPanelTitles(keptFigures, figureCaptions))) {
            areas.add(box.toTypedArea(AreaType.FIGURE));
        }
        for (Box box : group(prefilter(tables), tableCaptions)) {
            areas.add(box.toTypedArea(AreaType.TABLE));
        }
        for (Box box : joinLines(paratexts, others)) {
            areas.add(box.toTypedArea(AreaType.PARATEXT));
        }
        // stable: areas at the same height keep the figure, table, paratext order
        areas.sort(Comparator.comparingInt(TypedArea::getPage).thenComparingDouble(TypedArea::getY));
        return areas;
    }

    /**
     * The captions to group the figure boxes with: on each page, the captions mostly inside a
     * figure box are titles of panels and are left out, unless the page has no other caption.
     * Their text stays in the area of the panel that holds them.
     */
    private static List<Box> withoutPanelTitles(List<Box> figures, List<Box> captions) {
        Set<Box> panelTitles = new HashSet<>();
        Set<Integer> pagesWithOutside = new HashSet<>();
        for (Box caption : captions) {
            if (isPanelTitle(caption, figures)) {
                panelTitles.add(caption);
            } else {
                pagesWithOutside.add(caption.page);
            }
        }
        List<Box> result = new ArrayList<>();
        for (Box caption : captions) {
            if (!panelTitles.contains(caption) || !pagesWithOutside.contains(caption.page)) {
                result.add(caption);
            }
        }
        return result;
    }

    private static boolean isPanelTitle(Box caption, List<Box> figures) {
        double area = caption.area();
        if (area <= 0) {
            return false;
        }
        for (Box figure : figures) {
            if (figure.page == caption.page && figure.overlap(caption) >= PANEL_TITLE_INSIDE_RATIO * area) {
                return true;
            }
        }
        return false;
    }

    /**
     * Joins the paratext boxes that share a line when no other detected box lies between them.
     * The detector often boxes a running header and its page number separately, leaving out what
     * separates them (a bullet, a bar), which would otherwise reach the fulltext model.
     */
    private static List<Box> joinLines(List<Box> paratexts, List<Box> others) {
        List<Box> boxes = new ArrayList<>(paratexts);
        boolean joined = true;
        while (joined) {
            joined = false;
            for (int i = 0; i < boxes.size() && !joined; i++) {
                for (int j = i + 1; j < boxes.size() && !joined; j++) {
                    Box a = boxes.get(i);
                    Box b = boxes.get(j);
                    if (!a.sameLine(b)) {
                        continue;
                    }
                    Box between = new Box(
                            a.page,
                            Math.min(a.x2, b.x2),
                            Math.max(a.y1, b.y1),
                            Math.max(a.x1, b.x1),
                            Math.min(a.y2, b.y2));
                    if (between.x2 > between.x1 && hits(between, others)) {
                        continue;
                    }
                    boxes.set(i, union(List.of(a, b)));
                    boxes.remove(j);
                    joined = true;
                }
            }
        }
        return boxes;
    }

    private static boolean hits(Box box, List<Box> others) {
        for (Box other : others) {
            if (other.page == box.page && box.overlap(other) > 0) {
                return true;
            }
        }
        return false;
    }

    /** One box per caption holding all the boxes nearest to it, then the boxes with no caption. */
    private static List<Box> group(List<Box> boxes, List<Box> captions) {
        Map<Integer, List<Box>> groups = new TreeMap<>();
        List<Box> orphans = new ArrayList<>();
        for (Box box : boxes) {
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
