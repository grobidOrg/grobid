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
package org.grobid.core.document;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThat;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import nu.xom.Element;
import nu.xom.Node;
import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.analyzers.GrobidAnalyzer;
import org.grobid.core.data.BiblioItem;
import org.grobid.core.data.Equation;
import org.grobid.core.data.Figure;
import org.grobid.core.data.Funder;
import org.grobid.core.data.Funding;
import org.grobid.core.data.Note;
import org.grobid.core.data.Table;
import org.grobid.core.document.TEIFormatter.SectionLevelInfo;
import org.grobid.core.document.xml.XmlBuilderUtils;
import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.engines.label.TaggingLabels;
import org.grobid.core.lang.SentenceDetectorFactory;
import org.grobid.core.lang.impl.BlingFireSentenceDetectorFactory;
import org.grobid.core.lang.impl.OpenNLPSentenceDetectorFactory;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.tokenization.LabeledTokensContainer;
import org.grobid.core.tokenization.TaggingTokenCluster;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.core.utilities.GrobidTestUtils;
import org.grobid.core.utilities.LayoutTokensUtil;
import org.grobid.core.utilities.SentenceUtilities;

public class TEIFormatterTest {

    @BeforeClass
    public static void setInitialContext() throws Exception {
        GrobidProperties.getInstance();
    }

    @Test
    public void testFundingIdsAreRepeatableAndMatchFunderReferences() {
        List<String> firstIds = renderFundingIds(newFundings());
        assertNotEquals(firstIds.get(0), firstIds.get(1));
        assertEquals(firstIds, renderFundingIds(newFundings()));
    }

    private List<Funding> newFundings() {
        Funder funder = new Funder();
        funder.setFullName("Research Foundation");
        List<Funding> fundings = List.of(new Funding(), new Funding());
        for (Funding funding : fundings) {
            funding.setFunder(funder);
            funding.setGrantNumber("123");
        }
        return fundings;
    }

    private List<String> renderFundingIds(List<Funding> fundings) {
        TEIFormatter formatter = new TEIFormatter(new Document(), null);
        String header = formatter.toTEIHeader(
                null,
                null,
                null,
                null,
                fundings,
                GrobidAnalysisConfig.defaultInstance()).toString();
        Pattern id = Pattern.compile("xml:id=\"([^\"]+)\"");
        String organizations = fundings.stream().map(Funding::toTEI).collect(Collectors.joining());
        List<String> ids = id.matcher(organizations)
                .results()
                .map(match -> match.group(1))
                .toList();
        assertEquals(fundings.size(), ids.size());
        assertTrue(header.contains("<funder ref=\"#" + String.join(" #", ids) + "\">"));
        return ids;
    }

    @Test
    public void testMakeFootNote() throws Exception {

        String text = "1 This is a footnote";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text);

        List<Note> footnotes = new TEIFormatter(null, null).makeNotes(tokens, text, Note.NoteType.FOOT, 0);
        assertThat(footnotes.size(), is(1));

        Note footnote = footnotes.get(0);

        assertThat(footnote.getText(), is("This is a footnote"));
        assertThat(LayoutTokensUtil.toText(footnote.getTokens()), is("This is a footnote"));
        assertThat(footnote.getLabel(), is("1"));
    }

    @Test
    public void testMakeNotes() throws Exception {
        String text = "198 U.S. Const. art. I,  § §9 & 10. \n199 To be sure, there are revisionist arguments that the Ex Post Facto clause itself extends to retroactive civil laws too. See Eastern Enterprises v. Apfel, 524 U.S. 498, 538-39 (1998) (Thomas, J., concurring). And as with bills of attainder, in the wake of the Civil War the Supreme Court held that Ironclad  Oath requirements were ex post facto laws as well. Cummings, 71 U.S. at 326-332; Garland, 71 U.S.  at 377-368. But as discussed in the text, even these principles do not ensnare Section Three going  forward, on a non-ex-post-facto basis \n200 3 U.S. at 378-80 (arguments of counsel). \n201 Id. \n202 Id. at 382. See Baude & Sachs, Eleventh Amendment, supra note 9, at 626-627.   Electronic copy available at: https://ssrn.com/abstract=4532751";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text);
        text = text.replace("\n", " ");
        tokens.stream().forEach(t -> t.setOffset(t.getOffset() + 403));
        List<Note> footnotes = new TEIFormatter(null, null)
                .makeNotes(tokens, text, Note.NoteType.FOOT, 37);

        assertThat(footnotes, hasSize(5));
        assertThat(footnotes.get(0).getLabel(), is("198"));
        assertThat(footnotes.get(0).getTokens(), hasSize(greaterThan(0)));
        assertThat(footnotes.get(1).getLabel(), is("199"));
        assertThat(footnotes.get(1).getTokens(), hasSize(greaterThan(0)));
        assertThat(footnotes.get(2).getLabel(), is("200"));
        assertThat(footnotes.get(2).getTokens(), hasSize(greaterThan(0)));
        assertThat(footnotes.get(3).getLabel(), is("201"));
        assertThat(footnotes.get(3).getText(), is("Id. "));
        assertThat(footnotes.get(3).getTokens(), hasSize(greaterThan(0)));
        assertThat(footnotes.get(4).getLabel(), is("202"));
        assertThat(footnotes.get(4).getTokens(), hasSize(greaterThan(0)));
    }

    @Test
    public void testGenerateURLRef() throws Exception {
        String input = "http:// github.com/ lfoppiano/ grobid-bla";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        Element node = new TEIFormatter(null, null)
                .generateURLRef("http:// github.com/ lfoppiano/ grobid-bla", tokens, false);

        assertThat(
                node.toXML(),
                is(
                        "<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"url\" target=\"http://github.com/lfoppiano/grobid-bla\">http:// github.com/ lfoppiano/ grobid-bla</ref>"));
    }

    @Test
    public void testMarkReferencesFigureTEI() throws Exception {
        String input = "3C and 3D";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        List<LayoutToken> tokensWithOffset = tokens.stream()
                .peek(t -> t.setOffset(t.getOffset() + 51393))
                .collect(Collectors.toList());

        Figure f1 = new Figure();
        f1.setLabel(new StringBuilder("1"));
        Figure f2 = new Figure();
        f2.setLabel(new StringBuilder("2"));
        Figure f3 = new Figure();
        f3.setLabel(new StringBuilder(""));

        List<Figure> figures = List.of(f1, f2, f3);

        List<Node> nodes = new TEIFormatter(null, null)
                .markReferencesFigureTEI(
                        input,
                        tokensWithOffset,
                        figures,
                        false);

        assertThat(nodes, hasSize(4));
        assertThat(
                ((Element) nodes.get(0)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"figure\">3C</ref>"));
        assertThat(nodes.get(1).toXML(), is(" and"));
        assertThat(nodes.get(2).toXML(), is(" "));
        assertThat(
                ((Element) nodes.get(3)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"figure\">3D</ref>"));
    }

    @Test
    public void testMarkReferencesFigureTEI_truncatedRef_andSeparator_referenceAtBeginning() throws Exception {
        String input = "3D and";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        List<LayoutToken> tokensWithOffset = tokens.stream()
                .peek(t -> t.setOffset(t.getOffset() + 51393))
                .collect(Collectors.toList());

        Figure f1 = new Figure();
        f1.setLabel(new StringBuilder("1"));
        Figure f2 = new Figure();
        f2.setLabel(new StringBuilder("2"));
        Figure f3 = new Figure();
        f3.setLabel(new StringBuilder(""));

        List<Figure> figures = List.of(f1, f2, f3);

        List<Node> nodes = new TEIFormatter(null, null)
                .markReferencesFigureTEI(
                        input,
                        tokensWithOffset,
                        figures,
                        false);

        assertThat(nodes, hasSize(2));
        assertThat(
                ((Element) nodes.get(0)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"figure\">3D</ref>"));
        assertThat(nodes.get(1).toXML(), is(" and"));
    }

    @Test
    public void testMarkReferencesFigureTEI_truncatedRef_referenceAtTheEnd() throws Exception {
        String input = "and 3D";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        List<LayoutToken> tokensWithOffset = tokens.stream()
                .peek(t -> t.setOffset(t.getOffset() + 51393))
                .collect(Collectors.toList());

        Figure f1 = new Figure();
        f1.setLabel(new StringBuilder("1"));
        Figure f2 = new Figure();
        f2.setLabel(new StringBuilder("2"));
        Figure f3 = new Figure();
        f3.setLabel(new StringBuilder(""));

        List<Figure> figures = List.of(f1, f2, f3);

        List<Node> nodes = new TEIFormatter(null, null)
                .markReferencesFigureTEI(
                        input,
                        tokensWithOffset,
                        figures,
                        false);

        assertThat(nodes, hasSize(3));
        assertThat(nodes.get(0).toXML(), is("and"));
        assertThat(nodes.get(1).toXML(), is(" "));
        assertThat(
                ((Element) nodes.get(2)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"figure\">3D</ref>"));
    }

    @Test
    public void testMarkReferencesFigureTEI_truncatedRef_referenceAtBeginning() throws Exception {
        String input = "5, & ";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        List<LayoutToken> tokensWithOffset = tokens.stream()
                .peek(t -> t.setOffset(t.getOffset() + 51393))
                .collect(Collectors.toList());

        Figure f1 = new Figure();
        f1.setLabel(new StringBuilder("1"));
        Figure f2 = new Figure();
        f2.setLabel(new StringBuilder("2"));
        Figure f3 = new Figure();
        f3.setLabel(new StringBuilder(""));

        List<Figure> figures = List.of(f1, f2, f3);

        List<Node> nodes = new TEIFormatter(null, null)
                .markReferencesFigureTEI(input, tokensWithOffset, figures, false);

        assertThat(nodes, hasSize(6));
        assertThat(
                ((Element) nodes.get(0)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"figure\">5</ref>"));
        assertThat(nodes.get(1).toXML(), is(","));
        assertThat(nodes.get(2).toXML(), is(" "));
        assertThat(nodes.get(3).toXML(), is("&amp;"));
        assertThat(nodes.get(4).toXML(), is(""));
        assertThat(nodes.get(5).toXML(), is(" "));
    }

    @Test
    public void testMarkReferencesFigureTEI_truncatedRefWithComma_referenceAtTheEnd() throws Exception {
        String input = ", 3D";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        List<LayoutToken> tokensWithOffset = tokens.stream()
                .peek(t -> t.setOffset(t.getOffset() + 51393))
                .collect(Collectors.toList());

        Figure f1 = new Figure();
        f1.setLabel(new StringBuilder("1"));
        Figure f2 = new Figure();
        f2.setLabel(new StringBuilder("2"));
        Figure f3 = new Figure();
        f3.setLabel(new StringBuilder(""));

        List<Figure> figures = List.of(f1, f2, f3);

        List<Node> nodes = new TEIFormatter(null, null)
                .markReferencesFigureTEI(input, tokensWithOffset, figures, false);

        assertThat(nodes, hasSize(3));
        assertThat(nodes.get(0).toXML(), is(","));
        assertThat(nodes.get(1).toXML(), is(" "));
        assertThat(
                ((Element) nodes.get(2)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"figure\">3D</ref>"));
    }

    @Test
    public void testMarkReferencesFigureTEI_truncatedRefWithComma_referenceAtBeginning() throws Exception {
        String input = "5, ";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        List<LayoutToken> tokensWithOffset = tokens.stream()
                .peek(t -> t.setOffset(t.getOffset() + 51393))
                .collect(Collectors.toList());

        Figure f1 = new Figure();
        f1.setLabel(new StringBuilder("1"));
        Figure f2 = new Figure();
        f2.setLabel(new StringBuilder("2"));
        Figure f3 = new Figure();
        f3.setLabel(new StringBuilder(""));

        List<Figure> figures = List.of(f1, f2, f3);

        List<Node> nodes = new TEIFormatter(null, null)
                .markReferencesFigureTEI(input, tokensWithOffset, figures, false);

        assertThat(nodes, hasSize(4));
        assertThat(
                ((Element) nodes.get(0)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"figure\">5</ref>"));
        assertThat(nodes.get(1).toXML(), is(","));
        assertThat(nodes.get(2).toXML(), is(""));
        assertThat(nodes.get(3).toXML(), is(" "));
    }

    @Test
    public void testMarkReferencesTableTEI() throws Exception {
        String input = "3C and 3D";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        List<LayoutToken> tokensWithOffset = tokens.stream()
                .peek(t -> t.setOffset(t.getOffset() + 51393))
                .collect(Collectors.toList());

        Table t1 = new Table();
        t1.setLabel(new StringBuilder("1"));
        Table t2 = new Table();
        t2.setLabel(new StringBuilder("2"));
        Table t3 = new Table();
        t3.setLabel(new StringBuilder(""));

        List<Table> tables = List.of(t1, t2, t3);

        List<Node> nodes = new TEIFormatter(null, null)
                .markReferencesTableTEI(
                        input,
                        tokensWithOffset,
                        tables,
                        false);
        assertThat(nodes, hasSize(4));
        assertThat(
                ((Element) nodes.get(0)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"table\">3C</ref>"));
        assertThat(nodes.get(1).toXML(), is(" and"));
        assertThat(nodes.get(2).toXML(), is(" "));
        assertThat(
                ((Element) nodes.get(3)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"table\">3D</ref>"));
    }

    @Test
    public void testMarkReferencesTableTEI_truncatedRef_referenceAtTheEnd() throws Exception {
        String input = "and 3D";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        List<LayoutToken> tokensWithOffset = tokens.stream()
                .peek(t -> t.setOffset(t.getOffset() + 51393))
                .collect(Collectors.toList());

        Table t1 = new Table();
        t1.setLabel(new StringBuilder("1"));
        Table t2 = new Table();
        t2.setLabel(new StringBuilder("2"));
        Table t3 = new Table();
        t3.setLabel(new StringBuilder(""));

        List<Table> tables = List.of(t1, t2, t3);

        List<Node> nodes = new TEIFormatter(null, null)
                .markReferencesTableTEI(
                        input,
                        tokensWithOffset,
                        tables,
                        false);
        assertThat(nodes, hasSize(3));
        assertThat(nodes.get(0).toXML(), is("and"));
        assertThat(nodes.get(1).toXML(), is(" "));
        assertThat(
                ((Element) nodes.get(2)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"table\">3D</ref>"));
    }

    @Test
    public void testMarkReferencesTableTEI_truncatedRef_referenceAtBeginning() throws Exception {
        String input = "5, & ";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        List<LayoutToken> tokensWithOffset = tokens.stream()
                .peek(t -> t.setOffset(t.getOffset() + 51393))
                .collect(Collectors.toList());

        Table t1 = new Table();
        t1.setLabel(new StringBuilder("1"));
        Table t2 = new Table();
        t2.setLabel(new StringBuilder("2"));
        Table t3 = new Table();
        t3.setLabel(new StringBuilder(""));

        List<Table> tables = List.of(t1, t2, t3);

        List<Node> nodes = new TEIFormatter(null, null)
                .markReferencesTableTEI(
                        input,
                        tokensWithOffset,
                        tables,
                        false);

        assertThat(nodes, hasSize(6));
        assertThat(
                ((Element) nodes.get(0)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"table\">5</ref>"));
        assertThat(nodes.get(1).toXML(), is(","));
        assertThat(nodes.get(2).toXML(), is(" "));
        assertThat(nodes.get(3).toXML(), is("&amp;"));
        assertThat(nodes.get(4).toXML(), is(""));
        assertThat(nodes.get(5).toXML(), is(" "));
    }

    @Test
    public void testMarkReferencesTableTEI_truncatedRef2_referenceAtBeginning() throws Exception {
        String input = "5 , & ";
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(input);

        List<LayoutToken> tokensWithOffset = tokens.stream()
                .peek(t -> t.setOffset(t.getOffset() + 51393))
                .collect(Collectors.toList());

        Table t1 = new Table();
        t1.setLabel(new StringBuilder("1"));
        Table t2 = new Table();
        t2.setLabel(new StringBuilder("2"));
        Table t3 = new Table();
        t3.setLabel(new StringBuilder(""));

        List<Table> tables = List.of(t1, t2, t3);

        List<Node> nodes = new TEIFormatter(null, null)
                .markReferencesTableTEI(input, tokensWithOffset, tables, false);

        assertThat(nodes, hasSize(6));
        assertThat(
                ((Element) nodes.get(0)).toXML(),
                is("<ref xmlns=\"http://www.tei-c.org/ns/1.0\" type=\"table\">5</ref>"));
        assertThat(nodes.get(1).toXML(), is(" ,"));
        assertThat(nodes.get(2).toXML(), is(" "));
        assertThat(nodes.get(3).toXML(), is("&amp;"));
        assertThat(nodes.get(4).toXML(), is(""));
        assertThat(nodes.get(5).toXML(), is(" "));
    }

    private static TaggingTokenCluster sectionCluster(String text) {
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text);
        TaggingTokenCluster cluster = new TaggingTokenCluster(TaggingLabels.SECTION);
        cluster.addLabeledTokensContainer(
                new LabeledTokensContainer(tokens, text, TaggingLabels.SECTION, true));
        return cluster;
    }

    private static TaggingTokenCluster paragraphCluster(String text) {
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text);
        TaggingTokenCluster cluster = new TaggingTokenCluster(TaggingLabels.PARAGRAPH);
        cluster.addLabeledTokensContainer(
                new LabeledTokensContainer(tokens, text, TaggingLabels.PARAGRAPH, true));
        return cluster;
    }

    // outline: root -> title -> { "2 Methods" -> "2.1 Data", "3 Results" -> "3.1 Findings" }
    private static DocumentNode buildOutline() {
        DocumentNode root = new DocumentNode();
        DocumentNode title = new DocumentNode("Some Article Title", null);
        DocumentNode methods = new DocumentNode("2 Methods", null);
        DocumentNode data = new DocumentNode("2.1 Data", null);
        DocumentNode results = new DocumentNode("3 Results", null);
        DocumentNode findings = new DocumentNode("3.1 Findings", null);
        root.addChild(title);
        title.addChild(methods);
        methods.addChild(data);
        title.addChild(results);
        results.addChild(findings);
        return root;
    }

    @Test
    public void testComputeSectionLevels_inactiveWithoutAdjacentHeads() {
        TaggingTokenCluster methods = sectionCluster("2 Methods");
        TaggingTokenCluster para = paragraphCluster("Some body text.");
        TaggingTokenCluster data = sectionCluster("2.1 Data");

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(
                List.of(methods, para, data),
                buildOutline());

        // no two section heads are adjacent, so the mechanism stays off
        assertThat(info.active, is(false));
    }

    @Test
    public void testComputeSectionLevels_inactiveWithoutOutline() {
        TaggingTokenCluster methods = sectionCluster("2 Methods");
        TaggingTokenCluster data = sectionCluster("2.1 Data");

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(List.of(methods, data), null);

        assertThat(info.active, is(false));
    }

    @Test
    public void testComputeSectionLevels_mainIsLevel1SubIsLevel2() {
        TaggingTokenCluster methods = sectionCluster("2 Methods");
        TaggingTokenCluster data = sectionCluster("2.1 Data");
        TaggingTokenCluster para = paragraphCluster("Body of the data section.");

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(
                List.of(methods, data, para),
                buildOutline());

        assertThat(info.active, is(true));
        // main section -> level 1, its sub-section -> level 2
        assertThat(info.levels.get(methods), is(1));
        assertThat(info.levels.get(data), is(2));
    }

    @Test
    public void testComputeSectionLevels_missedParentDoesNotAffectOtherHeads() {
        // GROBID missed the "3 Results" heading: "3.1 Findings" appears right after "2 Methods".
        // Each head is levelled independently from the outline, so the missing heading affects
        // nothing else: Methods stays level 1, Findings gets its own outline level (3.1 -> level 2).
        TaggingTokenCluster methods = sectionCluster("2 Methods");
        TaggingTokenCluster data = sectionCluster("2.1 Data");
        TaggingTokenCluster findings = sectionCluster("3.1 Findings");

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(
                List.of(methods, data, findings),
                buildOutline());

        assertThat(info.active, is(true));
        assertThat(info.levels.get(methods), is(1));
        assertThat(info.levels.get(data), is(2));
        assertThat(info.levels.get(findings), is(2));
    }

    @Test
    public void testComputeSectionLevels_matchesWhenOutlineOmitsSectionNumber() {
        // Many outlines store the plain title while the detected head carries a number: the head is
        // then looked up without its number.
        DocumentNode root = new DocumentNode();
        DocumentNode results = new DocumentNode("Results", null);
        DocumentNode sub = new DocumentNode("Design of Primers for U. virens Detection", null);
        root.addChild(results);
        results.addChild(sub);

        TaggingTokenCluster resultsHead = sectionCluster("2. Results");
        TaggingTokenCluster subHead = sectionCluster("2.1. Design of Primers for U. virens Detection");

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(List.of(resultsHead, subHead), root);

        assertThat(info.levels.get(resultsHead), is(1));
        assertThat(info.levels.get(subHead), is(2));
    }

    @Test
    public void testComputeSectionLevels_nearlyTheSameTitleIsNotAMatch() {
        TaggingTokenCluster methods = sectionCluster("2 Methods");
        TaggingTokenCluster data = sectionCluster("2.1 Data");
        // one letter away from the outline entry "3.1 Findings"
        TaggingTokenCluster finding = sectionCluster("3.1 Finding");

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(
                List.of(methods, data, finding),
                buildOutline());

        assertThat(info.levels.get(methods), is(1));
        assertThat(info.levels.get(data), is(2));
        assertThat(info.levels.containsKey(finding), is(false));
    }

    @Test
    public void testComputeSectionLevels_titleAtSeveralOutlineDepthsNotLevelled() {
        // "Results" is both a main section and a sub-section of "2 Methods" in the outline
        DocumentNode root = buildOutline();
        root.getChildren().get(0).addChild(new DocumentNode("Results", null));
        root.getChildren().get(0).getChildren().get(0).addChild(new DocumentNode("Results", null));

        TaggingTokenCluster methods = sectionCluster("2 Methods");
        TaggingTokenCluster data = sectionCluster("2.1 Data");
        TaggingTokenCluster results = sectionCluster("Results");

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(List.of(methods, data, results), root);

        assertThat(info.levels.get(methods), is(1));
        assertThat(info.levels.get(data), is(2));
        assertThat(info.levels.containsKey(results), is(false));
    }

    @Test
    public void testComputeSectionLevels_flatOutlineContradictingNumbering_nothingLevelled() {
        // the outline lists every head at the same level while the numbering shows two levels
        DocumentNode root = new DocumentNode();
        root.addChild(new DocumentNode("2 Methods", null));
        root.addChild(new DocumentNode("2.1 Data", null));
        root.addChild(new DocumentNode("3 Results", null));

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(
                List.of(sectionCluster("2 Methods"), sectionCluster("2.1 Data"), sectionCluster("3 Results")),
                root);

        assertThat(info.active, is(false));
        assertThat(info.levels.isEmpty(), is(true));
    }

    @Test
    public void testComputeSectionLevels_subSectionMatchedOnABareMainTitle_nothingLevelled() {
        // the outline only knows a main section "Results"; the head "5.2 Results" is a sub-section
        // that would wrongly take its level
        DocumentNode root = new DocumentNode();
        root.addChild(new DocumentNode("Methods", null));
        root.addChild(new DocumentNode("Results", null));

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(
                List.of(sectionCluster("2 Methods"), sectionCluster("5.2 Results")),
                root);

        assertThat(info.levels.isEmpty(), is(true));
    }

    @Test
    public void testComputeSectionLevels_outlineCutAtMaximumDepth_onlyTheDeeperHeadNotLevelled() {
        // the outline has two levels only: "2.1.1 Sources" sits next to "2.1 Data"
        DocumentNode root = new DocumentNode();
        DocumentNode methods = new DocumentNode("2 Methods", null);
        root.addChild(methods);
        methods.addChild(new DocumentNode("2.1 Data", null));
        methods.addChild(new DocumentNode("2.1.1 Sources", null));
        root.addChild(new DocumentNode("3 Results", null));

        TaggingTokenCluster methodsHead = sectionCluster("2 Methods");
        TaggingTokenCluster data = sectionCluster("2.1 Data");
        TaggingTokenCluster sources = sectionCluster("2.1.1 Sources");
        TaggingTokenCluster results = sectionCluster("3 Results");

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(
                List.of(methodsHead, data, sources, results),
                root);

        assertThat(info.levels.get(methodsHead), is(1));
        assertThat(info.levels.get(data), is(2));
        assertThat(info.levels.get(results), is(1));
        assertThat(info.levels.containsKey(sources), is(false));
    }

    @Test
    public void testComputeSectionLevels_numberedListRestartedInASubSection_notLevelled() {
        // "1. Case one" is a list item numbered locally, three levels down in the outline
        DocumentNode root = new DocumentNode();
        DocumentNode results = new DocumentNode("6. Results", null);
        DocumentNode stability = new DocumentNode("6.1. Stability", null);
        root.addChild(new DocumentNode("5. Setup", null));
        root.addChild(results);
        results.addChild(stability);
        stability.addChild(new DocumentNode("1. Case one", null));

        TaggingTokenCluster setup = sectionCluster("5. Setup");
        TaggingTokenCluster resultsHead = sectionCluster("6. Results");
        TaggingTokenCluster stabilityHead = sectionCluster("6.1. Stability");
        TaggingTokenCluster caseOne = sectionCluster("1. Case one");

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(
                List.of(setup, resultsHead, stabilityHead, caseOne),
                root);

        assertThat(info.levels.get(setup), is(1));
        assertThat(info.levels.get(resultsHead), is(1));
        assertThat(info.levels.get(stabilityHead), is(2));
        assertThat(info.levels.containsKey(caseOne), is(false));
    }

    @Test
    public void testComputeSectionLevels_headWithoutNumberKeptWhenANumberedHeadIsDropped() {
        DocumentNode root = new DocumentNode();
        DocumentNode methods = new DocumentNode("2 Methods", null);
        root.addChild(methods);
        methods.addChild(new DocumentNode("2.1 Data", null));
        methods.addChild(new DocumentNode("2.1.1 Sources", null));
        methods.addChild(new DocumentNode("Ethics", null));
        root.addChild(new DocumentNode("3 Results", null));

        TaggingTokenCluster methodsHead = sectionCluster("2 Methods");
        TaggingTokenCluster data = sectionCluster("2.1 Data");
        TaggingTokenCluster sources = sectionCluster("2.1.1 Sources");
        TaggingTokenCluster ethics = sectionCluster("Ethics");
        TaggingTokenCluster results = sectionCluster("3 Results");

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(
                List.of(methodsHead, data, sources, ethics, results),
                root);

        assertThat(info.levels.get(ethics), is(2));
        assertThat(info.levels.containsKey(sources), is(false));
    }

    @Test
    public void testMostFrequent() {
        assertThat(TEIFormatter.mostFrequent(List.of(0, 0, -1)), is(0));
        assertThat(TEIFormatter.mostFrequent(List.of(1)), is(1));
        assertThat(TEIFormatter.mostFrequent(List.of(0, -1)), is((Integer) null));
        assertThat(TEIFormatter.mostFrequent(List.of(0, 0, 1, 1, 2)), is((Integer) null));
    }

    @Test
    public void testComputeSectionLevels_oversizedOutlineIgnored() {
        DocumentNode root = buildOutline();
        for (int i = 0; i <= OutlineIndex.MAX_ENTRIES; i++) {
            root.addChild(new DocumentNode("Entry " + i, null));
        }

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(
                List.of(sectionCluster("2 Methods"), sectionCluster("2.1 Data")),
                root);

        assertThat(info.active, is(false));
        assertThat(info.levels.isEmpty(), is(true));
    }

    @Test
    public void testNumberingDepth() {
        assertThat(TEIFormatter.numberingDepth("2"), is(1));
        assertThat(TEIFormatter.numberingDepth("2."), is(1));
        assertThat(TEIFormatter.numberingDepth("2.1"), is(2));
        assertThat(TEIFormatter.numberingDepth("12.10.3."), is(3));
    }

    @Test
    public void testComputeSectionLevels_unmatchedHeadNotLevelled() {
        TaggingTokenCluster methods = sectionCluster("2 Methods");
        TaggingTokenCluster data = sectionCluster("2.1 Data");
        // a head that does not exist in the outline: must not be levelled (omit when unknown)
        TaggingTokenCluster unknown = sectionCluster("Appendix Z Nonexistent");

        SectionLevelInfo info = TEIFormatter.computeSectionLevels(
                List.of(methods, data, unknown),
                buildOutline());

        assertThat(info.active, is(true));
        assertThat(info.levels.containsKey(unknown), is(false));
    }

    private static Equation equation(String id, String content, String label) {
        Equation equation = new Equation();
        equation.setId(id);
        equation.appendContent(content);
        equation.appendLabel(label);
        return equation;
    }

    private static Element equationRef(String text, Equation... equations) {
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text);
        List<Node> nodes = new TEIFormatter(null, null)
                .markReferencesEquationTEI(text, tokens, List.of(equations), false);
        return (Element) nodes.get(0);
    }

    @Test
    public void testMarkReferencesEquationTEI_shouldLinkToTheEquation() {
        Element ref = equationRef("(2)", equation("0", "a = b", "(1)"), equation("1", "c = d", "(2)"));

        assertThat(ref.getAttributeValue("target"), is("#formula_1"));
    }

    @Test
    public void testMarkReferencesEquationTEI_equationWithoutContent_shouldNotLink() {
        // the equation (2) is not written in the TEI, only its number was recognized
        Element ref = equationRef("(2)", equation("0", "a = b", "(1)"), equation("1", "", "(2)"));

        assertThat(ref.getAttributeValue("type"), is("formula"));
        assertThat(ref.getValue(), is("2"));
        assertThat(ref.getAttribute("target"), is(nullValue()));
    }

    @Test
    public void testMarkReferencesEquationTEI_equationWithoutContent_shouldNotLinkToAnotherOne() {
        Element ref = equationRef("(5.2.20)", equation("0", "", "(5.2.1)"), equation("1", "a = b", "(5.2.15)"));

        assertThat(ref.getAttribute("target"), is(nullValue()));
    }

    private static List<LayoutToken> tokenize(String text, int... italicTokens) {
        List<LayoutToken> tokens = GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(text);
        for (int index : italicTokens) {
            tokens.get(index).setItalic(true);
        }
        return tokens;
    }

    private static String segmentWithStyles(boolean withRef) {
        GrobidAnalysisConfig config = GrobidAnalysisConfig.builder()
                .withSentenceSegmentation(true)
                .includeTextStyles(true)
                .build();
        Element paragraph = XmlBuilderUtils.teiElement("p");
        // the style starts in the first sentence and ends in the second one
        List<LayoutToken> first = tokenize("One sentence", 2);
        TEIFormatter.appendText(paragraph, "One sentence", first, config);
        List<LayoutToken> tokens = new ArrayList<>(first);
        if (withRef) {
            paragraph.appendChild(" ");
            paragraph.appendChild(XmlBuilderUtils.teiElement("ref", "(Foppiano et al.)"));
            tokens.addAll(tokenize(" (Foppiano et al.)"));
        }
        List<LayoutToken> second = tokenize(". Second sentence.", 0, 2);
        TEIFormatter.appendText(paragraph, ". Second sentence.", second, config);
        tokens.addAll(second);

        new TEIFormatter(null, null).segmentIntoSentences(paragraph, tokens, config, "en");
        return paragraph.toXML().replace(" xmlns=\"http://www.tei-c.org/ns/1.0\"", "");
    }

    /** Run the check with each of the sentence segmenters that can be selected in the configuration. */
    private static void withEachSegmenter(Runnable check) throws Exception {
        SentenceUtilities utilities = SentenceUtilities.getInstance();
        try {
            for (SentenceDetectorFactory segmenter : List
                    .of(new OpenNLPSentenceDetectorFactory(), new BlingFireSentenceDetectorFactory())) {
                GrobidTestUtils.setField(utilities, "sdf", segmenter);
                check.run();
            }
        } finally {
            // created again with the configured segmenter
            GrobidTestUtils.setStaticField(SentenceUtilities.class, "instance", null);
        }
    }

    @Test
    public void testSegmentIntoSentences_styleAcrossTwoSentences_isSplit() throws Exception {
        withEachSegmenter(
                () -> assertEquals(
                        "<p><s>One <hi rend=\"italic\">sentence</hi><hi rend=\"italic\">.</hi></s>"
                                + "<s><hi rend=\"italic\">Second</hi> sentence.</s></p>",
                        segmentWithStyles(false)));
    }

    @Test
    public void testSegmentIntoSentences_styleAroundReference_keepsTheReference() throws Exception {
        withEachSegmenter(
                () -> assertEquals(
                        "<p><s>One <hi rend=\"italic\">sentence</hi> <ref>(Foppiano et al.)</ref><hi rend=\"italic\">.</hi></s>"
                                + "<s><hi rend=\"italic\">Second</hi> sentence.</s></p>",
                        segmentWithStyles(true)));
    }

    @Test
    public void testFormula_allStylesAreWritten() {
        List<LayoutToken> tokens = tokenize("x 2 = y i", 0, 6);
        tokens.get(2).setSuperscript(true);
        tokens.get(8).setSubscript(true);
        Equation equation = new Equation();
        equation.appendContent("x 2 = y i");
        equation.addContentTokens(tokens);

        assertEquals(
                "<formula xmlns=\"http://www.tei-c.org/ns/1.0\"><hi rend=\"italic\">x</hi> <hi rend=\"superscript\">2</hi>"
                        + " = <hi rend=\"italic\">y</hi> <hi rend=\"subscript\">i</hi></formula>",
                equation.toTEI(GrobidAnalysisConfig.builder().includeTextStyles(true).build()));
        assertEquals(
                "<formula xmlns=\"http://www.tei-c.org/ns/1.0\">x 2 = y i</formula>",
                equation.toTEI(GrobidAnalysisConfig.defaultInstance()));
    }

    private static String headerWithStyledTitle(String title, boolean includeTextStyles) {
        BiblioItem biblio = new BiblioItem();
        biblio.setTitle(title);
        List<LayoutToken> tokens = tokenize("Growth of Escherichia coli & others", 4, 6);
        // the bold of the title belongs to the layout
        tokens.forEach(token -> token.setBold(true));
        biblio.setLayoutTokensForLabel(tokens, TaggingLabels.HEADER_TITLE);
        return new TEIFormatter(new Document(), null).toTEIHeader(
                biblio,
                null,
                null,
                null,
                null,
                GrobidAnalysisConfig.builder().includeTextStyles(includeTextStyles).build()).toString();
    }

    @Test
    public void testHeaderTitle_stylesAreOptionalAndTheTextIsEscaped() {
        String title = "Growth of Escherichia coli & others";
        assertTrue(headerWithStyledTitle(title, false).contains(">Growth of Escherichia coli &amp; others</title>"));
        assertTrue(
                headerWithStyledTitle(title, true)
                        .contains(">Growth of <hi rend=\"italic\">Escherichia coli</hi> &amp; others</title>"));
    }

    @Test
    public void testHeaderTitle_consolidatedTitleIsKept() {
        assertTrue(headerWithStyledTitle("The title from Crossref", true).contains(">The title from Crossref</title>"));
    }
}
