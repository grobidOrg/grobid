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

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import org.grobid.core.exceptions.GrobidResourceException;
import org.grobid.core.lang.Language;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.core.utilities.OffsetPosition;

/**
 * Requires the BlingFire models under grobid-home, so {@link GrobidProperties} is initialised first.
 */
public class BlingFireSentenceDetectorTest {

    private static BlingFireSentenceDetector detector;

    @BeforeAll
    public static void setUp() {
        GrobidProperties.getInstance();
        detector = new BlingFireSentenceDetector();
    }

    private static List<String> sentences(List<OffsetPosition> spans, String text) {
        return spans.stream().map(p -> text.substring(p.start, p.end)).toList();
    }

    @Test
    public void testDetect_bulletAtParagraphStart_notSplit() {
        // the built-in BlingFire model returns "1." as a sentence of its own
        String text = "1. Introduction The method is new. Results follow.";
        assertThat(
                sentences(detector.detect(text), text),
                contains("1. Introduction The method is new.", "Results follow."));
    }

    @Test
    public void testDetect_scientificAbbreviations_notSplit() {
        // the built-in BlingFire model splits after "Pharmacol."
        String text = "Published in J. Clin. Pharmacol. Ther. 12 (2003). It works.";
        assertThat(
                sentences(detector.detect(text), text),
                contains("Published in J. Clin. Pharmacol. Ther. 12 (2003).", "It works."));
    }

    @Test
    public void testDetect_commonWordsBeforePeriod_split() {
        // "long" and "lab" are ordinary words that often end a sentence, not abbreviations
        String text = "The conidia are 20 μm long. Phialides are hyaline. It was done in the lab. Results follow.";
        assertThat(
                sentences(detector.detect(text), text),
                contains(
                        "The conidia are 20 μm long.",
                        "Phialides are hyaline.",
                        "It was done in the lab.",
                        "Results follow."));
    }

    @Test
    public void testDetect_germanAbbreviations_germanModel() {
        // "bzw." and "usw." are abbreviations only for the German model
        String text = "Das ist u.a. Wasser bzw. Eis usw. Ende.";
        assertThat(sentences(detector.detect(text, new Language(Language.DE)), text), contains(text));
        assertThat(
                sentences(detector.detect(text, new Language(Language.EN)), text),
                contains("Das ist u.a. Wasser bzw.", "Eis usw.", "Ende."));
    }

    @Test
    public void testModelFor_languageWithoutModel_usesEnglishModel() {
        long en = detector.modelFor(new Language(Language.EN));
        assertThat(detector.modelFor(new Language(Language.ES)), is(en));
        assertThat(detector.modelFor(null), is(en));
        assertThat(detector.modelFor(new Language(Language.DE)), is(not(en)));
        assertThat(detector.modelFor(new Language(Language.FR)), is(not(en)));
    }

    @Test
    public void testLoadModels_missingModel_fails(@TempDir Path dir) throws Exception {
        Files.createDirectories(dir.resolve(Language.EN));
        Files.copy(
                new File(GrobidProperties.getGrobidHomePath(), "sentence-segmentation/blingfire/en/sbd.bin").toPath(),
                dir.resolve(Language.EN).resolve(BlingFireSentenceDetector.MODEL_FILE_NAME));

        GrobidResourceException e = assertThrows(
                GrobidResourceException.class,
                () -> BlingFireSentenceDetector.loadModels(dir.toFile()));
        assertThat(e.getMessage(), containsString(Language.DE));
    }

    @Test
    public void testConstructor_withoutEnglishModel_fails() {
        assertThrows(IllegalArgumentException.class, () -> new BlingFireSentenceDetector(Map.of(Language.DE, 1L)));
    }

    @Test
    public void testDetect_singleSentence() {
        String text = "This is a single sentence.";
        List<OffsetPosition> result = detector.detect(text);

        assertThat(result, hasSize(1));
        assertThat(result.get(0).start, is(0));
        assertThat(result.get(0).end, is(text.length()));
    }

    @Test
    public void testDetect_multipleSentences() {
        String text = "First sentence. Second sentence. Third sentence.";
        List<OffsetPosition> result = detector.detect(text);

        assertThat(result, hasSize(3));
        assertThat(text.substring(result.get(0).start, result.get(0).end), is("First sentence."));
        assertThat(text.substring(result.get(1).start, result.get(1).end), is("Second sentence."));
        assertThat(text.substring(result.get(2).start, result.get(2).end), is("Third sentence."));
    }

    @Test
    public void testDetect_emptyText() {
        List<OffsetPosition> result = detector.detect("");
        assertThat(result, is(empty()));
    }

    @Test
    public void testDetect_nullText() {
        List<OffsetPosition> result = detector.detect(null);
        assertThat(result, is(empty()));
    }

    @Test
    public void testDetect_sentenceWithAbbreviations() {
        String text = "Dr. Smith went to Washington. He arrived at 3 p.m. yesterday.";
        List<OffsetPosition> result = detector.detect(text);

        // BlingFire should handle abbreviations, expecting 2 sentences
        assertThat(result, hasSize(2));
    }

    @Test
    public void testDetect_noTrailingWhitespaceOrEmptySpans() {
        // every returned span must be non-empty and have no surrounding whitespace, even with multiple spaces
        // between sentences
        String text = "First sentence.   Second sentence.    Third one here.";
        List<OffsetPosition> result = detector.detect(text);

        assertThat(result, is(not(empty())));
        for (OffsetPosition span : result) {
            String s = text.substring(span.start, span.end);
            assertThat(s.isEmpty(), is(false));
            assertThat(s, is(s.strip()));
        }
    }

    @Test
    public void testDetect_lineBreakInsideSentence_offsetsMatchInput() {
        // BlingFire turns a line break inside a sentence into a space in the sentence string it returns, so
        // that string is not a substring of the input; the offsets must still cover the original text (a
        // string search used to misplace such a sentence and cut its last character)
        String text = "We start here. The results are shown in Fig 2 ,\n\n\nwhere a clear trend appears. "
                + "This is the third sentence.";
        List<OffsetPosition> result = detector.detect(text);

        assertThat(result, hasSize(3));
        assertThat(text.substring(result.get(0).start, result.get(0).end), is("We start here."));
        assertThat(
                text.substring(result.get(1).start, result.get(1).end),
                is("The results are shown in Fig 2 ,\n\n\nwhere a clear trend appears."));
        assertThat(text.substring(result.get(2).start, result.get(2).end), is("This is the third sentence."));
    }

    @Test
    public void testDetect_multiByteCharacters_offsetsInUtf16() {
        // BlingFire works on UTF-8 bytes: offsets after accented letters, Greek letters and a supplementary
        // character (two UTF-16 chars) must be converted back to Java string indices
        String text = "Caf\u00e9 \u03b1-\u03b2 test \uD83D\uDE00 here. Second sentence follows.";
        List<OffsetPosition> result = detector.detect(text);

        assertThat(result, hasSize(2));
        assertThat(
                text.substring(result.get(0).start, result.get(0).end),
                is("Caf\u00e9 \u03b1-\u03b2 test \uD83D\uDE00 here."));
        assertThat(text.substring(result.get(1).start, result.get(1).end), is("Second sentence follows."));
    }

    @Test
    public void testUtf8ByteToCharIndex() {
        // a (1 byte), e acute (2 bytes), alpha (2 bytes), CJK (3 bytes), emoji (4 bytes, 2 chars), lone surrogate (1 byte)
        String text = "a\u00e9\u03b1\u4e2d\uD83D\uDE00\uD800b";
        int[] map = BlingFireSentenceDetector.utf8ByteToCharIndex(text);

        assertThat(map.length, is(text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length));
        int[] expected = {0, 1, 1, 2, 2, 3, 3, 3, 4, 4, 4, 4, 6, 7};
        assertThat(map, is(expected));
    }

    @Test
    public void testDetect_longScientificText_noOutOfBounds() {
        String text = "Lung cancer is the most common cause of cancer--related death worldwide, "
                +
                "estimated to be responsible for nearly one in five cancer--related deaths (1). "
                +
                "Epigenetic changes have been implicated during the early stages of carcinogenesis and clonal expansion (2,3) "
                +
                "and several DNA methylation changes have been recently identified in relation to lung cancer risk (4--6). "
                +
                "Interestingly, many of these identified methylation changes have also been associated with smoking, "
                +
                "the most well--established risk factor for lung cancer. Therefore, DNA methylation may serve as a mediator "
                +
                "of the influence of smoking on lung cancer, as previously reported (4); as an independent risk factor; "
                +
                "or alternatively as a non--causal biomarker. Given the plasticity of epigenetic markers in response to "
                +
                "modifiable exposures, any DNA methylation changes that are causally linked to lung cancer are potentially "
                +
                "appealing targets for intervention (7,8). However, these epigenetic markers are sensitive to reverse causation, "
                +
                "being affected by cancer processes (8), and are also prone to confounding, for example by socio--economic and "
                +
                "lifestyle factors (9,10). Epigenome--wide association studies (EWAS) for lung cancer have recently been conducted, "
                +
                "with genome--wide DNA methylation measured using the Illumina Infinium\u00ae Human Methylation 450 BeadChip on DNA "
                +
                "extracted from pre--diagnostic, peripheral blood samples (4,5). The prospective design of these studies minimizes "
                +
                "the potential impact of reverse causation, although it is possible that latent cancer undiagnosed at the time of "
                +
                "blood draw impacted peripheral methylation changes in these individuals. One site that has been identified is "
                +
                "cg05575921, within the aryl hydrocarbon receptor (AHRR) gene, which has been consistently replicated in relation "
                +
                "to both smoking (11) and lung cancer (4,5,12). Functional evidence suggests that this region could be causally "
                +
                "involved in lung cancer (13). However, the observed association between methylation and lung cancer might simply "
                +
                "reflect separate effects of smoking on lung cancer and DNA methylation, i.e. the association may be a result of "
                +
                "confounding (14), including residual confounding after adjustment for self--reported smoking behaviour (15,16). "
                +
                "One alternative approach to assess whether an association between exposure and disease reflects causation is the "
                +
                "use of Mendelian randomization (MR) (17,18). MR uses genetic variants robustly associated with modifiable factors "
                +
                "as instruments to infer causality between the modifiable factor and disease outcome, overcoming most of unmeasured "
                +
                "or residual confounding and reverse causation. MR may be adapted to the setting of DNA methylation (19--21) with "
                +
                "the use of methylation quantitative trait loci (mQTLs), which are genetic variants that strongly correlate with "
                +
                "the methylation state of nearby CpG sites (22). The degree of association of these mQTLs with lung cancer may be "
                +
                "used to shed light upon the potential causal role of DNA methylation on lung cancer incidence. In this study, we "
                +
                "performed a meta--analysis of four lung cancer EWAS nested within prospective cohorts to identify CpG sites at "
                +
                "which differential methylation is associated with lung cancer risk and applied Mendelian randomization to investigate "
                +
                "whether the observed DNA methylation changes are causally linked to lung cancer.";

        List<OffsetPosition> result = detector.detect(text);

        assertThat(result, is(not(empty())));
        // Verify no offset exceeds text length
        for (OffsetPosition pos : result) {
            assertThat(pos.start, greaterThanOrEqualTo(0));
            assertThat(pos.end, lessThanOrEqualTo(text.length()));
        }
        // Verify we can safely substring every sentence
        for (OffsetPosition pos : result) {
            String sentence = text.substring(pos.start, pos.end);
            assertThat(sentence.isEmpty(), is(false));
        }
    }
}
