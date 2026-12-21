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
import java.nio.FloatBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Semaphore;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtProvider;
import ai.onnxruntime.OrtSession;
import ai.onnxruntime.providers.OrtCUDAProviderOptions;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.grobid.core.exceptions.GrobidException;
import org.grobid.core.utilities.GrobidConfig;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.core.utilities.Utilities;

/**
 * Layout detection with a PP-DocLayout model exported to ONNX, run in Java with ONNX Runtime:
 * no Python. It reproduces what PaddleX does around the model: pages rendered by poppler at
 * {@code dpi} as JPEG, resized to the model input with OpenCV's bicubic arithmetic, scaled to
 * [0, 1], then PaddleX's post-processing of the boxes (threshold, layout NMS, page-sized
 * images removed, clipping).
 *
 * The model directory holds the PaddleX export: inference.yml (labels, pre-processing) and
 * inference.onnx. One ONNX Runtime session serves every request; at most {@code workers}
 * inferences run at the same time, each with {@code threads} threads.
 *
 * There is no fallback: when the detector is configured but cannot be loaded or fails on a
 * document, the error is propagated, so a request is never silently processed without it.
 */
public class OnnxLayoutDetector implements LayoutDetector {
    private static final Logger LOGGER = LoggerFactory.getLogger(OnnxLayoutDetector.class);

    static final String MODEL_FILE = "inference.onnx";
    static final String CONFIG_FILE = "inference.yml";
    private static final String INPUT_IMAGE = "image";
    private static final String INPUT_SHAPE = "im_shape";
    private static final String INPUT_SCALE = "scale_factor";
    private static final long RENDER_TIMEOUT_SECONDS = 600;

    private static volatile OnnxLayoutDetector instance;

    private final GrobidConfig.LayoutDetectionParameters parameters;
    private final PdfPageRasterizer rasterizer;
    private final Semaphore inferenceSlots;
    private volatile Model model;

    public static OnnxLayoutDetector getInstance() {
        if (instance == null) {
            synchronized (OnnxLayoutDetector.class) {
                if (instance == null) {
                    instance = new OnnxLayoutDetector(GrobidProperties.getLayoutDetectionParameters());
                }
            }
        }
        return instance;
    }

    OnnxLayoutDetector(GrobidConfig.LayoutDetectionParameters parameters) {
        if (parameters.workers < 1) {
            throw new GrobidException("layoutDetection.workers must be at least 1, got " + parameters.workers);
        }
        if (parameters.batchSize < 1) {
            throw new GrobidException("layoutDetection.batchSize must be at least 1, got " + parameters.batchSize);
        }
        this.parameters = parameters;
        String pdftoppm = parameters.pdftoppm == null || parameters.pdftoppm.isBlank() ? "pdftoppm"
                : parameters.pdftoppm;
        this.rasterizer = new PdfPageRasterizer(pdftoppm, parameters.dpi, RENDER_TIMEOUT_SECONDS);
        this.inferenceSlots = new Semaphore(parameters.workers, true);
    }

    @Override
    public String describe() {
        return "onnx; " + parameters.modelName + "; " + load().device;
    }

    @Override
    public List<LayoutRegion> detect(File pdfFile) {
        Model loaded = load();
        double scale = 72.0 / parameters.dpi;
        List<LayoutRegion> regions = new ArrayList<>();
        rasterizer.render(pdfFile, parameters.batchSize, (start, batch) -> {
            List<List<LayoutBoxFilter.Box>> boxes = loaded.predict(batch, inferenceSlots, pdfFile);
            for (int i = 0; i < batch.size(); i++) {
                PdfPageRasterizer.Page page = batch.get(i);
                List<LayoutBoxFilter.Box> kept = LayoutBoxFilter.filter(
                        boxes.get(i),
                        page.width,
                        page.height,
                        loaded.threshold(parameters.threshold),
                        loaded.imageClass);
                for (LayoutBoxFilter.Box box : kept) {
                    double x1 = box.x1 * scale;
                    double y1 = box.y1 * scale;
                    double x2 = box.x2 * scale;
                    double y2 = box.y2 * scale;
                    regions.add(
                            new LayoutRegion(
                                    start + i + 1, loaded.labels.get(box.classId), box.score, x1, y1, x2 - x1,
                                    y2 - y1));
                }
            }
        });
        return regions;
    }

    private Model load() {
        Model loaded = model;
        if (loaded != null) {
            return loaded;
        }
        synchronized (this) {
            if (model == null) {
                long begin = System.currentTimeMillis();
                Path dir = modelDirectory(parameters);
                model = Model.load(dir, parameters.threads, parameters.device, nativeLibraryFolder());
                LOGGER.info(
                        "Layout detection model {} loaded from {} on ONNX Runtime ({}) in {} ms ({} concurrent inference(s), {} thread(s) each)",
                        parameters.modelName,
                        dir,
                        model.device,
                        System.currentTimeMillis() - begin,
                        parameters.workers,
                        parameters.threads > 0 ? String.valueOf(parameters.threads) : "default");
            }
            return model;
        }
    }

    /** The native library folder of GROBID home for this platform, e.g. grobid-home/lib/lin-64. */
    private static File nativeLibraryFolder() {
        if (GrobidProperties.getGrobidHome() == null) {
            return null;
        }
        return new File(GrobidProperties.getNativeLibraryPath(), Utilities.getOsNameAndArch());
    }

    /**
     * The model directory: modelDir, relative to GROBID home when not absolute, or by default
     * models/modelName in GROBID home, where grobid-home/scripts/export_layout_model.py writes it.
     */
    static Path modelDirectory(GrobidConfig.LayoutDetectionParameters parameters) {
        if (parameters.modelDir != null && !parameters.modelDir.isBlank()) {
            Path dir = Paths.get(parameters.modelDir);
            if (!dir.isAbsolute() && GrobidProperties.getGrobidHome() != null) {
                dir = GrobidProperties.getGrobidHome().toPath().resolve(dir);
            }
            return dir;
        }
        return GrobidProperties.getGrobidHome().toPath().resolve("models").resolve(parameters.modelName);
    }

    /** The ONNX Runtime session and what PaddleX's inference.yml says about the model. */
    static final class Model {
        final OrtEnvironment environment;
        final OrtSession session;
        /** {@link OnnxRuntimeDevice#CPU} or {@link OnnxRuntimeDevice#CUDA} */
        final String device;
        final List<String> labels;
        final int imageClass;
        final double defaultThreshold;
        final int inputHeight;
        final int inputWidth;

        private Model(OrtEnvironment environment, OrtSession session, String device, List<String> labels,
                double defaultThreshold, int inputHeight, int inputWidth) {
            this.environment = environment;
            this.session = session;
            this.device = device;
            this.labels = labels;
            this.imageClass = labels.indexOf("image");
            this.defaultThreshold = defaultThreshold;
            this.inputHeight = inputHeight;
            this.inputWidth = inputWidth;
        }

        double threshold(double configured) {
            return configured > 0 ? configured : defaultThreshold;
        }

        /**
         * @param device layoutDetection.device: "auto", "cpu" or "cuda", see {@link OnnxRuntimeDevice#resolve}
         * @param nativeLibraryFolder where to look for the native libraries of the GPU build of
         *        ONNX Runtime, see {@link OnnxRuntimeDevice}; null to keep those of the jar
         */
        static Model load(Path dir, int threads, String device, File nativeLibraryFolder) {
            Path onnx = dir.resolve(MODEL_FILE);
            Path config = dir.resolve(CONFIG_FILE);
            if (!Files.isRegularFile(onnx) || !Files.isRegularFile(config)) {
                throw new GrobidException("The layout model directory "
                        + dir
                        + " needs "
                        + MODEL_FILE
                        + " and "
                        + CONFIG_FILE
                        + ": export the PaddleX model to ONNX once, with `python grobid-home/scripts/export_layout_model.py"
                        + " --output "
                        + dir
                        + "` (see the script for its Python requirements)");
            }
            JsonNode yml;
            try {
                yml = new ObjectMapper(new YAMLFactory()).readTree(config.toFile());
            } catch (IOException e) {
                throw new GrobidException("Unreadable layout model configuration " + config, e);
            }
            List<String> labels = new ArrayList<>();
            yml.path("label_list").forEach(label -> labels.add(label.asText()));
            if (labels.isEmpty()) {
                throw new GrobidException("No label_list in " + config);
            }
            int[] size = checkPreprocessing(yml.path("Preprocess"), config);
            double threshold = yml.path("draw_threshold").asDouble(0.5);
            Path gpuLibraries = OnnxRuntimeDevice.useGpuLibrariesIfPresent(nativeLibraryFolder);
            boolean cudaProvider = OrtEnvironment.getAvailableProviders().contains(OrtProvider.CUDA);
            boolean gpuVisible = OnnxRuntimeDevice
                    .nvidiaGpuVisible(Path.of("/dev"), System.getenv("CUDA_VISIBLE_DEVICES"));
            String resolved = OnnxRuntimeDevice.resolve(device, cudaProvider, gpuVisible);
            if (gpuVisible && !cudaProvider) {
                LOGGER.warn(
                        "An NVIDIA GPU is visible but this ONNX Runtime has no CUDA support: the layout detection"
                                + " runs on the CPU. The native libraries of the onnxruntime_gpu jar of the same version, in {},"
                                + " would let it use the GPU (the -full-gpu Docker images have them, on amd64)",
                        nativeLibraryFolder == null ? "grobid-home/lib/lin-64/" + OnnxRuntimeDevice.GPU_LIBRARY_DIR
                                : new File(nativeLibraryFolder, OnnxRuntimeDevice.GPU_LIBRARY_DIR));
            } else if (gpuLibraries != null) {
                LOGGER.info(
                        "ONNX Runtime native libraries from {}, CUDA {}, NVIDIA GPU {}: layout detection on {}",
                        gpuLibraries,
                        cudaProvider ? "available" : "not available",
                        gpuVisible ? "visible" : "not visible",
                        resolved);
            }
            try {
                OrtEnvironment environment = OrtEnvironment.getEnvironment();
                OrtSession.SessionOptions options = new OrtSession.SessionOptions();
                if (threads > 0) {
                    options.setIntraOpNumThreads(threads);
                }
                if (OnnxRuntimeDevice.CUDA.equals(resolved)) {
                    addCuda(options);
                }
                OrtSession session = createSession(environment, onnx, options, resolved);
                Set<String> inputs = session.getInputNames();
                if (!inputs.containsAll(List.of(INPUT_IMAGE, INPUT_SHAPE, INPUT_SCALE))
                        || session.getNumOutputs() != 2) {
                    session.close();
                    throw new GrobidException("Unexpected layout model "
                            + onnx
                            + ": inputs "
                            + inputs
                            + ", "
                            + session.getNumOutputs()
                            + " outputs; expected inputs "
                            + INPUT_IMAGE
                            + ", "
                            + INPUT_SHAPE
                            + ", "
                            + INPUT_SCALE
                            + " and 2 outputs (boxes, boxes per image)");
                }
                return new Model(environment, session, resolved, labels, threshold, size[0], size[1]);
            } catch (OrtException e) {
                throw new GrobidException("Could not load the layout model " + onnx + " in ONNX Runtime", e);
            }
        }

        /**
         * Runs the session on GPU 0 (of those CUDA_VISIBLE_DEVICES leaves). The memory arena grows
         * by what is requested rather than by doubling, since the GPU is shared with the DeLFT models.
         */
        private static void addCuda(OrtSession.SessionOptions options) {
            try {
                OrtCUDAProviderOptions cuda = new OrtCUDAProviderOptions(0);
                cuda.add("arena_extend_strategy", "kSameAsRequested");
                options.addCUDA(cuda);
            } catch (OrtException e) {
                throw cudaFailure(e);
            }
        }

        private static OrtSession createSession(
                OrtEnvironment environment,
                Path onnx,
                OrtSession.SessionOptions options,
                String device) throws OrtException {
            try {
                return environment.createSession(onnx.toString(), options);
            } catch (OrtException e) {
                if (OnnxRuntimeDevice.CUDA.equals(device)) {
                    throw cudaFailure(e);
                }
                throw e;
            }
        }

        private static GrobidException cudaFailure(OrtException e) {
            return new GrobidException("ONNX Runtime could not run the layout model on the GPU (CUDA): its CUDA"
                    + " provider needs the CUDA 12 runtime, cuBLAS, cuFFT, cuRAND, NVRTC and cuDNN 9 on"
                    + " LD_LIBRARY_PATH, and a GPU its build supports. Set layoutDetection.device to \"cpu\" to"
                    + " run it on the CPU", e);
        }

        /**
         * The pre-processing this class implements: Resize to a fixed size, bicubic, aspect ratio
         * not kept; NormalizeImage to [0, 1] (mean 0, std 1); Permute to channels first. Anything
         * else in the model configuration is refused rather than run differently.
         *
         * @return the input height and width
         */
        static int[] checkPreprocessing(JsonNode steps, Path config) {
            List<String> types = new ArrayList<>();
            int[] size = null;
            for (JsonNode step : steps) {
                String type = step.path("type").asText();
                types.add(type);
                switch (type) {
                    case "Resize" -> {
                        JsonNode target = step.path("target_size");
                        if (target.size() != 2 || step.path("keep_ratio").asBoolean(false)
                                || step.path("interp").asInt(-1) != 2) {
                            throw unsupported(config, step);
                        }
                        // PaddleX's target_size is [height, width]
                        size = new int[]{target.get(0).asInt(), target.get(1).asInt()};
                    }
                    case "NormalizeImage" -> {
                        if (!step.path("is_scale").asBoolean(true)
                                || !allEqual(step.path("mean"), 0.0) || !allEqual(step.path("std"), 1.0)) {
                            throw unsupported(config, step);
                        }
                    }
                    case "Permute" -> {
                    }
                    default -> throw unsupported(config, step);
                }
            }
            if (!types.equals(List.of("Resize", "NormalizeImage", "Permute")) || size == null) {
                throw new GrobidException("Unsupported pre-processing "
                        + types
                        + " in "
                        + config
                        + ": expected Resize, NormalizeImage, Permute");
            }
            return size;
        }

        private static boolean allEqual(JsonNode values, double expected) {
            if (values.size() != 3) {
                return false;
            }
            for (JsonNode value : values) {
                if (value.asDouble() != expected) {
                    return false;
                }
            }
            return true;
        }

        private static GrobidException unsupported(Path config, JsonNode step) {
            return new GrobidException("Unsupported pre-processing step " + step + " in " + config);
        }

        /** Raw boxes of every page of the batch, in pixels of the page images. */
        List<List<LayoutBoxFilter.Box>> predict(List<PdfPageRasterizer.Page> pages, Semaphore slots, File pdfFile) {
            int n = pages.size();
            int plane = inputHeight * inputWidth;
            float[] image = new float[n * 3 * plane];
            float[] shape = new float[n * 2];
            float[] scale = new float[n * 2];
            for (int i = 0; i < n; i++) {
                PdfPageRasterizer.Page page = pages.get(i);
                int[] resized = BicubicResizer.resize(page.rgb, page.width, page.height, inputWidth, inputHeight);
                int offset = i * 3 * plane;
                for (int p = 0; p < plane; p++) {
                    for (int c = 0; c < 3; c++) {
                        image[offset + c * plane + p] = (float) resized[p * 3 + c] * (float) (1.0 / 255.0);
                    }
                }
                shape[2 * i] = inputHeight;
                shape[2 * i + 1] = inputWidth;
                scale[2 * i] = (float) ((double) inputHeight / page.height);
                scale[2 * i + 1] = (float) ((double) inputWidth / page.width);
            }
            Map<String, OnnxTensor> inputs = new HashMap<>();
            try {
                inputs.put(
                        INPUT_IMAGE,
                        OnnxTensor.createTensor(
                                environment,
                                FloatBuffer.wrap(image),
                                new long[]{n, 3, inputHeight, inputWidth}));
                inputs.put(
                        INPUT_SHAPE,
                        OnnxTensor.createTensor(environment, FloatBuffer.wrap(shape), new long[]{n, 2}));
                inputs.put(
                        INPUT_SCALE,
                        OnnxTensor.createTensor(environment, FloatBuffer.wrap(scale), new long[]{n, 2}));
                slots.acquire();
                try (OrtSession.Result result = session.run(inputs)) {
                    return split(result.get(0), result.get(1), n);
                } finally {
                    slots.release();
                }
            } catch (OrtException e) {
                throw new GrobidException("Layout detection failed on " + pdfFile, e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new GrobidException("Interrupted while waiting to run the layout detection of " + pdfFile, e);
            } finally {
                inputs.values().forEach(OnnxTensor::close);
            }
        }

        /** Split the [boxes, 6] output (class, score, x1, y1, x2, y2) by the per-image box counts. */
        private static List<List<LayoutBoxFilter.Box>> split(OnnxValue boxesValue, OnnxValue countsValue, int n)
                throws OrtException {
            float[][] boxes = (float[][]) boxesValue.getValue();
            Object countsObject = countsValue.getValue();
            long[] counts = new long[n];
            if (countsObject instanceof int[] ints && ints.length == n) {
                for (int i = 0; i < n; i++) {
                    counts[i] = ints[i];
                }
            } else if (countsObject instanceof long[] longs && longs.length == n) {
                counts = longs;
            } else {
                throw new GrobidException("Unexpected box counts output of the layout model: " + countsObject);
            }
            List<List<LayoutBoxFilter.Box>> pages = new ArrayList<>(n);
            int row = 0;
            for (int i = 0; i < n; i++) {
                List<LayoutBoxFilter.Box> page = new ArrayList<>();
                for (long k = 0; k < counts[i]; k++, row++) {
                    float[] b = boxes[row];
                    page.add(new LayoutBoxFilter.Box((int) b[0], b[1], b[2], b[3], b[4], b[5]));
                }
                pages.add(page);
            }
            if (row != boxes.length) {
                throw new GrobidException("The layout model returned " + boxes.length + " boxes but counted " + row);
            }
            return pages;
        }
    }
}
