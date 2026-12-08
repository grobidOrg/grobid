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
package org.grobid.service.util;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.junit.Assert.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import jakarta.ws.rs.core.Response;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import org.grobid.service.exceptions.GrobidServiceException;

public class ZipUtilsTest {

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    private static final byte[] PLAIN = "<patent-document>some ST.36 content</patent-document>"
            .getBytes(StandardCharsets.UTF_8);

    @Test
    public void decompressStream_gzipInput_returnsDecompressedContent() throws Exception {
        InputStream result = ZipUtils.decompressStream(new ByteArrayInputStream(gzip(PLAIN)));

        assertThat(result.readAllBytes(), is(PLAIN));
    }

    @Test
    public void decompressStream_gzipInputDeliveredOneByteAtATime_returnsDecompressedContent() throws Exception {
        InputStream result = ZipUtils.decompressStream(new OneByteAtATimeInputStream(gzip(PLAIN)));

        assertThat(result.readAllBytes(), is(PLAIN));
    }

    @Test
    public void decompressStream_plainInput_returnsInputUnchanged() throws Exception {
        InputStream result = ZipUtils.decompressStream(new ByteArrayInputStream(PLAIN));

        assertThat(result.readAllBytes(), is(PLAIN));
    }

    @Test
    public void decompressStream_plainInputDeliveredOneByteAtATime_returnsInputUnchanged() throws Exception {
        InputStream result = ZipUtils.decompressStream(new OneByteAtATimeInputStream(PLAIN));

        assertThat(result.readAllBytes(), is(PLAIN));
    }

    @Test
    public void decompressStream_twoBytePlainInput_returnsInputUnchanged() throws Exception {
        byte[] input = new byte[]{'a', 'b'};

        InputStream result = ZipUtils.decompressStream(new ByteArrayInputStream(input));

        assertThat(result.readAllBytes(), is(input));
    }

    @Test
    public void decompressStream_firstMagicByteFollowedByOtherByte_returnsInputUnchanged() throws Exception {
        byte[] input = new byte[]{(byte) 0x1f, (byte) 0x8c, 'x'};

        InputStream result = ZipUtils.decompressStream(new ByteArrayInputStream(input));

        assertThat(result.readAllBytes(), is(input));
    }

    @Test
    public void decompressStream_emptyInput_returnsEmptyStream() throws Exception {
        InputStream result = ZipUtils.decompressStream(new ByteArrayInputStream(new byte[0]));

        assertThat(result.readAllBytes().length, is(0));
    }

    @Test
    public void decompressStream_singleByteInput_returnsThatByte() throws Exception {
        byte[] input = new byte[]{'a'};

        InputStream result = ZipUtils.decompressStream(new ByteArrayInputStream(input));

        assertThat(result.readAllBytes(), is(input));
    }

    @Test
    public void decompressStream_singleFirstMagicByte_returnsThatByte() throws Exception {
        byte[] input = new byte[]{(byte) 0x1f};

        InputStream result = ZipUtils.decompressStream(new ByteArrayInputStream(input));

        assertThat(result.readAllBytes(), is(input));
    }

    @Test
    public void decompressStream_readError_throwsIOException() {
        InputStream failing = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("broken stream");
            }
        };

        IOException thrown = assertThrows(IOException.class, () -> ZipUtils.decompressStream(failing));

        assertThat(thrown.getMessage(), is("broken stream"));
    }

    @Test
    public void addFile_existingFile_writesItsContentUnderTheEntryName() throws Exception {
        File file = temporaryFolder.newFile("model.bin");
        Files.write(file.toPath(), PLAIN);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            ZipUtils.addFile(out, "model.wapiti", file);
        }

        Map<String, byte[]> entries = unzip(bytes.toByteArray());
        assertThat(entries.keySet(), contains("model.wapiti"));
        assertThat(entries.get("model.wapiti"), is(PLAIN));
    }

    @Test
    public void addFile_contentLargerThanTheCopyBuffer_writesAllOfIt() throws Exception {
        byte[] content = new byte[5000];
        for (int i = 0; i < content.length; i++) {
            content[i] = (byte) i;
        }
        File file = temporaryFolder.newFile("large.bin");
        Files.write(file.toPath(), content);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            ZipUtils.addFile(out, "large.bin", file);
        }

        assertThat(unzip(bytes.toByteArray()).get("large.bin"), is(content));
    }

    @Test
    public void addFile_missingFile_throwsIOException() throws Exception {
        File missing = new File(temporaryFolder.getRoot(), "missing.bin");

        try (ZipOutputStream out = new ZipOutputStream(new ByteArrayOutputStream())) {
            assertThrows(IOException.class, () -> ZipUtils.addFile(out, "missing.bin", missing));
        }
    }

    @Test
    public void addDirectoryFiles_noExtension_addsEveryFileUnderItsName() throws Exception {
        File directory = temporaryFolder.newFolder("training");
        Files.write(new File(directory, "paper.training.segmentation").toPath(), PLAIN);
        Files.write(new File(directory, "paper.training.header.tei.xml").toPath(), new byte[0]);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            ZipUtils.addDirectoryFiles(out, directory);
        }

        Map<String, byte[]> entries = unzip(bytes.toByteArray());
        assertThat(
                entries.keySet(),
                containsInAnyOrder("paper.training.segmentation", "paper.training.header.tei.xml"));
        assertThat(entries.get("paper.training.segmentation"), is(PLAIN));
        assertThat(entries.get("paper.training.header.tei.xml").length, is(0));
    }

    @Test
    public void addDirectoryFiles_extensions_addsOnlyTheMatchingFilesWhateverTheirCase() throws Exception {
        File directory = temporaryFolder.newFolder("assets");
        Files.write(new File(directory, "image-1.png").toPath(), PLAIN);
        Files.write(new File(directory, "image-2.JPG").toPath(), PLAIN);
        Files.write(new File(directory, "image-3.svg").toPath(), PLAIN);
        Files.write(new File(directory, "png").toPath(), PLAIN);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            ZipUtils.addDirectoryFiles(out, directory, ".jpg", ".png");
        }

        assertThat(unzip(bytes.toByteArray()).keySet(), containsInAnyOrder("image-1.png", "image-2.JPG"));
    }

    @Test
    public void addDirectoryFiles_missingDirectory_addsNothing() throws Exception {
        File missing = new File(temporaryFolder.getRoot(), "missing");
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (ZipOutputStream out = new ZipOutputStream(bytes)) {
            ZipUtils.addDirectoryFiles(out, missing);
        }

        assertThat(unzip(bytes.toByteArray()).isEmpty(), is(true));
    }

    @Test
    public void addDirectoryFiles_subdirectory_throwsServiceExceptionWithInternalServerError() throws Exception {
        File directory = temporaryFolder.newFolder("output");
        assertThat(new File(directory, "nested").mkdir(), is(true));

        try (ZipOutputStream out = new ZipOutputStream(new ByteArrayOutputStream())) {
            GrobidServiceException thrown = assertThrows(
                    GrobidServiceException.class,
                    () -> ZipUtils.addDirectoryFiles(out, directory));

            assertThat(thrown.getResponseCode(), is(Response.Status.INTERNAL_SERVER_ERROR));
            assertThat(thrown.getMessage(), containsString("IO Exception when zipping"));
        }
    }

    private static Map<String, byte[]> unzip(byte[] archive) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(archive))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                entries.put(entry.getName(), zip.readAllBytes());
            }
        }
        return entries;
    }

    private static byte[] gzip(byte[] content) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(bytes)) {
            gzip.write(content);
        }
        return bytes.toByteArray();
    }

    /**
     * A stream that never returns more than one byte per read call, as a network stream may do.
     */
    private static class OneByteAtATimeInputStream extends InputStream {
        private final ByteArrayInputStream delegate;

        OneByteAtATimeInputStream(byte[] content) {
            this.delegate = new ByteArrayInputStream(content);
        }

        @Override
        public int read() {
            return delegate.read();
        }

        @Override
        public int read(byte[] buffer, int offset, int length) {
            if (length == 0) {
                return 0;
            }
            return delegate.read(buffer, offset, 1);
        }
    }
}
