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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.grobid.core.exceptions.GrobidException;

/**
 * Where the layout model runs with ONNX Runtime: on the CPU, or on an NVIDIA GPU through
 * ONNX Runtime's CUDA execution provider.
 *
 * GROBID depends on the CPU build of ONNX Runtime. The GPU build has the same Java classes and
 * differs only by its native libraries, which are too large to go into every distribution
 * (the CUDA provider alone is about 700 MB): GROBID uses them when they are found in
 * {@value #GPU_LIBRARY_DIR} under the native library folder of GROBID home
 * (grobid-home/lib/lin-64/onnxruntime-gpu), where the GPU Docker images put them. The CUDA
 * libraries they need (CUDA runtime 12, cuBLAS, cuFFT, cuRAND, NVRTC, cuDNN 9) must be on
 * LD_LIBRARY_PATH.
 */
final class OnnxRuntimeDevice {

    static final String AUTO = "auto";
    static final String CPU = "cpu";
    static final String CUDA = "cuda";

    /** ONNX Runtime's system property for the folder of its native libraries. */
    static final String NATIVE_PATH_PROPERTY = "onnxruntime.native.path";
    static final String GPU_LIBRARY_DIR = "onnxruntime-gpu";
    static final String CUDA_PROVIDER_LIBRARY = "libonnxruntime_providers_cuda.so";

    private static final Pattern NVIDIA_DEVICE = Pattern.compile("nvidia\\d+");

    private OnnxRuntimeDevice() {
    }

    /**
     * Points ONNX Runtime at the native libraries of its GPU build when the folder of native
     * libraries has them and nothing else was chosen with {@value #NATIVE_PATH_PROPERTY}. To be
     * called before ONNX Runtime is first used: it reads the property once, when it loads.
     *
     * @return the folder used, or null when ONNX Runtime keeps the libraries of its jar
     */
    static Path useGpuLibrariesIfPresent(File nativeLibraryFolder) {
        String chosen = System.getProperty(NATIVE_PATH_PROPERTY);
        if (chosen != null && !chosen.isBlank()) {
            return Path.of(chosen);
        }
        if (nativeLibraryFolder == null) {
            return null;
        }
        Path dir = nativeLibraryFolder.toPath().resolve(GPU_LIBRARY_DIR);
        if (!Files.isRegularFile(dir.resolve(CUDA_PROVIDER_LIBRARY))) {
            return null;
        }
        System.setProperty(NATIVE_PATH_PROPERTY, dir.toAbsolutePath().toString());
        return dir;
    }

    /**
     * Whether an NVIDIA GPU is given to this process: a device node /dev/nvidiaN (the NVIDIA
     * Container Toolkit creates them in a container only for the GPUs passed with --gpus), and
     * not hidden by an empty or -1 CUDA_VISIBLE_DEVICES.
     */
    static boolean nvidiaGpuVisible(Path devices, String cudaVisibleDevices) {
        if (cudaVisibleDevices != null
                && (cudaVisibleDevices.isBlank() || cudaVisibleDevices.trim().equals("-1"))) {
            return false;
        }
        if (!Files.isDirectory(devices)) {
            return false;
        }
        try (Stream<Path> files = Files.list(devices)) {
            return files.anyMatch(f -> NVIDIA_DEVICE.matcher(f.getFileName().toString()).matches());
        } catch (IOException e) {
            throw new GrobidException("Cannot list " + devices + " to look for an NVIDIA GPU", e);
        }
    }

    /**
     * The device to run on, {@value #CPU} or {@value #CUDA}, for the configured one:
     * <ul>
     * <li>"auto" (or empty): the GPU when one is visible and ONNX Runtime has CUDA, the CPU
     * otherwise</li>
     * <li>"cpu": the CPU</li>
     * <li>"cuda": the GPU, and an error when there is none or ONNX Runtime has no CUDA</li>
     * </ul>
     */
    static String resolve(String configured, boolean cudaProvider, boolean gpuVisible) {
        String device = configured == null || configured.isBlank() ? AUTO : configured.trim().toLowerCase();
        switch (device) {
            case CPU :
                return CPU;
            case AUTO :
                return cudaProvider && gpuVisible ? CUDA : CPU;
            case CUDA :
                if (!cudaProvider) {
                    throw new GrobidException("layoutDetection.device is \"cuda\" but this ONNX Runtime has no CUDA"
                            + " support: put the native libraries of the onnxruntime_gpu jar of the same version in "
                            + "grobid-home/lib/lin-64/"
                            + GPU_LIBRARY_DIR
                            + " (the -full-gpu Docker images have them), or set layoutDetection.device to \"auto\"");
                }
                if (!gpuVisible) {
                    throw new GrobidException("layoutDetection.device is \"cuda\" but no NVIDIA GPU is visible"
                            + " (no /dev/nvidiaN, or CUDA_VISIBLE_DEVICES hides them; in Docker, run with --gpus)");
                }
                return CUDA;
            default :
                throw new GrobidException(
                        "Unknown layoutDetection.device \"" + configured + "\": use \"auto\", \"cpu\" or \"cuda\"");
        }
    }
}
