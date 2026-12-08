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

import org.xml.sax.Attributes;

/**
 * Same as the fulltext parser, except that the content of figures and tables is labelled as paragraph.
 */
public class TEIFulltextArticleLightSaxParser extends TEIFulltextSaxParser {

    @Override
    protected String tableLabel() {
        return "<paragraph>";
    }

    @Override
    protected String figureLabel() {
        return "<paragraph>";
    }

    @Override
    protected boolean isRootElement(String qName) {
        // unlike the fulltext parser, the name is compared as it is written
        return qName.equals("tei");
    }

    @Override
    protected boolean isTableFigure(Attributes atts) {
        // the type of the figure is not read: figures and tables share the same label
        return false;
    }
}
