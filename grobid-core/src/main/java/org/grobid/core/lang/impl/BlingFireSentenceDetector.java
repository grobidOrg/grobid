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
package org.grobid.core.lang.impl;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.github.lfoppiano.blingfire.BlingFire;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.grobid.core.exceptions.GrobidResourceException;
import org.grobid.core.lang.Language;
import org.grobid.core.lang.SentenceDetector;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.core.utilities.OffsetPosition;
import org.grobid.core.utilities.SentenceUtilities;

/**
 * Implementation of sentence segmentation via Microsoft BlingFire.
 *
 * BlingFire's sentence breaking rules are customised for scientific and technical text, with one compiled
 * model per language under {@code grobid-home/sentence-segmentation/blingfire/<lang>/sbd.bin}: English,
 * German and French. The customisation adds abbreviations frequent in scholarly and patent text (e.g. "Fig.",
 * "Vol.", "Proc.", "Natl.", plus German and French abbreviations in their models) and does not break after a
 * bullet or section number at the start of a paragraph. Text in another language is segmented with the
 * English model.
 *
 * Sentence positions come from BlingFire's native offsets rather than from searching the returned
 * sentence strings in the input: BlingFire normalises the sentence text (e.g. a line break inside a
 * sentence becomes a space), so the returned strings are not always substrings of the input.
 */
public class BlingFireSentenceDetector implements SentenceDetector {
    private static final Logger LOGGER = LoggerFactory.getLogger(BlingFireSentenceDetector.class);

    static final String MODEL_FILE_NAME = "sbd.bin";
    static final List<String> MODEL_LANGUAGES = List.of(Language.EN, Language.DE, Language.FR);
    static final String FALLBACK_LANGUAGE = Language.EN;

    /** Native model handle per language, the models stay loaded for the lifetime of the JVM. */
    private final Map<String, Long> models;

    public BlingFireSentenceDetector() {
        this(loadModels(
                new File(GrobidProperties.getGrobidHomePath(),
                        "sentence-segmentation" + File.separator + "blingfire")));
    }

    BlingFireSentenceDetector(Map<String, Long> models) {
        if (!models.containsKey(FALLBACK_LANGUAGE)) {
            throw new IllegalArgumentException("A BlingFire model for '" + FALLBACK_LANGUAGE + "' is required");
        }
        this.models = Collections.unmodifiableMap(new LinkedHashMap<>(models));
    }

    static Map<String, Long> loadModels(File modelDirectory) {
        Map<String, Long> models = new LinkedHashMap<>();
        for (String lang : MODEL_LANGUAGES) {
            File modelFile = new File(modelDirectory, lang + File.separator + MODEL_FILE_NAME);
            // the native loader does not report a missing or unreadable file in a recoverable way
            if (!modelFile.isFile() || !modelFile.canRead()) {
                throw new GrobidResourceException(
                        "Cannot read the BlingFire sentence segmentation model " + modelFile.getAbsolutePath());
            }
            long handle = BlingFire.loadModel(modelFile.getAbsolutePath());
            if (handle == 0L) {
                throw new GrobidResourceException(
                        "Cannot load the BlingFire sentence segmentation model " + modelFile.getAbsolutePath());
            }
            LOGGER.info("Loaded BlingFire sentence segmentation model for '{}' from {}", lang, modelFile);
            models.put(lang, handle);
        }
        return models;
    }

    long modelFor(Language lang) {
        Long model = lang == null || lang.getLang() == null ? null : models.get(lang.getLang());
        return model != null ? model : models.get(FALLBACK_LANGUAGE);
    }

    @Override
    public List<OffsetPosition> detect(String text) {
        return detect(text, new Language(Language.EN));
    }

    @Override
    public List<OffsetPosition> detect(String text, Language lang) {
        if (text == null || text.isEmpty()) {
            return new ArrayList<>();
        }

        List<BlingFire.TokenWithOffset> sentences = BlingFire.textToSentencesWithOffsets(text, modelFor(lang));
        if (sentences.isEmpty()) {
            return new ArrayList<>();
        }

        // BlingFire offsets are UTF-8 byte offsets, the end offset being the last byte of the sentence
        int[] byteToChar = utf8ByteToCharIndex(text);
        List<OffsetPosition> result = new ArrayList<>();
        for (BlingFire.TokenWithOffset sentence : sentences) {
            int startByte = sentence.getStartOffset();
            int lastByte = sentence.getEndOffset();
            if (startByte < 0 || lastByte < startByte || lastByte >= byteToChar.length) {
                throw new IllegalStateException("BlingFire returned an invalid sentence offset ["
                        + startByte
                        + ", "
                        + lastByte
                        + "] for a text of "
                        + byteToChar.length
                        + " UTF-8 bytes");
            }
            int start = byteToChar[startByte];
            int lastChar = byteToChar[lastByte];
            int end = lastChar + Character.charCount(text.codePointAt(lastChar));
            result.add(new OffsetPosition(start, end));
        }

        // drop any empty/whitespace-only span and trim residual whitespace, consistent with the other segmenters
        return SentenceUtilities.trimAndFilterSentenceOffsets(text, result);
    }

    /**
     * Map each byte of the UTF-8 encoding of the text, as produced by {@code String.getBytes(UTF_8)}, to the
     * UTF-16 index of the character it belongs to. A lone surrogate is encoded by the JDK as a single
     * replacement byte.
     */
    static int[] utf8ByteToCharIndex(String text) {
        int byteLength = text.getBytes(StandardCharsets.UTF_8).length;
        int[] byteToChar = new int[byteLength];
        int b = 0;
        int i = 0;
        while (i < text.length()) {
            int cp = text.codePointAt(i);
            int charCount = Character.charCount(cp);
            int nBytes;
            if (cp < 0x80 || (cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE)) {
                nBytes = 1;
            } else if (cp < 0x800) {
                nBytes = 2;
            } else if (cp < 0x10000) {
                nBytes = 3;
            } else {
                nBytes = 4;
            }
            for (int k = 0; k < nBytes; k++) {
                byteToChar[b++] = i;
            }
            i += charCount;
        }
        return byteToChar;
    }
}
