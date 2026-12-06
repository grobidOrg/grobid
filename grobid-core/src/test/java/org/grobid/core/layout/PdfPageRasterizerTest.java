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
import static org.junit.Assert.assertThrows;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.commons.io.FileUtils;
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
        GrobidException e = assertThrows(GrobidException.class, () -> rasterizer.render(new File("any.pdf")));
        assertThat(e.getMessage(), containsString("pdftoppm"));
    }
}
