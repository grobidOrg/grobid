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
package org.grobid.core.jni;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jep.Jep;
import jep.JepConfig;
import jep.JepException;
import jep.SharedInterpreter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.grobid.core.exceptions.GrobidException;
import org.grobid.core.layout.LayoutRegion;
import org.grobid.core.utilities.GrobidConfig;
import org.grobid.core.utilities.GrobidProperties;

/**
 * Layout detection with a PaddleOCR LayoutDetection model (PP-DocLayout), called in-process
 * through JEP, in the Python environment used for DeLFT.
 *
 * Like the DeLFT pools, a JEP interpreter must be used by the thread that created it, so the
 * interpreter lives on one dedicated worker thread and every detection is submitted to it.
 * Detections are therefore serialised; the model itself runs its inference on several CPU
 * threads. The model is loaded at the first detection.
 *
 * There is no fallback: when the detector is configured but cannot be loaded or fails on a
 * document, the error is propagated, so a request is never silently processed without it.
 */
public class PaddleLayoutDetector {
    private static final Logger LOGGER = LoggerFactory.getLogger(PaddleLayoutDetector.class);

    private static final String SCRIPT = "paddle_layout.py";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static volatile PaddleLayoutDetector instance;

    private final GrobidConfig.LayoutDetectionParameters parameters;
    private final ExecutorService executor;
    // created, used and closed on the executor thread only
    private Jep jep;

    public static PaddleLayoutDetector getInstance() {
        if (instance == null) {
            synchronized (PaddleLayoutDetector.class) {
                if (instance == null) {
                    instance = new PaddleLayoutDetector(GrobidProperties.getLayoutDetectionParameters());
                }
            }
        }
        return instance;
    }

    private PaddleLayoutDetector(GrobidConfig.LayoutDetectionParameters parameters) {
        this.parameters = parameters;
        // daemon thread so that a wedged Python interpreter can never prevent the JVM from exiting
        this.executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "jep-layout-worker");
            t.setDaemon(true);
            return t;
        });
        Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown));
    }

    /**
     * Detect the layout regions of every page of the PDF.
     *
     * @return the detector boxes, page 1-based, in PDF points from the top-left page corner
     */
    public List<LayoutRegion> detect(File pdfFile) {
        String pdfPath = pdfFile.getAbsolutePath();
        Future<String> result = executor.submit(() -> {
            Object json = interpreter().invoke(
                    "grobid_layout_detect",
                    pdfPath,
                    parameters.dpi,
                    parameters.batchSize);
            return (String) json;
        });
        String json;
        try {
            json = result.get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GrobidException("Interrupted during the layout detection of " + pdfPath, e);
        } catch (ExecutionException e) {
            throw new GrobidException("Layout detection failed on " + pdfPath, e.getCause());
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<LayoutRegion>>() {
            });
        } catch (IOException e) {
            throw new GrobidException("Unreadable layout detection result for " + pdfPath, e);
        }
    }

    private Jep interpreter() throws JepException, IOException {
        if (jep != null) {
            return jep;
        }
        LOGGER.info("Loading the layout detection model {} through JEP", parameters.modelName);
        long start = System.currentTimeMillis();
        try {
            SharedInterpreter.setConfig(jepConfig());
        } catch (JepException e) {
            // the shared interpreter was already started, e.g. by a DeLFT model
            LOGGER.debug("JEP shared interpreter already initialised");
        }
        Jep created = new SharedInterpreter();
        try {
            created.exec(script());
            created.invoke(
                    "grobid_layout_init",
                    parameters.modelName,
                    parameters.modelDir == null ? "" : parameters.modelDir,
                    parameters.threshold);
        } catch (RuntimeException e) {
            created.close();
            throw e;
        }
        jep = created;
        LOGGER.info(
                "Layout detection model {} loaded in {} ms",
                parameters.modelName,
                System.currentTimeMillis() - start);
        return jep;
    }

    private static JepConfig jepConfig() {
        JepConfig config = new JepConfig();
        config.redirectStdout(System.out);
        config.redirectStdErr(System.err);
        Path sitePackages = PythonEnvironmentConfig.getInstance().getSitePackagesPath();
        if (sitePackages != null) {
            config.addIncludePaths(sitePackages.toString());
        }
        config.setClassLoader(Thread.currentThread().getContextClassLoader());
        return config;
    }

    private static String script() throws IOException {
        try (InputStream in = PaddleLayoutDetector.class.getResourceAsStream(SCRIPT)) {
            if (in == null) {
                throw new IOException("Missing resource " + SCRIPT);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /**
     * Close the interpreter on its own thread (JEP refuses any other) and stop the worker.
     */
    public void shutdown() {
        if (executor.isShutdown()) {
            return;
        }
        try {
            executor.submit(() -> {
                if (jep != null) {
                    try {
                        jep.close();
                    } catch (JepException e) {
                        LOGGER.warn("Could not close the layout detection interpreter", e);
                    }
                    jep = null;
                }
            }).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            LOGGER.warn("Could not close the layout detection interpreter on its thread", e);
        } finally {
            executor.shutdownNow();
        }
    }
}
