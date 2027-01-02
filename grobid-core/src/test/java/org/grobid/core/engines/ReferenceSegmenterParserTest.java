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
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.SortedSet;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.google.common.collect.SortedSetMultimap;
import com.google.common.collect.TreeMultimap;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import org.grobid.core.GrobidModels;
import org.grobid.core.document.Document;
import org.grobid.core.document.DocumentPiece;
import org.grobid.core.document.DocumentPointer;
import org.grobid.core.engines.citations.LabeledReferenceResult;
import org.grobid.core.engines.label.SegmentationLabels;
import org.grobid.core.factory.AbstractEngineFactory;
import org.grobid.core.layout.LayoutToken;

public class ReferenceSegmenterParserTest {
    @BeforeAll
    public static void setInitialContext() {
        AbstractEngineFactory.init();
    }

    @Test
    public void createTrainingData_shouldIgnoreEmptyLabeledLines() {
        Document doc = Document.createFromText("Alpha Beta");
        SortedSetMultimap<String, DocumentPiece> labeledBlocks = TreeMultimap.create();
        int lastTokenIndex = doc.getTokenizations().size() - 1;
        DocumentPiece references = new DocumentPiece(
                new DocumentPointer(doc, 0, 0),
                new DocumentPointer(doc, 0, lastTokenIndex));
        labeledBlocks.put(SegmentationLabels.REFERENCES.getLabel(), references);
        doc.setLabeledBlocks(labeledBlocks);

        Pair<String, String> result = new ReferenceSegmenterParser() {
            @Override
            public String label(String data) {
                StringBuilder output = new StringBuilder();
                String[] lines = data.split("\n");
                for (int i = 0; i < lines.length; i++) {
                    String line = lines[i].trim();
                    if (line.isEmpty()) {
                        output.append("\n");
                        continue;
                    }
                    String token = line.split("\\s+")[0];
                    output.append(token).append("\t<reference>\n");
                    if (i == 0) {
                        output.append("\n");
                    }
                }
                return output.toString();
            }
        }.createTrainingData(doc, "sample");

        assertThat(result, notNullValue());
        assertThat(result.getLeft(), notNullValue());
        assertThat(result.getRight(), notNullValue());
    }

    @Test
    public void extract_shouldDropTrailingLabelWithoutReferenceText() {
        Document doc = Document.createFromText("Alpha Beta 18");
        SortedSetMultimap<String, DocumentPiece> labeledBlocks = TreeMultimap.create();
        int lastTokenIndex = doc.getTokenizations().size() - 1;
        DocumentPiece references = new DocumentPiece(
                new DocumentPointer(doc, 0, 0),
                new DocumentPointer(doc, 0, lastTokenIndex));
        labeledBlocks.put(SegmentationLabels.REFERENCES.getLabel(), references);
        doc.setLabeledBlocks(labeledBlocks);
        SortedSet<DocumentPiece> referencesParts = doc.getDocumentPart(SegmentationLabels.REFERENCES);

        // the labeler tags the last token as a bare <label> not followed by any <reference> token
        List<LabeledReferenceResult> result = new ReferenceSegmenterParser() {
            @Override
            public String label(String data) {
                StringBuilder output = new StringBuilder();
                String[] lines = data.split("\n");
                int lastLine = lines.length - 1;
                while (lastLine > 0 && lines[lastLine].trim().isEmpty()) {
                    lastLine--;
                }
                for (int i = 0; i < lines.length; i++) {
                    String line = lines[i].trim();
                    if (line.isEmpty()) {
                        continue;
                    }
                    String token = line.split("\\s+")[0];
                    String label = i == 0 ? "I-<reference>" : (i == lastLine ? "I-<label>" : "<reference>");
                    output.append(token).append("\t").append(label).append("\n");
                }
                return output.toString();
            }
        }.extract(doc, referencesParts, false);

        assertThat(result, notNullValue());
        assertThat(result.size(), is(1));
        assertThat(result.get(0).getReferenceText(), is("Alpha Beta"));
        assertThat(result.get(0).getLabel(), nullValue());
    }

    @Test
    public void extract_footnotesRefs_shouldGiveTheFootnoteNumberToAllItsReferences() {
        // the second reference of the footnote starts a line, the third comes after a comment
        List<LabeledReferenceResult> result = extractFootnotesRefs(
                "#1 *Alpha 1990 ;\n*Beta 1991 ; -see -also\n*Gamma 1992 .\n#2 *Delta 1993 .");

        assertThat(labels(result), is(Arrays.asList("1", "1", "1", "2")));
    }

    @Test
    public void extract_footnotesRefs_shouldNotNumberTheBibliography() {
        List<LabeledReferenceResult> result = extractFootnotesRefs(
                "#1 *Alpha 1990 .\n#2 *Beta 1991 ; *Gamma 1992 .\n-Works -Cited\n*Alpha 1990\n*Beta 1991 a\nb *Gamma 1992");

        assertThat(labels(result), is(Arrays.asList("1", "2", "2", null, null, null)));
    }

    @Test
    public void extract_footnotesRefs_shouldNotNumberTheBibliographyAfterAFootnoteInterruptingIt() {
        List<LabeledReferenceResult> result = extractFootnotesRefs(
                "#1 *Alpha 1990 .\n-Bibliography\n*Alpha 1990\n#2 *Beta 1991 ; *Gamma 1992 .\n*Delta 1993\n*Epsilon 1994");

        assertThat(labels(result), is(Arrays.asList("1", null, "2", "2", null, null)));
    }

    @Test
    public void extract_footnotesRefs_shouldNotNumberTheBibliographyWithoutHeading() {
        List<LabeledReferenceResult> result = extractFootnotesRefs(
                "#1 *Alpha 1990 .\n#2 *Beta 1991 ; *Gamma 1992 .\n\n*Alpha 1990\n*Beta 1991 a\nb\n*Gamma 1992");

        assertThat(labels(result), is(Arrays.asList("1", "2", "2", null, null, null)));
    }

    @Test
    public void extract_footnotesRefs_shouldNotNumberTheBibliographyWithAnEntryCutInTheMiddleOfALine() {
        // no heading, and the footnote at the bottom of the page keeps its number
        List<LabeledReferenceResult> result = extractFootnotesRefs(
                "#1 *Alpha 1990 .\n\n*Alpha 1990\n*Beta 1991 ; *Gamma 1992\n\n#2 *Delta 1993 .");

        assertThat(labels(result), is(Arrays.asList("1", null, null, null, "2")));
    }

    @Test
    public void extract_footnotesRefs_shouldNotNumberTheBibliographyWithoutHeadingAfterAFootnoteInterruptingIt() {
        List<LabeledReferenceResult> result = extractFootnotesRefs(
                "#1 *Alpha 1990 .\n\n*Alpha 1990\n*Beta 1991\n\n#2 *Gamma 1992 .\n\n*Delta 1993\n*Epsilon 1994");

        assertThat(labels(result), is(Arrays.asList("1", null, null, "2", null, null)));
    }

    @Test
    public void extract_footnotesRefs_shouldNumberTheReferencesOfAFootnoteAfterFootnotesWithoutNumber() {
        // the numbers of two footnotes are not recognised, so they look like a bibliography
        List<LabeledReferenceResult> result = extractFootnotesRefs(
                "#1 *Alpha 1990 .\n\n*2Beta 1991 .\n*3Gamma 1992 .\n#4 *Delta 1993 ;\n*Epsilon 1994 .");

        assertThat(labels(result), is(Arrays.asList("1", null, null, "4", "4")));
    }

    @Test
    public void extract_footnotesRefs_shouldNumberTheReferencesOfAFootnoteAllStartingALine() {
        // same block as the footnote
        List<LabeledReferenceResult> result = extractFootnotesRefs(
                "#1 *Alpha 1990 ;\n*Beta 1991 ;\n*Gamma 1992 .");

        assertThat(labels(result), is(Arrays.asList("1", "1", "1")));
    }

    @Test
    public void extract_footnotesRefs_shouldNumberTheReferencesOfAFootnoteContinuedInAnotherBlock() {
        // the last reference does not start a line
        List<LabeledReferenceResult> result = extractFootnotesRefs(
                "#1 *Alpha 1990 ;\n\n*Beta 1991 ; *Gamma 1992 .");

        assertThat(labels(result), is(Arrays.asList("1", "1", "1")));
    }

    private static List<String> labels(List<LabeledReferenceResult> references) {
        return references.stream().map(LabeledReferenceResult::getLabel).collect(Collectors.toList());
    }

    /**
     * Segment a text with the flavor article/footnotes-refs, the labels being given by the first
     * character of its words: # for a footnote number, * for the start of a reference, - for a word
     * outside the references. The other words continue the reference. An empty line separates two
     * blocks.
     */
    private static List<LabeledReferenceResult> extractFootnotesRefs(String annotated) {
        List<String> labels = Arrays.stream(annotated.split("\\s+"))
                .map(
                        word -> word.startsWith("#")
                                ? "I-<label>"
                                : word.startsWith("*") ? "I-<reference>"
                                : word.startsWith("-") ? "<other>"
                                : "<reference>")
                .collect(Collectors.toList());
        Document doc = Document.createFromText(annotated.replaceAll("[#*-]", ""));
        int block = 0;
        String previous = "";
        for (LayoutToken token : doc.getTokenizations()) {
            if (token.getText().equals("\n") && previous.equals("\n")) {
                block++;
            }
            token.setBlockPtr(block);
            previous = token.getText();
        }
        SortedSetMultimap<String, DocumentPiece> labeledBlocks = TreeMultimap.create();
        labeledBlocks.put(
                SegmentationLabels.REFERENCES.getLabel(),
                new DocumentPiece(
                        new DocumentPointer(doc, 0, 0),
                        new DocumentPointer(doc, 0, doc.getTokenizations().size() - 1)));
        doc.setLabeledBlocks(labeledBlocks);

        return new ReferenceSegmenterParser(GrobidModels.Flavor.ARTICLE_FOOTNOTES_REFS) {
            @Override
            public String label(String data) {
                List<String> tokens = Arrays.stream(data.split("\n"))
                        .filter(StringUtils::isNotBlank)
                        .map(line -> line.trim().split("\\s+")[0])
                        .collect(Collectors.toList());
                assertThat(tokens.size(), is(labels.size()));
                return IntStream.range(0, tokens.size())
                        .mapToObj(i -> tokens.get(i) + "\t" + labels.get(i) + "\n")
                        .collect(Collectors.joining());
            }
        }.extract(doc, doc.getDocumentPart(SegmentationLabels.REFERENCES), false);
    }
}
