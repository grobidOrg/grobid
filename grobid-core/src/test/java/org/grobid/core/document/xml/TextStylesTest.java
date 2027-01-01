/*
 * Copyright 2008-2027 GROBID contributors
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
package org.grobid.core.document.xml;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;

import java.util.ArrayList;
import java.util.List;

import nu.xom.Element;
import org.junit.Test;

import org.grobid.core.layout.LayoutToken;

public class TextStylesTest {

    private final List<LayoutToken> tokens = new ArrayList<>();

    /** Add tokens with a style, a combination of the letters b(old), i(talic), ^ (superscript) and _ (subscript). */
    private TextStylesTest add(String style, String... texts) {
        for (String text : texts) {
            LayoutToken token = new LayoutToken(text);
            token.setBold(style.contains("b"));
            token.setItalic(style.contains("i"));
            token.setSuperscript(style.contains("^"));
            token.setSubscript(style.contains("_"));
            tokens.add(token);
        }
        return this;
    }

    private String append(String text) {
        Element p = new Element("p");
        TextStyles.append(p, text, tokens);
        assertThat("the styles never change the text", p.getValue(), is(text));
        return p.toXML().replace(" xmlns=\"http://www.tei-c.org/ns/1.0\"", "");
    }

    @Test
    public void append_noStyle_isPlainText() {
        add("", "One", " ", "sentence", ".");
        assertThat(append("One sentence."), is("<p>One sentence.</p>"));
    }

    @Test
    public void append_oneStyle_coversTheSpacesInside() {
        add("i", "Escherichia", " ", "coli").add("", " ", "grows");
        assertThat(append("Escherichia coli grows"), is("<p><hi rend=\"italic\">Escherichia coli</hi> grows</p>"));
    }

    @Test
    public void append_unstyledSpaceInsideAStyle_doesNotSplitIt() {
        add("b", "Main").add("", " ").add("b", "result").add("", ":");
        assertThat(append("Main result:"), is("<p><hi rend=\"bold\">Main result</hi>:</p>"));
    }

    @Test
    public void append_combinedStyles_areSeparatedBySpaces() {
        add("bi^", "a").add("bi", "b");
        assertThat(
                append("ab"),
                is("<p><hi rend=\"bold italic superscript\">a</hi><hi rend=\"bold italic\">b</hi></p>"));
    }

    @Test
    public void append_subscriptInsideAWord() {
        add("", "CO").add("_", "2").add("", " ", "and", " ", "Ca").add("^", "2", "+");
        assertThat(
                append("CO2 and Ca2+"),
                is("<p>CO<hi rend=\"subscript\">2</hi> and Ca<hi rend=\"superscript\">2+</hi></p>"));
    }

    @Test
    public void append_dehyphenizedWord() {
        add("", "a", " ").add("i", "hyphen", "-", "\n", "ated").add("", " ", "word");
        assertThat(append("a hyphenated word"), is("<p>a <hi rend=\"italic\">hyphenated</hi> word</p>"));
    }

    @Test
    public void append_keptHyphen() {
        add("i", "well", "-", "known").add("", " ", "word");
        assertThat(append("well-known word"), is("<p><hi rend=\"italic\">well-known</hi> word</p>"));
    }

    @Test
    public void append_nonBreakingSpaceAndSupplementaryCharacters() {
        add("", "x\u00A0=\u00A0").add("i", "\uD835\uDC4E");
        assertThat(append("x = \uD835\uDC4E"), is("<p>x = <hi rend=\"italic\">\uD835\uDC4E</hi></p>"));
    }

    @Test
    public void locate_textFromElsewhere_hasNoStyle() {
        add("i", "Extracted", " ", "title");
        assertThat(TextStyles.locate("Consolidated title", tokens), is(empty()));
        assertThat(TextStyles.locate("Extracted title and more", tokens), is(empty()));
    }

    @Test
    public void toXml_escapesTheText() {
        add("", "A", "&", "B", " ").add("i", "p", "<", "q");
        assertThat(TextStyles.toXml("A&B p<q", tokens), is("A&amp;B <hi rend=\"italic\">p&lt;q</hi>"));
    }

    @Test
    public void detachAndAttach_areSymmetric() {
        String xml = "<p>One <hi rend=\"bold\">two</hi> <ref>[1]</ref><hi rend=\"italic\">three</hi> four</p>";
        Element p = XmlBuilderUtils.fromString(xml.replace("<p>", "<p xmlns=\"http://www.tei-c.org/ns/1.0\">"));

        List<TextStyles.Span> styles = TextStyles.detach(p);
        assertThat(styles, hasSize(2));
        assertThat(p.toXML().replaceAll(" xmlns=\"[^\"]*\"", ""), is("<p>One two <ref>[1]</ref>three four</p>"));
        assertThat("neighbouring texts are merged", p.getChildCount(), is(3));

        TextStyles.attach(p, 0, styles);
        assertThat(p.toXML().replaceAll(" xmlns=\"[^\"]*\"", ""), is(xml));
    }
}
