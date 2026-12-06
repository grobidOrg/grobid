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

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.is;

import java.util.List;
import java.util.stream.Collectors;

import org.junit.Test;

import org.grobid.core.layout.LayoutBoxFilter.Box;

public class LayoutBoxFilterTest {

    private static final int TEXT = 2;
    private static final int IMAGE = 1;

    private static List<Float> scores(List<Box> boxes) {
        return boxes.stream().map(b -> b.score).collect(Collectors.toList());
    }

    @Test
    public void testThresholdKeepsOnlyHigherScores() {
        List<Box> boxes = List.of(
                new Box(TEXT, 0.5f, 0, 0, 10, 10),
                new Box(TEXT, 0.51f, 100, 100, 110, 110),
                new Box(-1, 0.9f, 200, 200, 210, 210));
        assertThat(scores(LayoutBoxFilter.filter(boxes, 600, 800, 0.5, IMAGE)), contains(0.51f));
    }

    @Test
    public void testNmsDropsOverlapsOfTheSameClassOnly() {
        // IoU of the two boxes (+1 pixel convention): 9191 / (10201 + 10201 - 9191) = 0.82
        Box best = new Box(TEXT, 0.9f, 0, 0, 100, 100);
        Box sameClass = new Box(TEXT, 0.8f, 10, 0, 110, 100);
        Box otherClass = new Box(IMAGE, 0.7f, 10, 0, 110, 100);
        assertThat(scores(LayoutBoxFilter.nms(List.of(sameClass, otherClass, best))), contains(0.9f, 0.7f));
    }

    @Test
    public void testNmsDropsNearDuplicatesOfAnotherClass() {
        Box best = new Box(TEXT, 0.9f, 0, 0, 100, 100);
        Box duplicate = new Box(IMAGE, 0.6f, 0, 0, 100, 99);
        assertThat(scores(LayoutBoxFilter.nms(List.of(duplicate, best))), contains(0.9f));
    }

    @Test
    public void testIouUsesInclusivePixels() {
        Box a = new Box(TEXT, 1f, 0, 0, 9, 9);
        Box b = new Box(TEXT, 1f, 5, 0, 14, 9);
        // intersection 5 x 10 = 50, areas 100 each
        assertThat(LayoutBoxFilter.iou(a, b), is(50f / 150f));
    }

    @Test
    public void testPageSizedImageDropped() {
        Box page = new Box(IMAGE, 0.9f, 0, 0, 600, 800);
        Box text = new Box(TEXT, 0.8f, 10, 10, 100, 50);
        assertThat(scores(LayoutBoxFilter.dropPageSizedImages(List.of(page, text), 600, 800, IMAGE)), contains(0.8f));
    }

    @Test
    public void testPageSizedImageKeptWhenAlone() {
        Box page = new Box(IMAGE, 0.9f, 0, 0, 600, 800);
        assertThat(scores(LayoutBoxFilter.dropPageSizedImages(List.of(page), 600, 800, IMAGE)), contains(0.9f));
    }

    @Test
    public void testLandscapePageUsesTheLowerShare() {
        // 85% of the page: above the 82% limit of landscape pages, below the 93% one of portrait pages
        Box text = new Box(TEXT, 0.8f, 10, 10, 100, 50);
        Box landscape = new Box(IMAGE, 0.9f, 0, 0, 850, 600);
        assertThat(LayoutBoxFilter.dropPageSizedImages(List.of(landscape, text), 1000, 600, IMAGE).size(), is(1));
        Box portrait = new Box(IMAGE, 0.9f, 0, 0, 600, 850);
        assertThat(LayoutBoxFilter.dropPageSizedImages(List.of(portrait, text), 600, 1000, IMAGE).size(), is(2));
    }

    @Test
    public void testClipToThePage() {
        List<Box> clipped = LayoutBoxFilter.clip(List.of(new Box(TEXT, 0.9f, -5, -3, 650, 900)), 600, 800);
        assertThat(clipped.get(0).x1, is(0f));
        assertThat(clipped.get(0).y1, is(0f));
        assertThat(clipped.get(0).x2, is(600f));
        assertThat(clipped.get(0).y2, is(800f));
    }

    @Test
    public void testBoxOutsideThePageDropped() {
        assertThat(LayoutBoxFilter.clip(List.of(new Box(TEXT, 0.9f, 650, 10, 700, 50)), 600, 800), is(empty()));
    }
}
