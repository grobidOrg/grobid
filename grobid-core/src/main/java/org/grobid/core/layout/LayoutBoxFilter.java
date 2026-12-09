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

/**
 * Post-processing of the raw boxes of a PP-DocLayout detector on one page, as PaddleX's
 * DetPostProcess does it with layout_nms on (PaddleX 3.4): score threshold, layout NMS,
 * removal of "image" boxes covering most of the page, clipping to the page.
 */
public final class LayoutBoxFilter {

    /** NMS IoU threshold between boxes of the same class. */
    static final double IOU_SAME = 0.6;
    /** NMS IoU threshold between boxes of different classes. */
    static final double IOU_DIFFERENT = 0.98;

    private LayoutBoxFilter() {
    }

    /** One raw detector box, in pixels of the page image the model was given. */
    public static final class Box {
        public final int classId;
        public final float score;
        public final float x1;
        public final float y1;
        public final float x2;
        public final float y2;

        public Box(int classId, float score, float x1, float y1, float x2, float y2) {
            this.classId = classId;
            this.score = score;
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
        }
    }

    /**
     * @param boxes      raw boxes of one page
     * @param width      width of the page image, in pixels
     * @param height     height of the page image, in pixels
     * @param threshold  score threshold: boxes scoring above it are kept
     * @param imageClass class id of the "image" label, -1 if the model has none
     * @return the kept boxes, highest score first, clipped to the page
     */
    public static List<Box> filter(List<Box> boxes, int width, int height, double threshold, int imageClass) {
        // numpy compares the float32 scores with the threshold as a float32
        float scoreThreshold = (float) threshold;
        List<Box> kept = new ArrayList<>();
        for (Box box : boxes) {
            if (box.score > scoreThreshold && box.classId > -1) {
                kept.add(box);
            }
        }
        kept = nms(kept);
        kept = dropPageSizedImages(kept, width, height, imageClass);
        return clip(kept, width, height);
    }

    /**
     * Highest score first, drop every box overlapping an already kept one above the IoU
     * threshold of its class pair. Equal scores keep the order numpy's argsort()[::-1] gives
     * them: the later box first.
     */
    static List<Box> nms(List<Box> boxes) {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < boxes.size(); i++) {
            order.add(i);
        }
        order.sort(
                Comparator.<Integer>comparingDouble(i -> boxes.get(i).score)
                        .thenComparingInt(i -> i)
                        .reversed());
        List<Box> selected = new ArrayList<>();
        while (!order.isEmpty()) {
            Box current = boxes.get(order.get(0));
            selected.add(current);
            List<Integer> remaining = new ArrayList<>();
            for (int k = 1; k < order.size(); k++) {
                Box other = boxes.get(order.get(k));
                double threshold = current.classId == other.classId ? IOU_SAME : IOU_DIFFERENT;
                if (iou(current, other) < threshold) {
                    remaining.add(order.get(k));
                }
            }
            order = remaining;
        }
        return selected;
    }

    /** IoU with PaddleX's +1 pixel convention, in float like its numpy float32 boxes. */
    static float iou(Box a, Box b) {
        float x1 = Math.max(a.x1, b.x1);
        float y1 = Math.max(a.y1, b.y1);
        float x2 = Math.min(a.x2, b.x2);
        float y2 = Math.min(a.y2, b.y2);
        float intersection = Math.max(0f, x2 - x1 + 1) * Math.max(0f, y2 - y1 + 1);
        float areaA = (a.x2 - a.x1 + 1) * (a.y2 - a.y1 + 1);
        float areaB = (b.x2 - b.x1 + 1) * (b.y2 - b.y1 + 1);
        return intersection / (areaA + areaB - intersection);
    }

    /**
     * Drop the "image" boxes covering more than 93% of a portrait page (82% of a landscape
     * one), unless that would leave nothing. Only applied when there is more than one box.
     */
    static List<Box> dropPageSizedImages(List<Box> boxes, int width, int height, int imageClass) {
        if (boxes.size() <= 1) {
            return boxes;
        }
        // float32 arithmetic, as numpy does it on the float32 boxes
        float maxArea = (float) ((width > height ? 0.82 : 0.93) * ((double) width * height));
        List<Box> kept = new ArrayList<>();
        for (Box box : boxes) {
            if (box.classId == imageClass) {
                float x1 = Math.max(0f, box.x1);
                float y1 = Math.max(0f, box.y1);
                float x2 = Math.min((float) width, box.x2);
                float y2 = Math.min((float) height, box.y2);
                if ((x2 - x1) * (y2 - y1) <= maxArea) {
                    kept.add(box);
                }
            } else {
                kept.add(box);
            }
        }
        return kept.isEmpty() ? boxes : kept;
    }

    /** Clip the boxes to the page, dropping those left empty. */
    static List<Box> clip(List<Box> boxes, int width, int height) {
        List<Box> clipped = new ArrayList<>();
        for (Box box : boxes) {
            float x1 = Math.max(0f, box.x1);
            float y1 = Math.max(0f, box.y1);
            float x2 = Math.min((float) width, box.x2);
            float y2 = Math.min((float) height, box.y2);
            if (x2 <= x1 || y2 <= y1) {
                continue;
            }
            clipped.add(new Box(box.classId, box.score, x1, y1, x2, y2));
        }
        return clipped;
    }
}
