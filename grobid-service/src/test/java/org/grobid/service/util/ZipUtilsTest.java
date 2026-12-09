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

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPOutputStream;

import org.junit.Test;

public class ZipUtilsTest {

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
