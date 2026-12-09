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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.is;
import static org.junit.Assert.assertThrows;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.commons.io.FileUtils;
import org.junit.Assume;
import org.junit.Test;

import org.grobid.core.exceptions.GrobidException;

public class PdfPageRasterizerTest {

    @Test
    public void testPageFilesInPageOrder() throws IOException {
        Path dir = Files.createTempDirectory("pages");
        try {
            for (String name : List.of("page-10.jpg", "page-2.jpg", "page-1.jpg", "pdftoppm.log", "other-3.jpg")) {
                Files.createFile(dir.resolve(name));
            }
            List<String> names = PdfPageRasterizer.pageFiles(dir)
                    .stream()
                    .map(p -> p.getFileName().toString())
                    .collect(Collectors.toList());
            assertThat(names, contains("page-1.jpg", "page-2.jpg", "page-10.jpg"));
        } finally {
            FileUtils.deleteQuietly(dir.toFile());
        }
    }

    @Test
    public void testMissingPdftoppmFailsLoudly() {
        PdfPageRasterizer rasterizer = new PdfPageRasterizer("/nonexistent/pdftoppm", 72, 10);
        GrobidException e = assertThrows(
                GrobidException.class,
                () -> rasterizer.render(new File("any.pdf"), 8, (start, pages) -> {
                }));
        assertThat(e.getMessage(), containsString("pdftoppm"));
    }

    @Test
    public void testPagesAreHandedOverInBatchesInPageOrder() {
        Assume.assumeTrue("pdftoppm (poppler-utils) is not installed", pdftoppmAvailable());
        File pdf = new File("src/test/resources/sample1/sample.pdf");
        PdfPageRasterizer rasterizer = new PdfPageRasterizer("pdftoppm", 72, 60);
        List<Integer> starts = new ArrayList<>();
        List<Integer> sizes = new ArrayList<>();
        List<Integer> widths = new ArrayList<>();
        rasterizer.render(pdf, 3, (start, pages) -> {
            starts.add(start);
            sizes.add(pages.size());
            for (PdfPageRasterizer.Page page : pages) {
                widths.add(page.width);
                assertThat(page.rgb.length, is(page.width * page.height * 3));
            }
        });
        assertThat(starts, contains(0, 3, 6));
        assertThat(sizes, contains(3, 3, 2));
        assertThat(widths, everyItem(greaterThan(0)));
    }

    @Test
    public void testBatchSizeMustBePositive() {
        PdfPageRasterizer rasterizer = new PdfPageRasterizer("pdftoppm", 72, 10);
        assertThrows(IllegalArgumentException.class, () -> rasterizer.render(new File("any.pdf"), 0, (start, pages) -> {
        }));
    }

    private static boolean pdftoppmAvailable() {
        try {
            Process process = new ProcessBuilder("pdftoppm", "-v").redirectErrorStream(true).start();
            process.getInputStream().readAllBytes();
            return process.waitFor() == 0;
        } catch (IOException | InterruptedException e) {
            return false;
        }
    }
}
