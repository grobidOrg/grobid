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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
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
import org.grobid.core.layout.LayoutDetector;
import org.grobid.core.layout.LayoutRegion;
import org.grobid.core.utilities.GrobidConfig;
import org.grobid.core.utilities.GrobidProperties;

/**
 * Layout detection with a PaddleX layout model (PP-DocLayout), called in-process through JEP,
 * in the Python environment used for DeLFT. The model runs on ONNX Runtime (default) or on
 * Paddle Inference, see {@code layoutDetection.runtime}.
 *
 * A JEP interpreter must be used by the thread that created it, so each detector instance
 * (worker) is a dedicated thread with its own interpreter and its own copy of the model, and a
 * detection is run by an idle worker. With {@code workers} instances, that many documents are
 * detected at the same time; the inference releases the Python lock, so the instances
 * really run in parallel. All the instances are loaded, one after the other, at the first
 * detection.
 *
 * There is no fallback: when the detector is configured but cannot be loaded or fails on a
 * document, the error is propagated, so a request is never silently processed without it.
 */
public class PaddleLayoutDetector implements LayoutDetector {
    private static final Logger LOGGER = LoggerFactory.getLogger(PaddleLayoutDetector.class);

    private static final String SCRIPT = "paddle_layout.py";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static volatile PaddleLayoutDetector instance;

    private final GrobidConfig.LayoutDetectionParameters parameters;
    private final String runtime;
    private final List<Worker> workers = new ArrayList<>();
    private final BlockingQueue<Worker> idle = new LinkedBlockingQueue<>();
    private volatile boolean started = false;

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
        if (parameters.workers < 1) {
            throw new GrobidException("layoutDetection.workers must be at least 1, got " + parameters.workers);
        }
        this.parameters = parameters;
        this.runtime = GrobidProperties.getLayoutDetectionRuntime();
        for (int i = 0; i < parameters.workers; i++) {
            workers.add(new Worker(i));
        }
        Runtime.getRuntime().addShutdownHook(new Thread(this::shutdown));
    }

    /**
     * Detect the layout regions of every page of the PDF.
     *
     * @return the detector boxes, page 1-based, in PDF points from the top-left page corner
     */
    @Override
    public String describe() {
        start();
        return "paddle (" + runtime + "); " + parameters.modelName + "; " + workers.get(0).device;
    }

    @Override
    public List<LayoutRegion> detect(File pdfFile) {
        String pdfPath = pdfFile.getAbsolutePath();
        start();
        String json;
        Worker worker;
        try {
            worker = idle.take();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GrobidException("Interrupted while waiting for a layout detector for " + pdfPath, e);
        }
        try {
            json = worker.run(() -> worker.detect(pdfPath));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new GrobidException("Interrupted during the layout detection of " + pdfPath, e);
        } catch (ExecutionException e) {
            throw new GrobidException("Layout detection failed on " + pdfPath, e.getCause());
        } finally {
            idle.add(worker);
        }
        try {
            return MAPPER.readValue(json, new TypeReference<List<LayoutRegion>>() {
            });
        } catch (IOException e) {
            throw new GrobidException("Unreadable layout detection result for " + pdfPath, e);
        }
    }

    /**
     * Load the model in every worker, one worker after the other: loading Paddle installs its
     * signal handlers, which the script then replaces with the JVM ones, and this must not
     * happen while another worker is running. A worker that failed to load is retried at the
     * next detection.
     */
    private void start() {
        if (started) {
            return;
        }
        synchronized (this) {
            if (started) {
                return;
            }
            long begin = System.currentTimeMillis();
            for (Worker worker : workers) {
                try {
                    worker.run(() -> {
                        worker.load();
                        return null;
                    });
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new GrobidException("Interrupted while loading the layout detection model", e);
                } catch (ExecutionException e) {
                    throw new GrobidException(
                            "Could not load the layout detection model " + parameters.modelName, e.getCause());
                }
            }
            idle.addAll(workers);
            started = true;
            LOGGER.info(
                    "Layout detection model {} loaded in {} worker(s) in {} ms",
                    parameters.modelName,
                    workers.size(),
                    System.currentTimeMillis() - begin);
        }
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
     * Close the interpreters on their own threads (JEP refuses any other) and stop the workers.
     */
    public void shutdown() {
        for (Worker worker : workers) {
            worker.shutdown();
        }
    }

    /** One detector instance: a thread, its JEP interpreter and its copy of the model. */
    private final class Worker {
        private final int id;
        private final ExecutorService executor;
        // created, used and closed on the executor thread only
        private Jep jep;
        // the device the model runs on, set once loaded
        private volatile String device;

        Worker(int id) {
            this.id = id;
            // daemon thread so that a wedged Python interpreter can never prevent the JVM from exiting
            this.executor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "jep-layout-worker-" + id);
                t.setDaemon(true);
                return t;
            });
        }

        <T> T run(Callable<T> task) throws InterruptedException, ExecutionException {
            Future<T> result = executor.submit(task);
            return result.get();
        }

        void load() throws JepException, IOException {
            if (jep != null) {
                return;
            }
            long begin = System.currentTimeMillis();
            try {
                SharedInterpreter.setConfig(jepConfig());
            } catch (JepException e) {
                // the shared interpreter was already started, e.g. by a DeLFT model or another worker
                LOGGER.debug("JEP shared interpreter already initialised");
            }
            Jep created = new SharedInterpreter();
            try {
                created.exec(script());
                device = (String) created.invoke(
                        "grobid_layout_init",
                        id,
                        parameters.modelName,
                        parameters.modelDir == null ? "" : parameters.modelDir,
                        parameters.threshold,
                        runtime,
                        parameters.threads);
            } catch (RuntimeException e) {
                created.close();
                throw e;
            }
            jep = created;
            LOGGER.info(
                    "Layout detection worker {}: model {} loaded on {} ({}) in {} ms",
                    id,
                    parameters.modelName,
                    runtime,
                    device,
                    System.currentTimeMillis() - begin);
        }

        String detect(String pdfPath) {
            return (String) jep.invoke("grobid_layout_detect", id, pdfPath, parameters.dpi, parameters.batchSize);
        }

        void shutdown() {
            if (executor.isShutdown()) {
                return;
            }
            try {
                executor.submit(() -> {
                    if (jep != null) {
                        try {
                            jep.invoke("grobid_layout_release", id);
                        } catch (JepException e) {
                            LOGGER.warn("Could not release the layout detection model of worker {}", id, e);
                        }
                        try {
                            jep.close();
                        } catch (JepException e) {
                            LOGGER.warn("Could not close the layout detection interpreter of worker {}", id, e);
                        }
                        jep = null;
                    }
                }).get(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException | TimeoutException e) {
                LOGGER.warn("Could not close the layout detection interpreter of worker {} on its thread", id, e);
            } finally {
                executor.shutdownNow();
            }
        }
    }
}
