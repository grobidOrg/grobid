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
package org.grobid.core.lang;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.junit.Test;

import org.grobid.core.exceptions.GrobidException;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.core.utilities.LanguageUtilities;

public class LanguageTest {

    private static final String ENGLISH = "The results of this study show that the proposed method improves "
            + "the accuracy of the extraction of bibliographical references from scientific articles. "
            + "We evaluated the approach on a large collection of documents and compared it with "
            + "several existing tools that are commonly used by researchers and libraries.";
    private static final String FRENCH = "Les résultats de cette étude montrent que la méthode proposée améliore "
            + "la précision de l'extraction des références bibliographiques dans les articles scientifiques. "
            + "Nous avons évalué cette approche sur une grande collection de documents et nous l'avons "
            + "comparée avec plusieurs outils existants qui sont couramment utilisés par les chercheurs.";
    private static final String GERMAN = "Die Ergebnisse dieser Studie zeigen, dass die vorgeschlagene Methode "
            + "die Genauigkeit der Extraktion bibliographischer Referenzen aus wissenschaftlichen Artikeln "
            + "verbessert. Wir haben den Ansatz an einer großen Sammlung von Dokumenten evaluiert und mit "
            + "mehreren bestehenden Werkzeugen verglichen, die von Forschern häufig verwendet werden.";

    @Test
    public void testLanguageDetectionIsRepeatableForMixedLanguageText() {
        assertRepeatable("Ergebnisse und Diskussion of the results");
    }

    @Test
    public void testLanguageDetectionIsRepeatableForVeryShortText() {
        assertRepeatable("Data set");
    }

    @Test
    public void testLanguageDetectionIsRepeatableForLongEnglishParagraph() {
        assertRepeatable(ENGLISH);
    }

    @Test
    public void testClearParagraphsAreStillDetected() {
        LanguageUtilities detector = detector();
        assertEquals("en", detector.runLanguageId(ENGLISH).getLang());
        assertEquals("fr", detector.runLanguageId(FRENCH).getLang());
        assertEquals("de", detector.runLanguageId(GERMAN).getLang());
    }

    private static void assertRepeatable(String text) {
        LanguageUtilities detector = detector();
        Language first = detector.runLanguageId(text);
        assertNotNull(first);
        for (int i = 0; i < 50; i++) {
            Language result = detector.runLanguageId(text);
            assertNotNull(result);
            assertEquals(first.getLang(), result.getLang());
            assertEquals(first.getConf(), result.getConf(), 0.0);
        }
    }

    private static LanguageUtilities detector() {
        GrobidProperties.getInstance();
        return LanguageUtilities.getInstance();
    }

    @Test
    public void testLanguagesAvailableInLangdetect() {
        String[] langList = new String[]{
                "af",
                "ar",
                "bg",
                "bn",
                "cs",
                "da",
                "de",
                "el",
                "en",
                "es",
                "et",
                "fa",
                "fi",
                "fr",
                "gu",
                "he",
                "hi",
                "hr",
                "hu",
                "id",
                "it",
                "ja",
                "kn",
                "ko",
                "lt",
                "lv",
                "mk",
                "ml",
                "mr",
                "ne",
                "nl",
                "no",
                "pa",
                "pl",
                "pt",
                "ro",
                "ru",
                "sk",
                "sl",
                "so",
                "sq",
                "sv",
                "sw",
                "ta",
                "te", // codespell:ignore te
                "th",
                "tl",
                "tr",
                "uk",
                "ur",
                "vi",
                "zh-cn",
                "zh-tw"
        };

        // Should not throw an exception
        for (String lang : langList) {
            assertNotNull(new Language(lang, 1d));
        }
    }

    @Test(expected = GrobidException.class)
    public void testLanguagesWithInvalidLang_shouldThrowException() {
        new Language("baomiao", 1d);
    }

    @Test
    public void testLanguagesWithInvalidLang_2chars_shouldThrowException() {
        assertNotNull(new Language("bao", 1d));
    }

    @Test
    public void testLanguagesWithInvalidLang_3chars_shouldThrowException() {
        assertNotNull(new Language("aa", 1d));
    }

    @Test(expected = GrobidException.class)
    public void testLanguagesWithNullLang_shouldThrowException() {
        new Language(null, 1d);
    }

}
