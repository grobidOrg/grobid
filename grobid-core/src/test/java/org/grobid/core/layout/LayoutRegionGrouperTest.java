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

    /** Two titled chart panels above the figure caption (IRLbot, ACM TWEB, page 26). */
    @Test
    public void testPanelTitlesDoNotTakeTheCaptionAway() {
        List<TypedArea> areas = LayoutRegionGrouper.toTypedAreas(
                List.of(
                        region(26, "chart", 150, 114, 312, 156),
                        region(26, "chart", 319, 117, 145, 141),
                        // panel titles, mostly inside the first chart
                        region(26, "chart_title", 206, 263, 46, 10),
                        region(26, "chart_title", 369, 263, 36, 9),
                        // the caption: "Fig. 6. Download rates during the experiment."
                        region(26, "chart_title", 216, 279, 177, 8)));
        assertThat(describe(areas), contains("figure@26:150,114,314,173"));
    }

    @Test
    public void testCaptionsInsideBoxesAreUsedWhenThePageHasNoOther() {
        List<TypedArea> areas = LayoutRegionGrouper.toTypedAreas(
                List.of(
                        region(1, "image", 50, 100, 300, 200),
                        region(1, "image", 50, 320, 300, 100),
                        region(1, "figure_title", 60, 280, 200, 15)));
        assertThat(describe(areas), contains("figure@1:50,100,300,320"));
    }

    /** "8:2 • H.-T. Lee et al.": page number and header boxed apart, the bullet in neither. */
    @Test
    public void testParatextOnTheSameLineIsJoined() {
        List<TypedArea> areas = LayoutRegionGrouper.toTypedAreas(
                List.of(
                        region(2, "number", 126, 94, 13, 7),
                        region(2, "header", 180, 93, 57, 8),
                        region(2, "text", 124, 116, 361, 500),
                        region(2, "footer", 124, 686, 271, 7)));
        assertThat(describe(areas), contains("paratext@2:126,93,111,8", "paratext@2:124,686,271,7"));
    }

    @Test
    public void testParatextIsNotJoinedAcrossOtherRegions() {
        List<TypedArea> areas = LayoutRegionGrouper.toTypedAreas(
                List.of(
                        region(1, "number", 20, 300, 10, 8),
                        region(1, "text", 50, 290, 400, 30),
                        region(1, "number", 480, 300, 10, 8)));
        assertThat(
                describe(areas),
                contains("paratext@1:20,300,10,8", "paratext@1:480,300,10,8"));
    }

    @Test
    public void testNoRegionNoArea() {
        assertThat(LayoutRegionGrouper.toTypedAreas(List.of()), is(empty()));
    }

    /**
     * The areas the grobid-alignment caption merging produced from these detector outputs
     * ("grouping" strategy), i.e. the typed areas of the PLOS and bioRxiv benchmark runs: the
     * same figure and table areas, and paratext areas covering the pipeline ones (joined when
     * on the same line).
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
            List<TypedArea> actual = LayoutRegionGrouper.toTypedAreas(regions);
            List<String> expectedObjects = new ArrayList<>();
            for (Map<String, Object> area : read(doc + ".areas.json")) {
                TypedArea expected = new TypedArea(
                        ((Number) area.get("page")).intValue(),
                        ((Number) area.get("x")).doubleValue(),
                        ((Number) area.get("y")).doubleValue(),
                        ((Number) area.get("width")).doubleValue(),
                        ((Number) area.get("height")).doubleValue(),
                        AreaType.fromString((String) area.get("type")));
                if (expected.getType() == AreaType.PARATEXT) {
                    assertThat(doc + " " + describe(expected), coveredBy(expected, actual), is(true));
                } else {
                    expectedObjects.add(describe(expected));
                }
            }
            List<String> actualObjects = new ArrayList<>();
            for (TypedArea area : actual) {
                if (area.getType() != AreaType.PARATEXT) {
                    actualObjects.add(describe(area));
                }
            }
            assertThat(doc, actualObjects, is(expectedObjects));
        }
    }

    private static boolean coveredBy(TypedArea inner, List<TypedArea> areas) {
        for (TypedArea area : areas) {
            if (area.getType() == inner.getType()
                    && area.getPage() == inner.getPage()
                    && area.getX() <= inner.getX()
                    && area.getY() <= inner.getY()
                    && area.getX() + area.getWidth() >= inner.getX() + inner.getWidth()
                    && area.getY() + area.getHeight() >= inner.getY() + inner.getHeight()) {
                return true;
            }
        }
        return false;
    }

    private static List<Map<String, Object>> read(String name) throws IOException {
        try (InputStream in = LayoutRegionGrouperTest.class.getResourceAsStream(name)) {
            return MAPPER.readValue(in, new TypeReference<List<Map<String, Object>>>() {
            });
        }
    }
}
