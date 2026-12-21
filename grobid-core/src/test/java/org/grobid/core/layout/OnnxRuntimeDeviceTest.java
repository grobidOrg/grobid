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
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.commons.io.FileUtils;
import org.junit.Test;

import org.grobid.core.exceptions.GrobidException;

public class OnnxRuntimeDeviceTest {

    @Test
    public void testAutoTakesTheGpuOnlyWithCudaAndAGpu() {
        assertThat(OnnxRuntimeDevice.resolve("auto", true, true), is("cuda"));
        assertThat(OnnxRuntimeDevice.resolve("auto", true, false), is("cpu"));
        assertThat(OnnxRuntimeDevice.resolve("auto", false, true), is("cpu"));
        assertThat(OnnxRuntimeDevice.resolve("auto", false, false), is("cpu"));
        assertThat(OnnxRuntimeDevice.resolve(null, true, true), is("cuda"));
        assertThat(OnnxRuntimeDevice.resolve(" ", false, false), is("cpu"));
    }

    @Test
    public void testCpuStaysOnTheCpu() {
        assertThat(OnnxRuntimeDevice.resolve("cpu", true, true), is("cpu"));
        assertThat(OnnxRuntimeDevice.resolve("CPU", false, false), is("cpu"));
    }

    @Test
    public void testCudaFailsLoudlyWithoutCudaOrGpu() {
        assertThat(OnnxRuntimeDevice.resolve("cuda", true, true), is("cuda"));
        GrobidException noCuda = assertThrows(
                GrobidException.class,
                () -> OnnxRuntimeDevice.resolve("cuda", false, true));
        assertThat(noCuda.getMessage(), containsString("no CUDA support"));
        GrobidException noGpu = assertThrows(
                GrobidException.class,
                () -> OnnxRuntimeDevice.resolve("cuda", true, false));
        assertThat(noGpu.getMessage(), containsString("no NVIDIA GPU"));
    }

    @Test
    public void testUnknownDeviceFails() {
        assertThrows(GrobidException.class, () -> OnnxRuntimeDevice.resolve("gpu", true, true));
    }

    @Test
    public void testGpuVisibleFromTheDeviceNodes() throws IOException {
        Path dev = Files.createTempDirectory("dev");
        try {
            Files.createFile(dev.resolve("nvidiactl"));
            Files.createFile(dev.resolve("nvidia-uvm"));
            assertThat(OnnxRuntimeDevice.nvidiaGpuVisible(dev, null), is(false));
            Files.createFile(dev.resolve("nvidia0"));
            assertThat(OnnxRuntimeDevice.nvidiaGpuVisible(dev, null), is(true));
            assertThat(OnnxRuntimeDevice.nvidiaGpuVisible(dev, "0"), is(true));
            assertThat(OnnxRuntimeDevice.nvidiaGpuVisible(dev, ""), is(false));
            assertThat(OnnxRuntimeDevice.nvidiaGpuVisible(dev, "-1"), is(false));
            assertThat(OnnxRuntimeDevice.nvidiaGpuVisible(dev.resolve("missing"), null), is(false));
        } finally {
            FileUtils.deleteQuietly(dev.toFile());
        }
    }

    @Test
    public void testGpuLibrariesOnlyWhenTheCudaProviderIsThere() throws IOException {
        Path lib = Files.createTempDirectory("lib");
        String before = System.getProperty(OnnxRuntimeDevice.NATIVE_PATH_PROPERTY);
        try {
            System.clearProperty(OnnxRuntimeDevice.NATIVE_PATH_PROPERTY);
            Path gpu = Files.createDirectory(lib.resolve(OnnxRuntimeDevice.GPU_LIBRARY_DIR));
            assertThat(OnnxRuntimeDevice.useGpuLibrariesIfPresent(lib.toFile()), is(nullValue()));
            assertThat(System.getProperty(OnnxRuntimeDevice.NATIVE_PATH_PROPERTY), is(nullValue()));

            Files.createFile(gpu.resolve(OnnxRuntimeDevice.CUDA_PROVIDER_LIBRARY));
            assertThat(OnnxRuntimeDevice.useGpuLibrariesIfPresent(lib.toFile()), is(gpu));
            assertThat(
                    System.getProperty(OnnxRuntimeDevice.NATIVE_PATH_PROPERTY),
                    is(gpu.toAbsolutePath().toString()));

            // a folder chosen by the user is kept
            System.setProperty(OnnxRuntimeDevice.NATIVE_PATH_PROPERTY, "/somewhere/else");
            assertThat(OnnxRuntimeDevice.useGpuLibrariesIfPresent(lib.toFile()), is(Path.of("/somewhere/else")));
            assertThat(System.getProperty(OnnxRuntimeDevice.NATIVE_PATH_PROPERTY), is("/somewhere/else"));
        } finally {
            if (before == null) {
                System.clearProperty(OnnxRuntimeDevice.NATIVE_PATH_PROPERTY);
            } else {
                System.setProperty(OnnxRuntimeDevice.NATIVE_PATH_PROPERTY, before);
            }
            FileUtils.deleteQuietly(lib.toFile());
        }
    }
}
