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
package org.grobid.trainer.sax;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.Assert.assertThat;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;

import org.junit.Before;
import org.junit.Test;

import org.grobid.core.engines.CitationParser;
import org.grobid.core.layout.LayoutToken;

public class TEICitationSaxParserTest {

    TEICitationSaxParser target;
    SAXParserFactory spf;

    @Before
    public void setUp() throws Exception {
        spf = SAXParserFactory.newInstance();
        target = new TEICitationSaxParser();
    }

    @Test
    public void testCitation() throws Exception {
        InputStream is = this.getClass().getResourceAsStream("/31-1708.04410.training.references.tei.xml");

        final SAXParser p = spf.newSAXParser();
        p.parse(is, target);

        assertThat(target.getLabeledResult(), hasSize(25));
        assertThat(target.getLabeledResult().get(0), hasSize(49));
        assertThat(target.getLabeledResult().get(0).get(0).toString(), is("I-<author>"));
        assertThat(target.getTokensResult().get(0).get(0).toString(), is("H"));
        assertThat(target.getLabeledResult().get(0).get(1).toString(), is("<author>"));
        assertThat(target.getTokensResult().get(0).get(1).toString(), is("."));

    }

    private static final String CITATION_TEI = "<TEI><text><back><listBibl><bibl>"
            + "<author>Doe A</author>. "
            + "<title level=\"a\">A study of GEANT4 in 3D</title>. "
            + "<title level=\"j\">J Invent Res</title>. "
            + "<date>2011a</date>;"
            + "<biblScope unit=\"volume\">12</biblScope>:"
            + "<biblScope unit=\"page\">S40-S56</biblScope>."
            + "</bibl></listBibl></back></text></TEI>";

    private void parse(String xml) throws Exception {
        spf.newSAXParser().parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), target);
    }

    private static boolean isWord(LayoutToken token) {
        return !token.getText().trim().isEmpty();
    }

    @Test
    public void testLetterPrefixedPageIsSplitAndKeptInsidePages() throws Exception {
        parse(CITATION_TEI);

        List<LayoutToken> tokens = target.getTokensResult().get(0);
        List<String> labels = target.getLabeledResult().get(0);
        List<String> pages = new ArrayList<>();
        List<String> pageLabels = new ArrayList<>();
        for (int i = 0; i < tokens.size(); i++) {
            if (labels.get(i) != null && labels.get(i).endsWith("<pages>")) {
                pages.add(tokens.get(i).getText());
                pageLabels.add(labels.get(i));
            }
        }

        assertThat(pages, is(List.of("S", "40", "-", "S", "56")));
        assertThat(pageLabels, is(List.of("I-<pages>", "<pages>", "<pages>", "<pages>", "<pages>")));
    }

    @Test
    public void testTrainingTokensMatchCitationParserTokens() throws Exception {
        parse(CITATION_TEI);

        List<LayoutToken> tokens = target.getTokensResult().get(0);
        String text = tokens.stream().map(LayoutToken::getText).collect(Collectors.joining());
        List<String> trainingTokens = tokens.stream()
                .filter(TEICitationSaxParserTest::isWord)
                .map(LayoutToken::getText)
                .collect(Collectors.toList());
        List<String> inferenceTokens = CitationParser.tokenizeForModel(text)
                .stream()
                .filter(TEICitationSaxParserTest::isWord)
                .map(LayoutToken::getText)
                .collect(Collectors.toList());

        assertThat(trainingTokens, is(inferenceTokens));
    }
}
