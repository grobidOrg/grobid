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

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PushbackInputStream;
import java.util.Arrays;
import java.util.Enumeration;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

import jakarta.ws.rs.core.Response.Status;

import org.grobid.core.utilities.IOUtilities;
import org.grobid.service.exceptions.GrobidServiceException;

public class ZipUtils {

    public static InputStream decompressStream(InputStream input) throws Exception {
        PushbackInputStream pb = new PushbackInputStream(input, 2); //we need a pushbackstream to look ahead
        byte[] signature = new byte[2];
        // read the signature: fewer than 2 bytes are returned only at the end of the stream
        int read = pb.readNBytes(signature, 0, signature.length);
        if (read > 0) {
            pb.unread(signature, 0, read); //push back only what was read
        }
        //check if matches standard gzip magic number
        if (read == signature.length && signature[0] == (byte) 0x1f && signature[1] == (byte) 0x8b)
            return new GZIPInputStream(pb);
        else
            return pb;
    }

    /**
     * Add a file to a zip archive under the given entry name.
     */
    public static void addFile(ZipOutputStream out, String entryName, File file) throws IOException {
        out.putNextEntry(new ZipEntry(entryName));
        try (FileInputStream in = new FileInputStream(file)) {
            copyInputStream(in, out);
        }
        out.closeEntry();
    }

    /**
     * Add the files of a directory to a zip archive, each under its own name. When extensions are
     * given, only the files whose lower-cased name ends with one of them are added.
     *
     * @throws GrobidServiceException if a file cannot be added to the archive
     */
    public static void addDirectoryFiles(ZipOutputStream out, File directory, String... extensions) {
        File[] files = directory.listFiles();
        if (files == null) {
            return;
        }
        for (final File currFile : files) {
            String name = currFile.getName().toLowerCase();
            if (extensions.length == 0 || Arrays.stream(extensions).anyMatch(name::endsWith)) {
                try {
                    addFile(out, currFile.getName(), currFile);
                } catch (IOException e) {
                    throw new GrobidServiceException("IO Exception when zipping", e,
                            Status.INTERNAL_SERVER_ERROR);
                }
            }
        }
    }

    private static void copyInputStream(InputStream in, OutputStream out)
            throws IOException {
        byte[] buffer = new byte[1024];
        int len;

        while ((len = in.read(buffer)) >= 0)
            out.write(buffer, 0, len);
    }

    public static final void main(String[] args) {
        Enumeration entries;

        if (args.length != 1) {
            System.err.println("Usage: Unzip zipfile");
            return;
        }

        String pPath = args[0];
        try (ZipFile zipFile = new ZipFile(pPath)) {
            entries = zipFile.entries();

            File tempDir = IOUtilities.newTempFile(
                    "GROBID",
                    Long.toString(System.nanoTime()));
            if (!(tempDir.delete())) {
                throw new IOException("Could not delete temp file: "
                        + tempDir.getAbsolutePath());
            }
            if (!(tempDir.mkdir())) {
                throw new IOException("Could not create temp directory: "
                        + tempDir.getAbsolutePath());
            }

            File canonicalTempDir = tempDir.getCanonicalFile();
            while (entries.hasMoreElements()) {
                ZipEntry entry = (ZipEntry) entries.nextElement();

                // Resolve and validate the output path before any filesystem
                // operation to prevent path traversal (Zip Slip).
                File outFile = new File(canonicalTempDir.getAbsolutePath() + File.separator + entry.getName())
                        .getCanonicalFile();
                if (!outFile.toPath().startsWith(canonicalTempDir.toPath())) {
                    throw new IOException("Bad zip entry: " + entry.getName());
                }

                if (entry.isDirectory()) {
                    // Assume directories are stored parents first then
                    // children.
                    System.err.println(
                            "Extracting directory: "
                                    + entry.getName());
                    // This is not robust, just for demonstration purposes.
                    if (!outFile.mkdir() && !outFile.isDirectory()) {
                        throw new IOException("Could not create directory: " + outFile.getAbsolutePath());
                    }
                    continue;
                }

                System.err.println("Extracting file: " + entry.getName());

                try (InputStream in = zipFile.getInputStream(entry);
                        FileOutputStream fos = new FileOutputStream(outFile);
                        OutputStream out = new BufferedOutputStream(fos)) {
                    copyInputStream(in, out);
                }
            }
        } catch (IOException ioe) {
            System.err.println("Unhandled exception:");
            ioe.printStackTrace();
            return;
        }
    }

}
