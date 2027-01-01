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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.StringJoiner;

import nu.xom.Attribute;
import nu.xom.Element;
import nu.xom.Node;
import nu.xom.ParentNode;
import nu.xom.Text;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.grobid.core.layout.LayoutToken;
import org.grobid.core.utilities.TextUtilities;

/**
 * Writes the font styles of the PDF (bold, italic, superscript, subscript) in the TEI, as
 * {@code <hi rend="bold italic">}.
 * <p>
 * The styles are laid over a text which is already final: they never change it, so that the TEI without
 * its {@code <hi>} elements is the same as the TEI produced without styles.
 */
public class TextStyles {
    private static final Logger LOGGER = LoggerFactory.getLogger(TextStyles.class);

    public static final String BOLD = "bold";
    public static final String ITALIC = "italic";
    public static final String SUPERSCRIPT = "superscript";
    public static final String SUBSCRIPT = "subscript";

    private static final List<String> ALL = List.of(BOLD, ITALIC, SUPERSCRIPT, SUBSCRIPT);

    private static final String STYLE_ELEMENT = "hi";
    private static final String STYLE_ATTRIBUTE = "rend";

    /**
     * A part of a text with a style, from start (included) to end (excluded).
     */
    public static class Span {
        public final int start;
        public final int end;
        public final String style;

        public Span(int start, int end, String style) {
            this.start = start;
            this.end = end;
            this.style = style;
        }

        @Override
        public String toString() {
            return style + "[" + start + "," + end + "]";
        }
    }

    private TextStyles() {
    }

    /**
     * Locate the styles of the tokens in the text made from these tokens. The text can differ from the tokens
     * by its spaces and by the hyphens removed at the end of the lines, and it can stop before the last token.
     *
     * @return the styled parts of the text, in order and without overlap; empty when the text does not come
     * from these tokens (e.g. a title replaced by the consolidation)
     */
    public static List<Span> locate(String text, List<LayoutToken> tokens) {
        return locate(text, tokens, ALL);
    }

    private static List<Span> locate(String text, List<LayoutToken> tokens, List<String> styles) {
        if (StringUtils.isEmpty(text) || CollectionUtils.isEmpty(tokens)
                || tokens.stream().allMatch(token -> styleOf(token, styles).isEmpty())) {
            return Collections.emptyList();
        }

        // the characters of the tokens, without spaces, each with the style of its token
        StringBuilder tokenChars = new StringBuilder();
        List<String> tokenStyles = new ArrayList<>();
        for (LayoutToken token : tokens) {
            String tokenText = token.getText();
            if (tokenText == null) {
                continue;
            }
            String style = styleOf(token, styles);
            for (int i = 0; i < tokenText.length(); i++) {
                if (!isSpace(tokenText.charAt(i))) {
                    tokenChars.append(tokenText.charAt(i));
                    tokenStyles.add(style);
                }
            }
        }

        List<Span> spans = new ArrayList<>();
        int position = 0;
        int start = -1;
        int end = -1;
        String current = "";
        for (int i = 0; i < text.length(); i++) {
            char character = text.charAt(i);
            if (isSpace(character)) {
                continue;
            }
            while (position < tokenChars.length()
                    && tokenChars.charAt(position) != character
                    && tokenChars.charAt(position) == '-') {
                position++;
            }
            if (position == tokenChars.length() || tokenChars.charAt(position) != character) {
                LOGGER.debug("The text does not match its layout tokens, it is written without styles: {}", text);
                return Collections.emptyList();
            }
            String style = tokenStyles.get(position);
            position++;
            if (!style.equals(current)) {
                if (!current.isEmpty()) {
                    spans.add(new Span(start, end, current));
                }
                current = style;
                start = i;
            }
            end = i + 1;
        }
        if (!current.isEmpty()) {
            spans.add(new Span(start, end, current));
        }
        return spans;
    }

    /**
     * Append a text to an element, with the styles of the tokens it is made from.
     */
    public static void append(Element parent, String text, List<LayoutToken> tokens) {
        append(parent, text, tokens, ALL);
    }

    /**
     * Same as {@link #append(Element, String, List)}, with only some of the styles.
     */
    public static void append(Element parent, String text, List<LayoutToken> tokens, List<String> styles) {
        for (Node node : toNodes(text, 0, locate(text, tokens, styles))) {
            parent.appendChild(node);
        }
    }

    /**
     * Same as {@link #append(Element, String, List)}, for the parts of the TEI written as strings.
     *
     * @return the text escaped for XML, with its styles
     */
    public static String toXml(String text, List<LayoutToken> tokens) {
        return toXml(text, tokens, ALL);
    }

    /**
     * Same as {@link #toXml(String, List)}, with only some of the styles.
     */
    public static String toXml(String text, List<LayoutToken> tokens, List<String> styles) {
        StringBuilder xml = new StringBuilder();
        int position = 0;
        for (Span span : locate(text, tokens, styles)) {
            xml.append(TextUtilities.HTMLEncode(text.substring(position, span.start)));
            xml.append("<hi rend=\"").append(span.style).append("\">");
            xml.append(TextUtilities.HTMLEncode(text.substring(span.start, span.end)));
            xml.append("</hi>");
            position = span.end;
        }
        xml.append(TextUtilities.HTMLEncode(text.substring(position)));
        return xml.toString();
    }

    /**
     * Take the styles out of an element, leaving its text as if they had never been written, for the processing
     * that expects plain text nodes. They can be put back with {@link #attach(Element, int, List)}.
     *
     * @return the styles, positioned in the value of the element
     */
    public static List<Span> detach(Element element) {
        List<Span> spans = new ArrayList<>();
        detach(element, 0, spans);
        return spans;
    }

    private static int detach(ParentNode parent, int offset, List<Span> spans) {
        boolean found = false;
        for (int i = 0; i < parent.getChildCount(); i++) {
            Node child = parent.getChild(i);
            int length = child.getValue().length();
            if (isStyle(child)) {
                found = true;
                spans.add(new Span(offset, offset + length, ((Element) child).getAttributeValue(STYLE_ATTRIBUTE)));
                parent.replaceChild(child, new Text(child.getValue()));
            } else if (child instanceof Element) {
                detach((Element) child, offset, spans);
            }
            offset += child instanceof Text || child instanceof Element ? length : 0;
        }
        if (found) {
            for (int i = parent.getChildCount() - 1; i > 0; i--) {
                Node child = parent.getChild(i);
                Node previous = parent.getChild(i - 1);
                if (child instanceof Text && previous instanceof Text) {
                    ((Text) previous).setValue(previous.getValue() + child.getValue());
                    parent.removeChild(i);
                }
            }
        }
        return offset;
    }

    /**
     * Put styles back in an element, including in the elements it contains.
     *
     * @param offset position of the start of the element in the text in which the styles are positioned
     */
    public static void attach(Element element, int offset, List<Span> spans) {
        if (spans.isEmpty()) {
            return;
        }
        for (int i = 0; i < element.getChildCount(); i++) {
            Node child = element.getChild(i);
            if (child instanceof Text) {
                String text = child.getValue();
                List<Node> nodes = toNodes(text, offset, spans);
                element.removeChild(i);
                for (Node node : nodes) {
                    element.insertChild(node, i++);
                }
                i--;
                offset += text.length();
            } else if (child instanceof Element) {
                attach((Element) child, offset, spans);
                offset += child.getValue().length();
            }
        }
    }

    private static List<Node> toNodes(String text, int offset, List<Span> spans) {
        List<Node> nodes = new ArrayList<>();
        int position = 0;
        for (Span span : spans) {
            int start = Math.max(span.start - offset, position);
            int end = Math.min(span.end - offset, text.length());
            // a style cut by the end of a sentence can leave only spaces on one side
            if (start >= end || StringUtils.isBlank(text.substring(start, end))) {
                continue;
            }
            if (start > position) {
                nodes.add(new Text(text.substring(position, start)));
            }
            Element styled = XmlBuilderUtils.teiElement(STYLE_ELEMENT, text.substring(start, end));
            styled.addAttribute(new Attribute(STYLE_ATTRIBUTE, span.style));
            nodes.add(styled);
            position = end;
        }
        if (position < text.length() || nodes.isEmpty()) {
            nodes.add(new Text(text.substring(position)));
        }
        return nodes;
    }

    private static boolean isStyle(Node node) {
        return node instanceof Element && STYLE_ELEMENT.equals(((Element) node).getLocalName());
    }

    private static String styleOf(LayoutToken token, List<String> styles) {
        StringJoiner style = new StringJoiner(" ");
        if (token.isBold() && styles.contains(BOLD)) {
            style.add(BOLD);
        }
        if (token.isItalic() && styles.contains(ITALIC)) {
            style.add(ITALIC);
        }
        if (token.isSuperscript() && styles.contains(SUPERSCRIPT)) {
            style.add(SUPERSCRIPT);
        }
        if (token.isSubscript() && styles.contains(SUBSCRIPT)) {
            style.add(SUBSCRIPT);
        }
        return style.toString();
    }

    private static boolean isSpace(char character) {
        return Character.isWhitespace(character) || character == '\u00A0';
    }
}
