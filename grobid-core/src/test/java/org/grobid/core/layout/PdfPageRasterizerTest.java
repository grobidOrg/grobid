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

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;

import org.apache.commons.io.FileUtils;
import org.junit.Assume;
import org.junit.Test;

import org.grobid.core.exceptions.GrobidException;

public class PdfPageRasterizerTest {

    @Test
    public void testRgbOfBgrImageIsTheRgbOfGetRgb() {
        assertSameAsGetRgb(randomImage(BufferedImage.TYPE_3BYTE_BGR, 37, 23));
    }

    @Test
    public void testRgbOfOtherImageTypes() {
        assertSameAsGetRgb(randomImage(BufferedImage.TYPE_INT_RGB, 17, 11));
        assertSameAsGetRgb(randomImage(BufferedImage.TYPE_BYTE_GRAY, 17, 11));
    }

    private static BufferedImage randomImage(int type, int width, int height) {
        Random random = new Random(42);
        BufferedImage image = new BufferedImage(width, height, type);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                image.setRGB(x, y, random.nextInt(0x1000000));
            }
        }
        return image;
    }

    private static void assertSameAsGetRgb(BufferedImage image) {
        int width = image.getWidth();
        int[] argb = image.getRGB(0, 0, width, image.getHeight(), null, 0, width);
        int[] expected = new int[argb.length * 3];
        for (int i = 0; i < argb.length; i++) {
            expected[3 * i] = (argb[i] >> 16) & 0xff;
            expected[3 * i + 1] = (argb[i] >> 8) & 0xff;
            expected[3 * i + 2] = argb[i] & 0xff;
        }
        assertThat(PdfPageRasterizer.rgb(image), is(expected));
    }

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
