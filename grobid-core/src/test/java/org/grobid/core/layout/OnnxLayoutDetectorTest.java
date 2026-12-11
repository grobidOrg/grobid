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
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.exceptions.GrobidException;
import org.grobid.core.utilities.GrobidConfig;
import org.grobid.core.utilities.GrobidProperties;

public class OnnxLayoutDetectorTest {
    @BeforeClass
    public static void init() {
        GrobidProperties.getInstance();
    }

    // the Preprocess section of PP-DocLayout-L's inference.yml (PaddleX 3.4)
    private static final String PP_DOCLAYOUT_L = String.join(
            "\n",
            "- interp: 2",
            "  keep_ratio: false",
            "  target_size: [640, 640]",
            "  type: Resize",
            "- mean: [0.0, 0.0, 0.0]",
            "  norm_type: none",
            "  std: [1.0, 1.0, 1.0]",
            "  type: NormalizeImage",
            "- type: Permute");

    private static JsonNode yaml(String text) throws IOException {
        return new ObjectMapper(new YAMLFactory()).readTree(text);
    }

    @Test
    public void testPpDocLayoutPreprocessingAccepted() throws IOException {
        int[] size = OnnxLayoutDetector.Model.checkPreprocessing(yaml(PP_DOCLAYOUT_L), Paths.get("inference.yml"));
        assertThat(size, is(new int[]{640, 640}));
    }

    @Test
    public void testKeptAspectRatioRefused() throws IOException {
        JsonNode steps = yaml(PP_DOCLAYOUT_L.replace("keep_ratio: false", "keep_ratio: true"));
        assertThrows(
                GrobidException.class,
                () -> OnnxLayoutDetector.Model.checkPreprocessing(steps, Paths.get("inference.yml")));
    }

    @Test
    public void testMeanStdNormalisationRefused() throws IOException {
        JsonNode steps = yaml(PP_DOCLAYOUT_L.replace("mean: [0.0, 0.0, 0.0]", "mean: [0.485, 0.456, 0.406]"));
        assertThrows(
                GrobidException.class,
                () -> OnnxLayoutDetector.Model.checkPreprocessing(steps, Paths.get("inference.yml")));
    }

    @Test
    public void testUnknownStepRefused() throws IOException {
        JsonNode steps = yaml(PP_DOCLAYOUT_L + "\n- type: Pad");
        assertThrows(
                GrobidException.class,
                () -> OnnxLayoutDetector.Model.checkPreprocessing(steps, Paths.get("inference.yml")));
    }

    @Test
    public void testMissingOnnxModelExplainsTheConversion() throws IOException {
        Path dir = Files.createTempDirectory("layout-model");
        try {
            Files.writeString(dir.resolve(OnnxLayoutDetector.CONFIG_FILE), "label_list: [text]\n");
            GrobidException e = assertThrows(
                    GrobidException.class,
                    () -> OnnxLayoutDetector.Model.load(dir, 0, "cpu", null));
            assertThat(e.getMessage(), containsString("export_layout_model.py"));
        } finally {
            Files.deleteIfExists(dir.resolve(OnnxLayoutDetector.CONFIG_FILE));
            Files.deleteIfExists(dir);
        }
    }

    @Test
    public void testDefaultModelDirectoryIsInGrobidHome() {
        GrobidConfig.LayoutDetectionParameters parameters = new GrobidConfig.LayoutDetectionParameters();
        assertThat(
                OnnxLayoutDetector.modelDirectory(parameters),
                is(GrobidProperties.getGrobidHome().toPath().resolve("models").resolve("PP-DocLayout-L")));
    }

    @Test
    public void testAbsoluteModelDirectoryKept() {
        GrobidConfig.LayoutDetectionParameters parameters = new GrobidConfig.LayoutDetectionParameters();
        parameters.modelDir = "/models/layout";
        assertThat(OnnxLayoutDetector.modelDirectory(parameters), is(Paths.get("/models/layout")));
    }

    @Test
    public void testWorkersMustBePositive() {
        GrobidConfig.LayoutDetectionParameters parameters = new GrobidConfig.LayoutDetectionParameters();
        parameters.workers = 0;
        assertThrows(GrobidException.class, () -> new OnnxLayoutDetector(parameters));
    }
}
