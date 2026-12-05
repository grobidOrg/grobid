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

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.Test;

public class LayoutRegionGrouperTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static LayoutRegion region(int page, String label, double x, double y, double w, double h) {
        return new LayoutRegion(page, label, 0.9, x, y, w, h);
    }

    private static String describe(TypedArea a) {
        return a.getType().getValue()
                + "@"
                + a.getPage()
                + ":"
                + (int) a.getX()
                + ","
                + (int) a.getY()
                + ","
                + (int) a.getWidth()
                + ","
                + (int) a.getHeight();
    }

    private static List<String> describe(List<TypedArea> areas) {
        List<String> out = new ArrayList<>();
        for (TypedArea area : areas) {
            out.add(describe(area));
        }
        return out;
    }

    @Test
    public void testPanelsSharingACaptionBecomeOneFigure() {
        List<TypedArea> areas = LayoutRegionGrouper.toTypedAreas(
                List.of(
                        region(1, "image", 50, 100, 200, 150),
                        region(1, "chart", 300, 100, 200, 150),
                        region(1, "figure_title", 50, 260, 450, 30)));
        assertThat(describe(areas), contains("figure@1:50,100,450,190"));
    }

    @Test
    public void testFigureWithoutCaptionIsKeptOnItsOwn() {
        List<TypedArea> areas = LayoutRegionGrouper.toTypedAreas(
                List.of(
                        region(1, "image", 50, 100, 200, 150),
                        // too far: more than MAX_CAPTION_DISTANCE below the image
                        region(1, "figure_title", 50, 700, 450, 30),
                        // on another page
                        region(2, "figure_title", 50, 260, 450, 30)));
        assertThat(describe(areas), contains("figure@1:50,100,200,150"));
    }

    @Test
    public void testSmallAndContainedBoxesAreDropped() {
        List<TypedArea> areas = LayoutRegionGrouper.toTypedAreas(
                List.of(
                        region(1, "image", 50, 100, 200, 150),
                        // inside the image
                        region(1, "chart", 60, 110, 100, 100),
                        // below MIN_BOX_AREA
                        region(1, "image", 400, 400, 20, 20)));
        assertThat(describe(areas), contains("figure@1:50,100,200,150"));
    }

    @Test
    public void testTablesGroupWithTableCaptionsOnlyAndParatextIsKept() {
        List<TypedArea> areas = LayoutRegionGrouper.toTypedAreas(
                List.of(
                        region(1, "header", 50, 20, 400, 15),
                        region(1, "figure_title", 50, 100, 450, 20),
                        region(1, "table", 50, 130, 450, 200),
                        region(1, "table_title", 50, 340, 450, 20),
                        region(1, "text", 50, 400, 450, 200),
                        region(1, "number", 300, 760, 20, 12)));
        assertThat(
                describe(areas),
                contains(
                        "paratext@1:50,20,400,15",
                        "table@1:50,130,450,230",
                        "paratext@1:300,760,20,12"));
    }

    @Test
    public void testNoRegionNoArea() {
        assertThat(LayoutRegionGrouper.toTypedAreas(List.of()), is(empty()));
    }

    /**
     * The areas the grobid-alignment caption merging produced from these detector outputs
     * ("grouping" strategy), i.e. the typed areas of the PLOS and bioRxiv benchmark runs.
     */
    @Test
    public void testSameAreasAsTheEvaluatedPipeline() throws IOException {
        for (String doc : List.of("pone.0027841", "055541v1")) {
            List<LayoutRegion> regions = new ArrayList<>();
            for (Map<String, Object> raw : read(doc + ".regions.json")) {
                regions.add(
                        new LayoutRegion(
                                ((Number) raw.get("page")).intValue(),
                                (String) raw.get("type"),
                                1.0,
                                ((Number) raw.get("x")).doubleValue(),
                                ((Number) raw.get("y")).doubleValue(),
                                ((Number) raw.get("width")).doubleValue(),
                                ((Number) raw.get("height")).doubleValue()));
            }
            List<String> expected = new ArrayList<>();
            for (Map<String, Object> area : read(doc + ".areas.json")) {
                expected.add(
                        area.get("type")
                                + "@"
                                + area.get("page")
                                + ":"
                                + area.get("x")
                                + ","
                                + area.get("y")
                                + ","
                                + area.get("width")
                                + ","
                                + area.get("height"));
            }
            assertThat(doc, describe(LayoutRegionGrouper.toTypedAreas(regions)), is(expected));
        }
    }

    private static List<Map<String, Object>> read(String name) throws IOException {
        try (InputStream in = LayoutRegionGrouperTest.class.getResourceAsStream(name)) {
            return MAPPER.readValue(in, new TypeReference<List<Map<String, Object>>>() {
            });
        }
    }
}
