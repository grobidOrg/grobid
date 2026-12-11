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
package org.grobid.core.utilities;

import java.util.List;

/**
 * This class is a bean for the YAML configuration of the GROBID instance.
 *
 */
public class GrobidConfig {

    public GrobidParameters grobid;

    public static class GrobidParameters {
        public String grobidHome = "grobid-home";
        public String temp = "./tmp";
        public String nativelibrary = "./lib";

        public PdfParameters pdf;
        public ConsolidationParameters consolidation;
        public HostParameters proxy;

        public String languageDetectorFactory;
        public String sentenceDetectorFactory;

        public int concurrency = 10;
        public int poolMaxWait = 1;

        public DelftParameters delft;
        public WapitiParameters wapiti;
        public LayoutDetectionParameters layoutDetection;
        public List<ModelParameters> models;
    }

    public static class PdfParameters {
        public PdfAltoParameters pdfalto;
        public int blocksMax = 100000;
        public int tokensMax = 1000000;
    }

    public static class PdfAltoParameters {
        public String path;
        public int memoryLimitMb = 6096;
        public int timeoutSec = 60;
        // drop glyphs lying entirely outside the current clip path (hidden text carried by
        // embedded figure PDFs); the pdfalto binaries shipped in grobid-home support
        // -discardClippedText, so this is on by default. Set to false when pointing
        // grobid-home at a pdfalto build that predates the option.
        public boolean discardClippedText = true;
    }

    public static class ConsolidationParameters {
        public String service;
        public HostParameters glutton;
        public CrossrefParameters crossref;
    }

    public static class CrossrefParameters {
        public String mailto;
        public String token;
        public int timeoutSec = 60;
        public long minRequestIntervalMs = -1;
        public boolean postValidation = true;
    }

    public static class HostParameters {
        public String type;
        public String host;
        public int port;
        public String url;
        public int timeoutSec = 60;
    }

    public static class DelftParameters {
        /**
         * Generic parameters relative to the DeLFT engine
         */
        public String install;
        public String pythonVirtualEnv;
    }

    public static class LayoutDetectionParameters {
        /**
         * Layout detector run on the PDF when a request carries no typed areas: its figure,
         * table and paratext regions become the typed areas of the request. "none" (default),
         * "onnx" (the model exported to ONNX, run in Java with ONNX Runtime, pages rendered
         * by poppler's pdftoppm) or "paddle" (PaddleX, called through JEP in the DeLFT Python
         * environment).
         */
        public String engine = "none";
        /** PaddleOCR layout model name, e.g. PP-DocLayout-L */
        public String modelName = "PP-DocLayout-L";
        /**
         * directory of the model files, relative to GROBID home when not absolute. Empty: engine
         * onnx reads models/modelName in GROBID home, engine paddle lets PaddleX resolve
         * modelName in its model cache.
         */
        public String modelDir;
        /** resolution the pages are rendered at for the detector */
        public int dpi = 72;
        /** pages per inference batch */
        public int batchSize = 8;
        /** detection score threshold; 0 or less keeps the model default */
        public double threshold = 0;
        /**
         * engine paddle: number of detector instances, each with its own model on its own
         * thread, so that this many documents are detected at the same time. Engine onnx:
         * number of inferences run at the same time on the one shared model.
         */
        public int workers = 1;
        /**
         * engine paddle: what runs the model: "onnxruntime" (default; needs the PaddleX high-performance
         * inference plugin and Paddle2ONNX) or "paddle" (Paddle Inference). Both give the same
         * boxes; ONNX Runtime is about 2.5 times faster on CPU.
         */
        public String runtime = "onnxruntime";
        /**
         * ONNX Runtime threads of each inference; 0 or less keeps the default (engine onnx:
         * ONNX Runtime's, one per physical core; engine paddle: PaddleX's, 10)
         */
        public int threads = 0;
        /** engine onnx: the pdftoppm executable (poppler-utils) rendering the pages */
        public String pdftoppm = "pdftoppm";
        /**
         * engine onnx: where the model runs, "auto" (an NVIDIA GPU when one is visible and ONNX
         * Runtime has CUDA, the CPU otherwise), "cpu" or "cuda" (an error without GPU or CUDA)
         */
        public String device = "auto";
    }

    public static class WapitiParameters {
        /**
         * Generic parameters relative to the Wapiti engine
         */
        public int nbThreads = 0;
    }

    public static class WapitiModelParameters {
        /**
         * Parameters relative to a specific Wapiti model
         */
        public double epsilon = 0.00001;
        public int window = 20;
        public int nbMaxIterations = 2000;
    }

    public static class DelftModelParameters {
        /**
         * Parameters relative to a specific DeLFT model (train and runtime)
         */
        public String architecture;
        // suffix of the model directory, <model>-<architecture>-<suffix> (DeLFT --suffix)
        public String suffix;
        public boolean useELMo = false;
        public String embeddings_name = "glove-840B";
        public String transformer;

        public DelftModelParameterSet training;
        public DelftModelParameterSet runtime;
    }

    public static class DelftModelParameterSet {
        /**
         * Parameters relative to a specific DeLFT model and either training or runtime
         */
        public int max_sequence_length = -1;
        public int batch_size = -1;
    }

    public static class ModelParameters {
        public String name; /* name of model */
        public String engine; /* value wapiti or delft */

        public WapitiModelParameters wapiti;
        public DelftModelParameters delft;
    }
}
