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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.analyzers.GrobidAnalyzer;
import org.grobid.core.data.Table;
import org.grobid.core.factory.GrobidFactory;
import org.grobid.core.lang.Language;
import org.grobid.core.layout.LayoutToken;
import org.grobid.core.main.LibraryLoader;

public class TableParserSingleTableTest {

    // a table whose second row is read as a head by the model
    private static final String TEXT = "Table 1 Results Age 34 Smoking status Yes 12";
    private static final String LABELLED = String.join(
            "\n",
            "Table table I-<figure_head>",
            "1 1 <figure_head>",
            "Results results <figure_head>",
            "Age age I-<content>",
            "34 34 <content>",
            "Smoking smoking I-<figure_head>",
            "status status <figure_head>",
            "Yes yes I-<content>",
            "12 12 <content>",
            "");

    @BeforeClass
    public static void init() {
        LibraryLoader.load();
        GrobidFactory.getInstance().createEngine();
    }

    private static List<LayoutToken> tokens() {
        return GrobidAnalyzer.getInstance().tokenizeWithLayoutToken(TEXT, new Language(Language.EN));
    }

    @Test
    public void splitsOnAHeadAfterTheContentByDefault() {
        List<Table> tables = TableParser.getExtractionResult(tokens(), LABELLED, false);
        assertEquals(2, tables.size());
        assertEquals("Smoking status", tables.get(1).getHeader().toString().trim());
    }

    @Test
    public void keepsASingleTableWhenTheCallerSaysSo() {
        List<Table> tables = TableParser.getExtractionResult(tokens(), LABELLED, true);
        assertEquals(1, tables.size());
        Table table = tables.get(0);
        assertEquals("Table 1 Results", table.getHeader().toString().trim());
        assertTrue(table.getContent().toString().contains("Smoking status"));
        assertTrue(table.getContent().toString().contains("Yes 12"));
    }
}
