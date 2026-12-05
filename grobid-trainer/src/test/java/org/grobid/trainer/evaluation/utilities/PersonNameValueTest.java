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

import static org.hamcrest.CoreMatchers.is;
import static org.junit.Assert.assertThat;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.Test;
import org.w3c.dom.Document;

public class PersonNameValueTest {

    private static String fullName(String xml) throws Exception {
        Document document = DocumentBuilderFactory.newInstance()
                .newDocumentBuilder()
                .parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        return PersonNameValue.fullName(document.getDocumentElement());
    }

    @Test
    public void testJatsName_givenNamesBeforeSurnameWhateverTheDocumentOrder() throws Exception {
        assertThat(
                fullName("<name><surname>dos Santos</surname><given-names>José Gomes</given-names></name>"),
                is("José Gomes dos Santos"));
    }

    @Test
    public void testTeiPersName_sameFullNameAsJatsWithADifferentSplit() throws Exception {
        assertThat(
                fullName(
                        "<persName xmlns=\"http://www.tei-c.org/ns/1.0\">"
                                + "<forename type=\"first\">José</forename>"
                                + "<surname>Gomes dos Santos</surname></persName>"),
                is("José Gomes dos Santos"));
    }

    @Test
    public void testTeiPersName_middleNamesAndGenNameKept_roleNameDropped() throws Exception {
        assertThat(
                fullName(
                        "<persName><roleName>Dr</roleName>"
                                + "<forename type=\"first\">João</forename>"
                                + "<forename type=\"middle\">Carlos</forename>"
                                + "<surname>Silva</surname><genName>Filho</genName></persName>"),
                is("João Carlos Silva Filho"));
    }

    @Test
    public void testJatsName_suffixKept_prefixDropped() throws Exception {
        assertThat(
                fullName(
                        "<name><surname>Silva</surname><given-names>João</given-names>"
                                + "<prefix>Prof.</prefix><suffix>Júnior</suffix></name>"),
                is("João Silva Júnior"));
    }

    @Test
    public void testUnstructuredName_fallsBackToText() throws Exception {
        assertThat(fullName("<string-name>Maria Pereira</string-name>"), is("Maria Pereira"));
    }
}
