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
package org.grobid.service.process;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.Callable;

import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import org.junit.Before;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import org.grobid.core.data.Affiliation;
import org.grobid.core.data.BiblioItem;
import org.grobid.core.data.Date;
import org.grobid.core.data.Person;
import org.grobid.core.engines.Engine;
import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.factory.GrobidPoolingFactory;
import org.grobid.service.util.ExpectedResponseType;

public class GrobidRestProcessStringTest {

    private static final String VALID_CITATION = "Graff, Expert. Opin. Ther. Targets (2002) 6(1): 103-113";
    private static final String EMPTY_CITATION = "";
    private static final String NBSP_CITATION = "\u00A0";
    private static final String TEI_FRAGMENT = "<biblStruct xml:id=\"b0\"/>\n";
    private static final String BIBTEX_FRAGMENT = "@article{graff2002,}\n";

    private static final String XML_CONTENT_TYPE = "application/xml; charset=UTF-8";
    private static final String BIBTEX_CONTENT_TYPE = "application/x-bibtex; charset=UTF-8";
    private static final String TEXT_CONTENT_TYPE = "text/plain; charset=UTF-8";

    private GrobidRestProcessString target;
    private GrobidAnalysisConfig config;
    private Engine engine;
    /** How many times an engine was asked to the pool during the call. */
    private int engineRequests;
    /** The engines given back to the pool during the call, in order. */
    private final List<Engine> returnedEngines = new ArrayList<>();

    @Before
    public void setUp() {
        target = new GrobidRestProcessString();
        config = GrobidAnalysisConfig.defaultInstance();
        engine = mock(Engine.class);
    }

    @Test
    public void processCitationList_emptyAndNbspAmongCitations_xml_doesNotReturn500() throws Exception {
        BiblioItem parsed = parsedItem();
        List<String> citations = Arrays.asList(VALID_CITATION, EMPTY_CITATION, NBSP_CITATION);
        // CitationParser inserts null BiblioItem for blank / NBSP-only raw strings.
        List<BiblioItem> parsedItems = Arrays.asList(parsed, null, null);

        Response response = processCitationList(citations, parsedItems, ExpectedResponseType.XML);

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        String body = (String) response.getEntity();
        assertTrue(body.contains(TEI_FRAGMENT));
        // Output biblStruct count must match input citation count (including empty slots).
        assertEquals(citations.size(), countOccurrences(body, "<biblStruct"));
        assertTrue(body.contains("xml:id=\"b1\""));
        assertTrue(body.contains("xml:id=\"b2\""));
        // Real citations already end with a newline; do not insert a blank line after them.
        assertEquals(-1, body.indexOf(TEI_FRAGMENT + "\n"));
    }

    @Test
    public void processCitationList_emptyAndNbspAmongCitations_bibtex_doesNotReturn500() throws Exception {
        BiblioItem parsed = parsedItem();
        List<String> citations = Arrays.asList(VALID_CITATION, EMPTY_CITATION, NBSP_CITATION);
        List<BiblioItem> parsedItems = Arrays.asList(parsed, null, null);

        Response response = processCitationList(citations, parsedItems, ExpectedResponseType.BIBTEX);

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        String body = (String) response.getEntity();
        assertTrue(body.contains(BIBTEX_FRAGMENT));
        // One BibTeX entry per input citation, including empty slots.
        assertEquals(citations.size(), countOccurrences(body, "@"));
        assertEquals(-1, body.indexOf(BIBTEX_FRAGMENT + "\n"));
    }

    // date

    @Test
    public void processDate_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> target.processDate("November 14 1999"));

        assertPoolExhausted(response);
    }

    @Test
    public void processDate_engineThrows_returns500WithoutEntity() throws Exception {
        when(engine.processDate("November 14 1999")).thenThrow(new IllegalStateException("date failed"));

        Response response = callWithPooledEngine(() -> target.processDate("November 14 1999"));

        assertResponseWithoutEntity(response, Response.Status.INTERNAL_SERVER_ERROR);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processDate_severalDates_returns200WithTheirTeiAsText() throws Exception {
        List<Date> dates = Arrays.asList(date("<date when=\"1999-11-14\" />"), date("<date when=\"2000\" />"));
        when(engine.processDate("November 14 1999 and 2000")).thenReturn(dates);

        Response response = callWithPooledEngine(() -> target.processDate("November 14 1999 and 2000"));

        assertOk(response, "<date when=\"1999-11-14\" /><date when=\"2000\" />", TEXT_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processDate_lineBreaksAndTabsInTheInput_areReplacedBySpaces() throws Exception {
        List<Date> dates = Collections.singletonList(date("<date when=\"1999-11-14\" />"));
        when(engine.processDate("November 14 1999")).thenReturn(dates);

        Response response = callWithPooledEngine(() -> target.processDate("November\n14\t1999"));

        assertOk(response, "<date when=\"1999-11-14\" />", TEXT_CONTENT_TYPE);
        verify(engine).processDate("November 14 1999");
    }

    @Test
    public void processDate_noDate_returns204() throws Exception {
        when(engine.processDate("no date here")).thenReturn(Collections.emptyList());

        Response response = callWithPooledEngine(() -> target.processDate("no date here"));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processDate_nullResult_returns204() throws Exception {
        when(engine.processDate("no date here")).thenReturn(null);

        Response response = callWithPooledEngine(() -> target.processDate("no date here"));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
    }

    // names in header

    @Test
    public void processNamesHeader_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> target.processNamesHeader("John Doe"));

        assertPoolExhausted(response);
    }

    @Test
    public void processNamesHeader_engineThrows_returns500WithoutEntity() throws Exception {
        when(engine.processAuthorsHeader("John Doe")).thenThrow(new IllegalStateException("names failed"));

        Response response = callWithPooledEngine(() -> target.processNamesHeader("John Doe"));

        assertResponseWithoutEntity(response, Response.Status.INTERNAL_SERVER_ERROR);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processNamesHeader_severalAuthors_returns200WithTheirTeiAsText() throws Exception {
        List<Person> authors = Arrays
                .asList(person("<persName>John Doe</persName>"), person("<persName>Jane Smith</persName>"));
        when(engine.processAuthorsHeader("John Doe and Jane Smith")).thenReturn(authors);

        Response response = callWithPooledEngine(() -> target.processNamesHeader("John Doe\nand\tJane Smith"));

        assertOk(response, "<persName>John Doe</persName><persName>Jane Smith</persName>", TEXT_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        verify(engine).processAuthorsHeader("John Doe and Jane Smith");
    }

    @Test
    public void processNamesHeader_noAuthor_returns204() throws Exception {
        when(engine.processAuthorsHeader("nobody")).thenReturn(Collections.emptyList());

        Response response = callWithPooledEngine(() -> target.processNamesHeader("nobody"));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processNamesHeader_nullResult_returns204() throws Exception {
        when(engine.processAuthorsHeader("nobody")).thenReturn(null);

        Response response = callWithPooledEngine(() -> target.processNamesHeader("nobody"));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
    }

    // names in citation

    @Test
    public void processNamesCitation_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> target.processNamesCitation("J. Doe"));

        assertPoolExhausted(response);
    }

    @Test
    public void processNamesCitation_engineThrows_returns500WithoutEntity() throws Exception {
        when(engine.processAuthorsCitation("J. Doe")).thenThrow(new IllegalStateException("names failed"));

        Response response = callWithPooledEngine(() -> target.processNamesCitation("J. Doe"));

        assertResponseWithoutEntity(response, Response.Status.INTERNAL_SERVER_ERROR);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processNamesCitation_severalAuthors_returns200WithTheirTeiAsText() throws Exception {
        List<Person> authors = Arrays
                .asList(person("<persName>J. Doe</persName>"), person("<persName>J. Smith</persName>"));
        when(engine.processAuthorsCitation("J. Doe, J. Smith")).thenReturn(authors);

        Response response = callWithPooledEngine(() -> target.processNamesCitation("J. Doe,\tJ. Smith"));

        assertOk(response, "<persName>J. Doe</persName><persName>J. Smith</persName>", TEXT_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        verify(engine).processAuthorsCitation("J. Doe, J. Smith");
    }

    @Test
    public void processNamesCitation_noAuthor_returns204() throws Exception {
        when(engine.processAuthorsCitation("nobody")).thenReturn(Collections.emptyList());

        Response response = callWithPooledEngine(() -> target.processNamesCitation("nobody"));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
    }

    // affiliations

    @Test
    public void processAffiliations_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> target.processAffiliations("Stanford University"));

        assertPoolExhausted(response);
    }

    @Test
    public void processAffiliations_engineThrows_returns500WithoutEntity() throws Exception {
        when(engine.processAffiliation("Stanford University")).thenThrow(new IllegalStateException("failed"));

        Response response = callWithPooledEngine(() -> target.processAffiliations("Stanford University"));

        assertResponseWithoutEntity(response, Response.Status.INTERNAL_SERVER_ERROR);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processAffiliations_oneAffiliation_returns200WithItsTeiAsText() throws Exception {
        Affiliation stanford = affiliation("Stanford University");
        when(engine.processAffiliation("Stanford University")).thenReturn(Collections.singletonList(stanford));

        Response response = callWithPooledEngine(() -> target.processAffiliations("Stanford University"));

        assertOk(response, Affiliation.toTEI(stanford, 0), TEXT_CONTENT_TYPE);
        assertThat((String) response.getEntity(), containsString("Stanford University"));
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processAffiliations_severalAffiliations_returns200WithTheirTeiInAnXmlElement() throws Exception {
        Affiliation stanford = affiliation("Stanford University");
        Affiliation mit = affiliation("MIT");
        when(engine.processAffiliation("Stanford University; MIT")).thenReturn(Arrays.asList(stanford, mit));

        Response response = callWithPooledEngine(() -> target.processAffiliations("Stanford University; MIT"));

        assertOk(
                response,
                "<xml>\n" + Affiliation.toTEI(stanford, 1) + Affiliation.toTEI(mit, 1) + "</xml>\n",
                TEXT_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processAffiliations_tabsInTheInput_areReplacedBySpacesAndLineBreaksKept() throws Exception {
        Affiliation stanford = affiliation("Stanford University");
        when(engine.processAffiliation("Stanford University\nCA USA")).thenReturn(Collections.singletonList(stanford));

        Response response = callWithPooledEngine(() -> target.processAffiliations("Stanford University\nCA\tUSA"));

        assertThat(response.getStatus(), is(Response.Status.OK.getStatusCode()));
        verify(engine).processAffiliation("Stanford University\nCA USA");
    }

    @Test
    public void processAffiliations_nullResult_returns204() throws Exception {
        when(engine.processAffiliation("nothing")).thenReturn(null);

        Response response = callWithPooledEngine(() -> target.processAffiliations("nothing"));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
    }

    // citation

    @Test
    public void processCitation_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(
                () -> target.processCitation(VALID_CITATION, config, ExpectedResponseType.XML));

        assertPoolExhausted(response);
    }

    @Test
    public void processCitation_engineThrows_returns500WithoutEntity() throws Exception {
        when(engine.processRawReference(VALID_CITATION, 0)).thenThrow(new IllegalStateException("citation failed"));

        Response response = callWithPooledEngine(
                () -> target.processCitation(VALID_CITATION, config, ExpectedResponseType.XML));

        assertResponseWithoutEntity(response, Response.Status.INTERNAL_SERVER_ERROR);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processCitation_xmlExpected_returns200WithTeiAsXml() throws Exception {
        GrobidAnalysisConfig consolidating = GrobidAnalysisConfig.builder().consolidateCitations(2).build();
        BiblioItem parsed = parsedItem();
        when(engine.processRawReference(VALID_CITATION, 2)).thenReturn(parsed);

        Response response = callWithPooledEngine(
                () -> target.processCitation(VALID_CITATION, consolidating, ExpectedResponseType.XML));

        assertOk(response, TEI_FRAGMENT, XML_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        verify(parsed).toTEI(-1, consolidating);
    }

    @Test
    public void processCitation_bibtexExpected_returns200WithBibTeX() throws Exception {
        BiblioItem parsed = parsedItem();
        when(engine.processRawReference(VALID_CITATION, 0)).thenReturn(parsed);

        Response response = callWithPooledEngine(
                () -> target.processCitation(VALID_CITATION, config, ExpectedResponseType.BIBTEX));

        assertOk(response, BIBTEX_FRAGMENT, BIBTEX_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        verify(parsed).toBibTeX("graff2002", config);
    }

    @Test
    public void processCitation_citationNotParsed_returns204() throws Exception {
        when(engine.processRawReference(EMPTY_CITATION, 0)).thenReturn(null);

        Response response = callWithPooledEngine(
                () -> target.processCitation(EMPTY_CITATION, config, ExpectedResponseType.BIBTEX));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
    }

    // citation list

    @Test
    public void processCitationList_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(
                () -> target.processCitationList(Arrays.asList(VALID_CITATION), config, ExpectedResponseType.XML));

        assertPoolExhausted(response);
    }

    @Test
    public void processCitationList_engineThrows_returns500WithoutEntity() throws Exception {
        List<String> citations = Arrays.asList(VALID_CITATION);
        when(engine.processRawReferences(citations, 0)).thenThrow(new IllegalStateException("citations failed"));

        Response response = callWithPooledEngine(
                () -> target.processCitationList(citations, config, ExpectedResponseType.XML));

        assertResponseWithoutEntity(response, Response.Status.INTERNAL_SERVER_ERROR);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processCitationList_xmlExpected_returns200WithTeiListAsXml() throws Exception {
        GrobidAnalysisConfig consolidating = GrobidAnalysisConfig.builder().consolidateCitations(1).build();
        List<String> citations = Arrays.asList(VALID_CITATION, EMPTY_CITATION);
        BiblioItem parsed = parsedItem();
        when(engine.processRawReferences(citations, 1)).thenReturn(Arrays.asList(parsed, null));

        Response response = callWithPooledEngine(
                () -> target.processCitationList(citations, consolidating, ExpectedResponseType.XML));

        assertOk(
                response,
                "<TEI xmlns=\"http://www.tei-c.org/ns/1.0\" xmlns:xlink=\"http://www.w3.org/1999/xlink\" "
                        + "\n xmlns:mml=\"http://www.w3.org/1998/Math/MathML\">\n"
                        + "\t<teiHeader/>\n\t<text>\n\t\t<front/>\n\t\t<body/>\n\t\t<back>\n\t\t\t<div>\n"
                        + "\t\t\t\t<listBibl>\n"
                        + TEI_FRAGMENT
                        + "\t\t\t\t\t<biblStruct xml:id=\"b1\"/>\n"
                        + "\t\t\t\t</listBibl>\n\t\t\t</div>\n\t\t</back>\n\t</text>\n</TEI>\n",
                XML_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        verify(parsed).toTEI(0, consolidating);
    }

    @Test
    public void processCitationList_bibtexExpected_returns200WithOneBibTeXEntryPerCitation() throws Exception {
        List<String> citations = Arrays.asList(EMPTY_CITATION, VALID_CITATION);
        BiblioItem parsed = parsedItem();
        when(engine.processRawReferences(citations, 0)).thenReturn(Arrays.asList(null, parsed));

        Response response = callWithPooledEngine(
                () -> target.processCitationList(citations, config, ExpectedResponseType.BIBTEX));

        assertOk(response, "@misc{b0,\n}\n" + BIBTEX_FRAGMENT, BIBTEX_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
        verify(parsed).toBibTeX("graff2002", config);
    }

    @Test
    public void processCitationList_noItem_returns204() throws Exception {
        List<String> citations = Collections.emptyList();
        when(engine.processRawReferences(citations, 0)).thenReturn(new ArrayList<>());

        Response response = callWithPooledEngine(
                () -> target.processCitationList(citations, config, ExpectedResponseType.XML));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processCitationList_nullResult_returns204() throws Exception {
        List<String> citations = Arrays.asList(VALID_CITATION);
        when(engine.processRawReferences(citations, 0)).thenReturn(null);

        Response response = callWithPooledEngine(
                () -> target.processCitationList(citations, config, ExpectedResponseType.BIBTEX));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
    }

    // patent citations in a text

    @Test
    public void processCitationPatentTXT_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(() -> target.processCitationPatentTXT("see EP 1 234 567", 1, true));

        assertPoolExhausted(response);
    }

    @Test
    public void processCitationPatentTXT_engineThrows_returns500WithoutEntity() throws Exception {
        when(engine.processAllCitationsInPatent(eq("see EP 1 234 567"), anyList(), anyList(), eq(1), eq(true)))
                .thenThrow(new IllegalStateException("patent failed"));

        Response response = callWithPooledEngine(() -> target.processCitationPatentTXT("see EP 1 234 567", 1, true));

        assertResponseWithoutEntity(response, Response.Status.INTERNAL_SERVER_ERROR);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processCitationPatentTXT_result_returns200WithTeiAsXml() throws Exception {
        when(engine.processAllCitationsInPatent(eq("see EP 1 234 567"), anyList(), anyList(), eq(2), eq(false)))
                .thenReturn("<TEI/>");

        Response response = callWithPooledEngine(() -> target.processCitationPatentTXT("see\tEP 1 234 567", 2, false));

        assertOk(response, "<TEI/>", XML_CONTENT_TYPE);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processCitationPatentTXT_nullResult_returns204() throws Exception {
        when(engine.processAllCitationsInPatent(eq("nothing cited"), anyList(), anyList(), eq(0), eq(false)))
                .thenReturn(null);

        Response response = callWithPooledEngine(() -> target.processCitationPatentTXT("nothing cited", 0, false));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
    }

    // funding and acknowledgement

    @Test
    public void processFundingAcknowledgement_poolExhausted_returns503() throws Exception {
        Response response = callWithExhaustedPool(
                () -> target.processFundingAcknowledgement("Funded by ANR.", true, false));

        assertPoolExhausted(response);
    }

    @Test
    public void processFundingAcknowledgement_engineThrows_returns500WithoutEntity() throws Exception {
        when(engine.processFundingAcknowledgement(eq("Funded by ANR."), any(GrobidAnalysisConfig.class)))
                .thenThrow(new IllegalStateException("funding failed"));

        Response response = callWithPooledEngine(
                () -> target.processFundingAcknowledgement("Funded by ANR.", true, false));

        assertResponseWithoutEntity(response, Response.Status.INTERNAL_SERVER_ERROR);
        assertEngineBorrowedAndReturnedOnce();
    }

    @Test
    public void processFundingAcknowledgement_result_returns200WithTheEngineOutput() throws Exception {
        when(engine.processFundingAcknowledgement(eq("Funded by ANR grant 42."), any(GrobidAnalysisConfig.class)))
                .thenReturn("<div><p>Funded by <rs type=\"funder\">ANR</rs> grant 42.</p></div>");

        Response response = callWithPooledEngine(
                () -> target.processFundingAcknowledgement("Funded by ANR\tgrant 42.", true, false));

        // the Content-Type header is not asserted: it says JSON while the engine returns TEI XML or the raw text
        assertThat(response.getStatus(), is(Response.Status.OK.getStatusCode()));
        assertThat(response.getEntity(), is("<div><p>Funded by <rs type=\"funder\">ANR</rs> grant 42.</p></div>"));
        assertEngineBorrowedAndReturnedOnce();
        ArgumentCaptor<GrobidAnalysisConfig> analysisConfig = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(engine).processFundingAcknowledgement(eq("Funded by ANR grant 42."), analysisConfig.capture());
        assertThat(analysisConfig.getValue().isGenerateTeiIds(), is(true));
        assertThat(analysisConfig.getValue().isWithSentenceSegmentation(), is(false));
    }

    @Test
    public void processFundingAcknowledgement_segmentSentencesOnly_configuresTheEngineAccordingly() throws Exception {
        when(engine.processFundingAcknowledgement(eq("Funded by ANR."), any(GrobidAnalysisConfig.class)))
                .thenReturn("<div/>");

        callWithPooledEngine(() -> target.processFundingAcknowledgement("Funded by ANR.", false, true));

        ArgumentCaptor<GrobidAnalysisConfig> analysisConfig = ArgumentCaptor.forClass(GrobidAnalysisConfig.class);
        verify(engine).processFundingAcknowledgement(eq("Funded by ANR."), analysisConfig.capture());
        assertThat(analysisConfig.getValue().isGenerateTeiIds(), is(false));
        assertThat(analysisConfig.getValue().isWithSentenceSegmentation(), is(true));
    }

    @Test
    public void processFundingAcknowledgement_nullResult_returns204() throws Exception {
        when(engine.processFundingAcknowledgement(eq("nothing"), any(GrobidAnalysisConfig.class))).thenReturn(null);

        Response response = callWithPooledEngine(() -> target.processFundingAcknowledgement("nothing", false, false));

        assertResponseWithoutEntity(response, Response.Status.NO_CONTENT);
        assertEngineBorrowedAndReturnedOnce();
    }

    // test data

    private static Date date(String tei) {
        Date date = mock(Date.class);
        when(date.toTEI()).thenReturn(tei);
        return date;
    }

    private static Person person(String tei) {
        Person person = mock(Person.class);
        when(person.toTEI(false)).thenReturn(tei);
        return person;
    }

    private static Affiliation affiliation(String institution) {
        Affiliation affiliation = new Affiliation();
        affiliation.addInstitution(institution);
        return affiliation;
    }

    // engine pool

    /**
     * Runs the call with an engine pool that hands out {@link #engine} and records in
     * {@link #returnedEngines} what is given back to it.
     */
    private Response callWithPooledEngine(Callable<Response> call) throws Exception {
        return callWithPool(call, false);
    }

    /**
     * Runs the call with an engine pool that has no engine left within the configured time.
     */
    private Response callWithExhaustedPool(Callable<Response> call) throws Exception {
        return callWithPool(call, true);
    }

    private Response callWithPool(Callable<Response> call, boolean exhausted) throws Exception {
        try (MockedStatic<Engine> engineStatic = Mockito.mockStatic(Engine.class);
                MockedStatic<GrobidPoolingFactory> poolingFactory = Mockito.mockStatic(GrobidPoolingFactory.class)) {
            engineStatic.when(() -> Engine.getEngine(true)).thenAnswer(invocation -> {
                engineRequests++;
                if (exhausted) {
                    throw new NoSuchElementException();
                }
                return engine;
            });
            poolingFactory.when(() -> GrobidPoolingFactory.returnEngine(any())).thenAnswer(invocation -> {
                returnedEngines.add(invocation.getArgument(0));
                return null;
            });

            return call.call();
        }
    }

    // assertions

    private static void assertOk(Response response, String entity, String contentType) {
        assertThat(response.getStatus(), is(Response.Status.OK.getStatusCode()));
        assertThat(response.getEntity(), is(entity));
        assertThat(response.getHeaderString(HttpHeaders.CONTENT_TYPE), is(contentType));
    }

    private static void assertResponseWithoutEntity(Response response, Response.Status status) {
        assertThat(response.getStatus(), is(status.getStatusCode()));
        assertThat(response.getEntity(), is(nullValue()));
        assertThat(response.getHeaderString(HttpHeaders.CONTENT_TYPE), is(nullValue()));
    }

    /**
     * A 503 without entity: no engine was obtained, so none is used nor given back.
     */
    private void assertPoolExhausted(Response response) {
        assertResponseWithoutEntity(response, Response.Status.SERVICE_UNAVAILABLE);
        assertThat(engineRequests, is(1));
        assertThat(returnedEngines, is(empty()));
        verifyNoInteractions(engine);
    }

    private void assertEngineBorrowedAndReturnedOnce() {
        assertThat(engineRequests, is(1));
        assertThat(returnedEngines, contains(engine));
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        int from = 0;
        while ((from = haystack.indexOf(needle, from)) >= 0) {
            count++;
            from += needle.length();
        }
        return count;
    }

    private BiblioItem parsedItem() {
        BiblioItem parsed = mock(BiblioItem.class);
        when(parsed.toTEI(anyInt(), any(GrobidAnalysisConfig.class))).thenReturn(TEI_FRAGMENT);
        when(parsed.generateBibTeXKey()).thenReturn("graff2002");
        when(parsed.toBibTeX(any(), any(GrobidAnalysisConfig.class))).thenReturn(BIBTEX_FRAGMENT);
        return parsed;
    }

    private Response processCitationList(
            List<String> citations,
            List<BiblioItem> parsedItems,
            ExpectedResponseType responseType) throws Exception {
        Engine engine = mock(Engine.class);
        when(engine.processRawReferences(citations, config.getConsolidateCitations())).thenReturn(parsedItems);

        try (MockedStatic<Engine> engineStatic = Mockito.mockStatic(Engine.class);
                MockedStatic<GrobidPoolingFactory> poolingFactory = Mockito.mockStatic(GrobidPoolingFactory.class)) {
            engineStatic.when(() -> Engine.getEngine(true)).thenReturn(engine);
            poolingFactory.when(() -> GrobidPoolingFactory.returnEngine(engine)).thenAnswer(invocation -> null);

            return target.processCitationList(citations, config, responseType);
        }
    }
}
