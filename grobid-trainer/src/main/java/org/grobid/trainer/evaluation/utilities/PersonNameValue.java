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
package org.grobid.trainer.evaluation.utilities;

import java.util.ArrayList;
import java.util.List;

import org.w3c.dom.Node;
import org.w3c.dom.NodeList;

/**
 * Builds the full name of a person element, independently of how its tokens are split between
 * name components.
 *
 * <p>Publishers do not agree on where a family name ends: for an Iberian name such as
 * "José Gomes dos Santos", one JATS file has {@code given-names="José Gomes"} and
 * {@code surname="dos Santos"}, another puts both family names in {@code surname}. A surname-only
 * comparison then measures which convention was followed rather than whether the name was
 * extracted. The full name joins the components in a fixed reading order, given names, then
 * surname, then suffix, so the same name gives the same string whatever the split.</p>
 *
 * <p>Handles both a TEI {@code persName} ({@code forename}, {@code surname}, {@code genName}) and
 * a JATS {@code name} ({@code given-names}, {@code surname}, {@code suffix}). Titles and roles
 * ({@code roleName}, {@code prefix}) are left out: they are not part of the name.</p>
 */
public final class PersonNameValue {

    private PersonNameValue() {
        // utility class
    }

    public static String fullName(Node person) {
        List<String> given = new ArrayList<>();
        List<String> surname = new ArrayList<>();
        List<String> suffix = new ArrayList<>();

        NodeList children = person.getChildNodes();
        for (int i = 0; i < children.getLength(); i++) {
            Node child = children.item(i);
            if (child.getNodeType() != Node.ELEMENT_NODE) {
                continue;
            }
            String text = child.getTextContent();
            if (text == null || text.trim().isEmpty()) {
                continue;
            }
            switch (localName(child)) {
                case "forename" :
                case "given-names" :
                    given.add(text.trim());
                    break;
                case "surname" :
                    surname.add(text.trim());
                    break;
                case "genName" :
                case "suffix" :
                    suffix.add(text.trim());
                    break;
                default :
                    break;
            }
        }

        if (given.isEmpty() && surname.isEmpty() && suffix.isEmpty()) {
            // unstructured name, e.g. a JATS string-name holding plain text
            String text = person.getTextContent();
            return text == null ? "" : text.trim();
        }

        List<String> parts = new ArrayList<>(given);
        parts.addAll(surname);
        parts.addAll(suffix);
        return String.join(" ", parts);
    }

    private static String localName(Node node) {
        String name = node.getLocalName() != null ? node.getLocalName() : node.getNodeName();
        int colon = name.indexOf(':');
        return colon >= 0 ? name.substring(colon + 1) : name;
    }
}
