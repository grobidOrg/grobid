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
package org.grobid.core.engines;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.notNullValue;
import static org.hamcrest.MatcherAssert.assertThat;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.GrobidModels;
import org.grobid.core.analyzers.GrobidAnalyzer;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.utilities.GrobidProperties;

/**
 * Pins the training format written for labelled affiliation sequences: which elements are opened
 * and closed around each field depends on the fields seen before, so the output is compared with
 * files under {@code src/test/resources/org/grobid/core/engines/golden/training} for whole
 * affiliations and for every sequence of two labels.
 *
 * <p>To rewrite the files after a deliberate change of the format, run this test with the
 * environment variable {@code GROBID_UPDATE_GOLDEN} set and review the diff.
 */
public class AffiliationAddressTrainingExtractionGoldenTest {

    private static final String GOLDEN_RESOURCES = "golden/training/";
    private static final String GOLDEN_SOURCES = "src/test/resources/org/grobid/core/engines/" + GOLDEN_RESOURCES;

    private static final List<String> LABELS = Arrays.asList(
            "<marker>",
            "<institution>",
            "<department>",
            "<laboratory>",
            "<addrLine>",
            "<postCode>",
            "<postBox>",
            "<region>",
            "<settlement>",
            "<country>",
            "<other>");

    private AffiliationAddressParser target;

    @BeforeClass
    public static void init() {
        GrobidProperties.getInstance();
    }

    @Before
    public void setUp() {
        target = new AffiliationAddressParser(GrobidModels.DUMMY);
    }

    @Test
    public void trainingExtraction_wholeAffiliations_shouldMatchGolden() throws Exception {
        StringBuilder actual = new StringBuilder();

        // every field once, in the usual order, with a line break in the middle
        actual.append(
                extract(
                        "1 I-<marker>",
                        "Department I-<department>",
                        "of <department>",
                        "Physics <department>",
                        ", I-<other>",
                        "Optics I-<laboratory>",
                        "Laboratory <laboratory>",
                        ", I-<other>",
                        "University I-<institution>",
                        "of <institution>",
                        "Somewhere <institution>",
                        ", I-<other>",
                        "LINESTART 12 I-<addrLine>",
                        "Main <addrLine>",
                        "Street <addrLine>",
                        ", I-<other>",
                        "PO I-<postBox>",
                        "Box <postBox>",
                        "34 <postBox>",
                        ", I-<other>",
                        "75005 I-<postCode>",
                        "Paris I-<settlement>",
                        ", I-<other>",
                        "Ile I-<region>",
                        "de <region>",
                        "France <region>",
                        ", I-<other>",
                        "France I-<country>"));

        // the address comes first, then two affiliations announced by their markers
        actual.append(
                extract(
                        "Tokyo I-<settlement>",
                        "Japan I-<country>",
                        "a I-<marker>",
                        "Riken I-<institution>",
                        "LINESTART Wako I-<settlement>",
                        "b I-<marker>",
                        "Institute I-<institution>",
                        "of <institution>",
                        "Science <institution>",
                        "LINESTART Group I-<laboratory>",
                        "Japan I-<country>"));

        // no marker, no punctuation, institutions and addresses alternating
        actual.append(
                extract(
                        "Inria I-<institution>",
                        "Paris I-<settlement>",
                        "CNRS I-<institution>",
                        "Lyon I-<settlement>",
                        "France I-<country>",
                        "and I-<other>",
                        "MIT I-<institution>"));

        // labels without the beginning prefix, and text that needs escaping
        actual.append(
                extract(
                        "AT <institution>",
                        "& <institution>",
                        "T <institution>",
                        "Labs <laboratory>",
                        "USA <country>"));

        assertGolden("affiliation-address-whole.txt", actual.toString());
    }

    @Test
    public void trainingExtraction_everySequenceOfTwoLabels_shouldMatchGolden() throws Exception {
        StringBuilder actual = new StringBuilder();
        for (String first : LABELS) {
            // a field alone, on one and on two tokens
            actual.append(extract("alpha I-" + first));
            actual.append(extract("alpha I-" + first, "beta " + first));
            for (String second : LABELS) {
                actual.append(extract("alpha I-" + first, "beta I-" + second));
                actual.append(extract("alpha I-" + first, "LINESTART beta I-" + second));
            }
        }
        assertGolden("affiliation-address-pairs.txt", actual.toString());
    }

    /**
     * Every sequence of three labels gives too much output for a file: the digest of the whole
     * output is compared instead. When it fails alone, the difference comes from the third field.
     */
    @Test
    public void trainingExtraction_everySequenceOfThreeLabels_shouldMatchDigest() throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        for (String first : LABELS) {
            for (String second : LABELS) {
                for (String third : LABELS) {
                    digest.update(
                            extract("alpha I-" + first, "beta I-" + second, "gamma I-" + third)
                                    .getBytes(StandardCharsets.UTF_8));
                    digest.update(
                            extract("alpha I-" + first, "beta " + second, "LINESTART gamma " + third)
                                    .getBytes(StandardCharsets.UTF_8));
                }
            }
        }
        StringBuilder hex = new StringBuilder();
        for (byte b : digest.digest()) {
            hex.append(String.format("%02x", b));
        }
        assertGolden("affiliation-address-triples.sha256", hex.toString() + "\n");
    }

    /**
     * Runs the training extraction on a labelled sequence given as "token label" or
     * "LINESTART token label" lines, and returns the lines followed by the output.
     */
    private String extract(String... lines) {
        List<String> tokens = new ArrayList<>();
        StringBuilder labelled = new StringBuilder();
        for (String line : lines) {
            String[] pieces = line.split(" ");
            boolean lineStart = pieces.length == 3;
            String token = pieces[pieces.length - 2];
            tokens.add(token);
            labelled.append(token)
                    .append('\t')
                    .append(lineStart ? "LINESTART" : "LINEIN")
                    .append('\t')
                    .append(pieces[pieces.length - 1])
                    .append('\n');
        }
        List<LayoutToken> tokenizations = GrobidAnalyzer.getInstance()
                .tokenizeWithLayoutToken(String.join(" ", tokens));
        String output = target.trainingExtraction(labelled.toString(), tokenizations).toString();
        return "# " + String.join(" | ", lines) + "\n" + output + "\n";
    }

    private static void assertGolden(String name, String actual) throws IOException {
        if (System.getenv("GROBID_UPDATE_GOLDEN") != null) {
            FileUtils.writeStringToFile(new File(GOLDEN_SOURCES + name), actual, StandardCharsets.UTF_8);
            return;
        }
        try (InputStream stream = AffiliationAddressTrainingExtractionGoldenTest.class
                .getResourceAsStream(GOLDEN_RESOURCES + name)) {
            assertThat("missing golden file " + GOLDEN_SOURCES + name, stream, notNullValue());
            assertThat(
                    "training output differs from " + GOLDEN_SOURCES + name,
                    actual,
                    is(IOUtils.toString(stream, StandardCharsets.UTF_8)));
        }
    }
}
