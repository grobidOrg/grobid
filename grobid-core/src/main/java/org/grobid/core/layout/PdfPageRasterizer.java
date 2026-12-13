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

import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import javax.imageio.ImageIO;

import org.apache.commons.io.FileUtils;

import org.grobid.core.exceptions.GrobidException;

/**
 * Renders the pages of a PDF with poppler's pdftoppm, as JPEG images: the layout models were
 * evaluated on pages rendered by poppler and saved as JPEG (pdf2image, then Pillow at its
 * default quality), and pdftoppm's own JPEG output has exactly the same pixels (605 of 605
 * test pages), as does their decoding by ImageIO.
 */
public class PdfPageRasterizer {

    private static final Pattern PAGE_FILE = Pattern.compile("page-(\\d+)\\.jpg");

    private final String pdftoppm;
    private final int dpi;
    private final long timeoutSeconds;

    public PdfPageRasterizer(String pdftoppm, int dpi, long timeoutSeconds) {
        this.pdftoppm = pdftoppm;
        this.dpi = dpi;
        this.timeoutSeconds = timeoutSeconds;
    }

    /** One rendered page: RGB values, 3 per pixel, row by row. */
    public static final class Page {
        public final int width;
        public final int height;
        public final int[] rgb;

        Page(int width, int height, int[] rgb) {
            this.width = width;
            this.height = height;
            this.rgb = rgb;
        }
    }

    /** Receives the rendered pages, a batch at a time. */
    @FunctionalInterface
    public interface BatchHandler {
        /**
         * @param firstPage index of the first page of the batch in the document, from 0
         * @param pages the pages of the batch, in page order
         */
        void accept(int firstPage, List<Page> pages);
    }

    /**
     * Renders every page of the PDF and hands them over in page order, at most {@code batchSize}
     * at a time. Only the current batch is decoded: the others stay on disk as JPEG files, so the
     * memory does not grow with the number of pages (a 400-page thesis would otherwise hold about
     * 2.4 GB of pixels at 72 dpi).
     */
    public void render(File pdfFile, int batchSize, BatchHandler handler) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be at least 1, got " + batchSize);
        }
        Path dir;
        try {
            dir = Files.createTempDirectory("grobid-layout-");
        } catch (IOException e) {
            throw new GrobidException("Cannot create a directory for the page images of " + pdfFile, e);
        }
        try {
            run(pdfFile, dir);
            List<Path> files = pageFiles(dir);
            if (files.isEmpty()) {
                throw new GrobidException("pdftoppm rendered no page of " + pdfFile);
            }
            for (int start = 0; start < files.size(); start += batchSize) {
                List<Path> batchFiles = files.subList(start, Math.min(files.size(), start + batchSize));
                List<Page> pages = new ArrayList<>(batchFiles.size());
                for (Path file : batchFiles) {
                    pages.add(read(file));
                }
                handler.accept(start, pages);
            }
        } finally {
            FileUtils.deleteQuietly(dir.toFile());
        }
    }

    private void run(File pdfFile, Path dir) {
        List<String> command = List.of(
                pdftoppm,
                "-r",
                String.valueOf(dpi),
                "-jpeg",
                pdfFile.getAbsolutePath(),
                dir.resolve("page").toString());
        Path log = dir.resolve("pdftoppm.log");
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile());
        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            throw new GrobidException(
                    "Cannot run " + pdftoppm + " (poppler-utils) to render the pages for the layout detection", e);
        }
        try {
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                throw new GrobidException("pdftoppm did not render " + pdfFile + " within " + timeoutSeconds + " s");
            }
        } catch (InterruptedException e) {
            process.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new GrobidException("Interrupted while rendering the pages of " + pdfFile, e);
        }
        if (process.exitValue() != 0) {
            throw new GrobidException(
                    "pdftoppm failed on " + pdfFile + " with exit code " + process.exitValue() + ": " + tail(log));
        }
    }

    private static String tail(Path log) {
        try {
            String text = Files.readString(log, StandardCharsets.UTF_8).strip();
            return text.length() > 500 ? "..." + text.substring(text.length() - 500) : text;
        } catch (IOException e) {
            return "(no output)";
        }
    }

    /** The page images, ordered by page number (pdftoppm pads the numbers to the page count). */
    static List<Path> pageFiles(Path dir) {
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(p -> PAGE_FILE.matcher(p.getFileName().toString()).matches())
                    .sorted(Comparator.comparingInt(PdfPageRasterizer::pageNumber))
                    .toList();
        } catch (IOException e) {
            throw new GrobidException("Cannot list the page images in " + dir, e);
        }
    }

    private static int pageNumber(Path file) {
        Matcher matcher = PAGE_FILE.matcher(file.getFileName().toString());
        if (!matcher.matches()) {
            throw new IllegalArgumentException(file.toString());
        }
        return Integer.parseInt(matcher.group(1));
    }

    private static Page read(Path file) {
        BufferedImage image;
        try {
            image = ImageIO.read(file.toFile());
        } catch (IOException e) {
            throw new GrobidException("Cannot read the page image " + file, e);
        }
        if (image == null) {
            throw new GrobidException("Unreadable page image " + file);
        }
        return new Page(image.getWidth(), image.getHeight(), rgb(image));
    }

    /**
     * The pixels as R, G, B values. The colour JPEG files of pdftoppm decode to 3-byte BGR
     * images, whose bytes are read as they are, four times faster than through
     * {@link BufferedImage#getRGB} for the same values; other images go through getRGB.
     */
    static int[] rgb(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        int[] rgb = new int[width * height * 3];
        if (image.getType() == BufferedImage.TYPE_3BYTE_BGR
                && image.getRaster().getDataBuffer() instanceof DataBufferByte buffer
                && buffer.getNumBanks() == 1
                && buffer.getData().length == rgb.length) {
            byte[] bgr = buffer.getData();
            for (int i = 0; i < rgb.length; i += 3) {
                rgb[i] = bgr[i + 2] & 0xff;
                rgb[i + 1] = bgr[i + 1] & 0xff;
                rgb[i + 2] = bgr[i] & 0xff;
            }
            return rgb;
        }
        int[] argb = image.getRGB(0, 0, width, height, null, 0, width);
        for (int i = 0; i < argb.length; i++) {
            rgb[3 * i] = (argb[i] >> 16) & 0xff;
            rgb[3 * i + 1] = (argb[i] >> 8) & 0xff;
            rgb[3 * i + 2] = argb[i] & 0xff;
        }
        return rgb;
    }
}
