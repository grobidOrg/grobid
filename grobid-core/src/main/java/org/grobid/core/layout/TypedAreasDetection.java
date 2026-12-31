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
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.exceptions.GrobidException;
import org.grobid.core.jni.PaddleLayoutDetector;
import org.grobid.core.utilities.GrobidProperties;

/**
 * The built-in layout detection of a full text request: the figure, table and paratext areas
 * detected on the PDF, used as the typed areas when the request carries none. It only needs the
 * PDF, so it can be started in the background with {@link #start} when the request arrives and
 * run while pdfalto and the segmentation work, then be collected with {@link #await}.
 */
public final class TypedAreasDetection {
    private static final Logger LOGGER = LoggerFactory.getLogger(TypedAreasDetection.class);

    /** The typed areas detected on a PDF, and the detector that found them. */
    public record Result(List<TypedArea> areas, String detector) {
    }

    // one thread per request running a detection, so bounded by the concurrency of GROBID; daemon
    // threads, so that a detection still running never keeps the JVM alive
    private static final AtomicInteger THREADS = new AtomicInteger();
    private static final ExecutorService EXECUTOR = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "layout-detection-" + THREADS.incrementAndGet());
        t.setDaemon(true);
        return t;
    });

    private TypedAreasDetection() {
    }

    /** Whether the request needs the layout detection: a detector is configured and it has no typed areas. */
    public static boolean needed(GrobidAnalysisConfig config) {
        List<TypedArea> requested = config.getTypedAreas();
        return (requested == null || requested.isEmpty()) && GrobidProperties.isLayoutDetectionEnabled();
    }

    /**
     * Start the detection of the PDF in the background when the request needs it.
     *
     * @return the pending detection, null when the request does not need it
     */
    public static Future<Result> start(File pdfFile, GrobidAnalysisConfig config) {
        if (!needed(config)) {
            return null;
        }
        return EXECUTOR.submit(() -> detect(pdfFile));
    }

    /** Detect the typed areas of the PDF, in the calling thread. */
    public static Result detect(File pdfFile) {
        long start = System.currentTimeMillis();
        LayoutDetector detector = GrobidProperties.LAYOUT_DETECTION_ONNX
                .equals(GrobidProperties.getLayoutDetectionEngine())
                        ? OnnxLayoutDetector.getInstance()
                        : PaddleLayoutDetector.getInstance();
        List<LayoutRegion> regions = detector.detect(pdfFile);
        List<TypedArea> areas = LayoutRegionGrouper.toTypedAreas(regions);
        LOGGER.info(
                "Layout detection: {} regions, {} typed areas in {} ms",
                regions.size(),
                areas.size(),
                System.currentTimeMillis() - start);
        return new Result(areas, detector.describe());
    }

    /** Wait for a detection started with {@link #start}; its failure is the failure of the request. */
    public static Result await(Future<Result> pending, File pdfFile) {
        long start = System.currentTimeMillis();
        try {
            Result result = pending.get();
            LOGGER.debug("Layout detection of {} waited for {} ms", pdfFile, System.currentTimeMillis() - start);
            return result;
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new GrobidException("Layout detection failed on " + pdfFile, cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            pending.cancel(true);
            throw new GrobidException("Interrupted while waiting for the layout detection of " + pdfFile, e);
        }
    }
}
