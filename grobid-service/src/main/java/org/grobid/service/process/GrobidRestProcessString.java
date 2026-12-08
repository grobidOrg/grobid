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

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;

import com.google.inject.Singleton;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.Response.Status;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.grobid.core.data.Affiliation;
import org.grobid.core.data.BibDataSet;
import org.grobid.core.data.BiblioItem;
import org.grobid.core.data.Date;
import org.grobid.core.data.PatentItem;
import org.grobid.core.data.Person;
import org.grobid.core.engines.Engine;
import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.factory.GrobidPoolingFactory;
import org.grobid.service.util.BibTexMediaType;
import org.grobid.service.util.ExpectedResponseType;
import org.grobid.service.util.GrobidRestUtils;

/**
 *
 * Web services consuming String
 *
 */
@Singleton
public class GrobidRestProcessString {

    private static final Logger LOGGER = LoggerFactory.getLogger(GrobidRestProcessString.class);

    @Inject
    public GrobidRestProcessString() {

    }

    /**
     * The processing specific to a service, once an engine is borrowed.
     */
    @FunctionalInterface
    private interface EngineProcessing {
        Response process(Engine engine) throws Exception;
    }

    /**
     * Skeleton shared by the services: borrow an engine, run the processing and map the failures to a
     * response. Whatever happens, the engine goes back to the pool.
     */
    private Response processWithEngine(EngineProcessing processing) {
        LOGGER.debug(methodLogIn());
        Response response;
        Engine engine = null;
        try {
            engine = Engine.getEngine(true);
            response = processing.process(engine);
        } catch (NoSuchElementException nseExp) {
            LOGGER.error("Could not get an engine from the pool within configured time. Sending service unavailable.");
            response = Response.status(Status.SERVICE_UNAVAILABLE).build();
        } catch (Exception e) {
            LOGGER.error("An unexpected exception occurs. ", e);
            response = Response.status(Status.INTERNAL_SERVER_ERROR).build();
        } finally {
            if (engine != null) {
                GrobidPoolingFactory.returnEngine(engine);
            }
        }
        LOGGER.debug(methodLogOut());
        return response;
    }

    /**
     * Parse a raw date and return the corresponding normalized date.
     *
     * @param date raw date string
     * @return a response object containing the structured xml representation of
     *         the date
     */
    public Response processDate(String date) {
        LOGGER.debug(">> set raw date for stateless service'...");
        return processWithEngine(engine -> {
            List<Date> dates = engine.processDate(date.replaceAll("\\n", " ").replaceAll("\\t", " "));
            StringBuilder retVal = new StringBuilder();
            if (dates != null) {
                for (Date theDate : dates) {
                    retVal.append(theDate.toTEI());
                }
            }

            return GrobidRestUtils.textResponse(retVal.toString(), MediaType.TEXT_PLAIN);
        });
    }

    /**
     * Parse a raw sequence of names from a header section and return the
     * corresponding normalized authors.
     *
     * @param names string of the raw sequence of header authors
     * @return a response object containing the structured xml representation of
     *         the authors
     */
    public Response processNamesHeader(String names) {
        LOGGER.debug(">> set raw header author sequence for stateless service'...");
        return processWithEngine(engine -> {
            List<Person> authors = engine
                    .processAuthorsHeader(names.replaceAll("\\n", " ").replaceAll("\\t", " "));
            StringBuilder retVal = new StringBuilder();
            if (authors != null) {
                for (Person person : authors) {
                    retVal.append(person.toTEI(false));
                }
            }

            return GrobidRestUtils.textResponse(retVal.toString(), MediaType.TEXT_PLAIN);
        });
    }

    /**
     * Parse a raw sequence of names from a header section and return the
     * corresponding normalized authors.
     *
     * @param names string of the raw sequence of header authors.
     * @return a response object containing the structured xml representation of
     *         the authors
     */
    public Response processNamesCitation(String names) {
        LOGGER.debug(">> set raw citation author sequence for stateless service'...");
        return processWithEngine(engine -> {
            List<Person> authors = engine
                    .processAuthorsCitation(names.replaceAll("\\n", " ").replaceAll("\\t", " "));
            StringBuilder retVal = new StringBuilder();
            if (authors != null) {
                for (Person person : authors) {
                    retVal.append(person.toTEI(false));
                }
            }

            return GrobidRestUtils.textResponse(retVal.toString(), MediaType.TEXT_PLAIN);
        });
    }

    /**
     * Parse a raw sequence of affiliations and return the corresponding
     * normalized affiliations with address.
     *
     * @param affiliation of the raw sequence of affiliation+address
     * @return a response object containing the structured xml representation of
     *         the affiliation
     */
    public Response processAffiliations(String affiliation) {
        LOGGER.debug(">> set raw affiliation + address blocks for stateless service'...");
        return processWithEngine(engine -> {
            List<Affiliation> affiliationList = engine.processAffiliation(affiliation.replaceAll("\\t", " "));
            StringBuilder retVal = new StringBuilder();
            if (affiliationList != null) {
                if (affiliationList.size() == 1) {
                    retVal.append(Affiliation.toTEI(affiliationList.get(0), 0));
                } else {
                    retVal.append("<xml>\n");
                    for (Affiliation affi : affiliationList) {
                        retVal.append(Affiliation.toTEI(affi, 1));
                    }
                    retVal.append("</xml>\n");
                }
            }

            return GrobidRestUtils.textResponse(retVal.toString(), MediaType.TEXT_PLAIN);
        });
    }

    /**
     * Parse a raw reference string and return the corresponding
     * structured reference affiliations in the requested format.
     *
     * @param citation
     *			string of the raw reference
     * @param expectedResponseType
     *            states which media type the caller expected (xml tei or bibtex)
     * @return a response object containing the structured representation of
     *         the reference
     */
    public Response processCitation(
            String citation,
            GrobidAnalysisConfig config,
            ExpectedResponseType expectedResponseType) {
        return processWithEngine(engine -> {
            BiblioItem biblioItem = engine.processRawReference(citation, config.getConsolidateCitations());

            if (biblioItem == null) {
                return Response.status(Status.NO_CONTENT).build();
            } else if (expectedResponseType == ExpectedResponseType.BIBTEX) {
                return GrobidRestUtils.okResponse(
                        biblioItem.toBibTeX(biblioItem.generateBibTeXKey(), config),
                        BibTexMediaType.MEDIA_TYPE);
            } else {
                return GrobidRestUtils.okResponse(biblioItem.toTEI(-1, config), MediaType.APPLICATION_XML);
            }
        });
    }

    /**
     * Parse a list of raw sequence of reference strings and return the corresponding
     * normalized bilbiographical objects in the same order and in the requested format
     *
     * @param citation
     *			list of strings of the raw sequence of reference strings
     * @param expectedResponseType
     *            states which media type the caller expected (xml tei or bibtex)
     * @return a response object containing the structured representation of
     *         the references
     */
    public Response processCitationList(
            List<String> citations,
            GrobidAnalysisConfig config,
            ExpectedResponseType expectedResponseType) {
        return processWithEngine(engine -> {
            List<BiblioItem> biblioItems = engine.processRawReferences(citations, config.getConsolidateCitations());

            if (biblioItems == null || biblioItems.size() == 0) {
                return Response.status(Status.NO_CONTENT).build();
            } else if (expectedResponseType == ExpectedResponseType.BIBTEX) {
                StringBuilder responseContent = new StringBuilder();
                int n = 0;
                for (BiblioItem biblioItem : biblioItems) {
                    if (biblioItem == null) {
                        // Keep output length aligned with input so clients can zip lists.
                        responseContent.append("@misc{b").append(n).append(",\n}\n");
                    } else {
                        responseContent.append(biblioItem.toBibTeX(biblioItem.generateBibTeXKey(), config));
                    }
                    n++;
                }
                return GrobidRestUtils.okResponse(responseContent.toString(), BibTexMediaType.MEDIA_TYPE);
            } else {
                StringBuilder responseContent = new StringBuilder();
                // add some TEI envelop
                responseContent.append(
                        "<TEI xmlns=\"http://www.tei-c.org/ns/1.0\" "
                                +
                                "xmlns:xlink=\"http://www.w3.org/1999/xlink\" "
                                +
                                "\n xmlns:mml=\"http://www.w3.org/1998/Math/MathML\">\n");
                responseContent.append(
                        "\t<teiHeader/>\n\t<text>\n\t\t<front/>\n\t\t"
                                +
                                "<body/>\n\t\t<back>\n\t\t\t<div>\n\t\t\t\t<listBibl>\n");
                int n = 0;
                for (BiblioItem biblioItem : biblioItems) {
                    if (biblioItem == null) {
                        // Keep output length aligned with input so clients can zip lists.
                        responseContent.append("\t\t\t\t\t<biblStruct xml:id=\"b").append(n).append("\"/>\n");
                    } else {
                        responseContent.append(biblioItem.toTEI(n, config));
                    }
                    n++;
                }
                responseContent.append("\t\t\t\t</listBibl>\n\t\t\t</div>\n\t\t</back>\n\t</text>\n</TEI>\n");
                return GrobidRestUtils.okResponse(responseContent.toString(), MediaType.APPLICATION_XML);
            }
        });
    }

    /**
     * Parse a patent description text and return the extracted and parsed patent and non-patent citations.
     *
     * @param text
     *            string of the patent description text to be processed
     * @param consolidate
     *            consolidation parameter for the non patent extracted and parsed citation
     *
     * @return a response object containing the structured xml representation of
     *         the affiliation
     */
    public Response processCitationPatentTXT(String text, int consolidate, boolean includeRawCitations) {
        return processWithEngine(engine -> {
            List<PatentItem> patents = new ArrayList<PatentItem>();
            List<BibDataSet> articles = new ArrayList<BibDataSet>();
            String result = engine.processAllCitationsInPatent(
                    text.replaceAll("\\t", " "),
                    articles,
                    patents,
                    consolidate,
                    includeRawCitations);

            if (result == null) {
                return Response.status(Status.NO_CONTENT).build();
            } else {
                return GrobidRestUtils.okResponse(result, MediaType.APPLICATION_XML);
            }
        });
    }

    /**
     * Parse a text corresponding to an acknowledgement and or funding section and return the extracted
     * entities: funding, person, organization, project name.
     *
     * @param text
     *            string of the patent description text to be processed
     *
     * @return a response object containing the JSON representation of
     *         the acknowledgement / funding section
     */
    public Response processFundingAcknowledgement(String text, boolean generateIDs, boolean segmentSentences) {
        return processWithEngine(engine -> {
            String cleanedText = text.replaceAll("\\t", " ");
            // starts conversion process
            GrobidAnalysisConfig config = GrobidAnalysisConfig.builder()
                    .generateTeiIds(generateIDs)
                    .withSentenceSegmentation(segmentSentences)
                    .build();

            String result = engine.processFundingAcknowledgement(cleanedText, config);

            if (result == null) {
                return Response.status(Status.NO_CONTENT).build();
            } else {
                return GrobidRestUtils.okResponse(result, MediaType.APPLICATION_JSON);
            }
        });
    }

    public String methodLogIn() {
        return ">> "
                + GrobidRestProcessString.class.getName()
                + "."
                + Thread.currentThread().getStackTrace()[1].getMethodName();
    }

    public String methodLogOut() {
        return "<< "
                + GrobidRestProcessString.class.getName()
                + "."
                + Thread.currentThread().getStackTrace()[1].getMethodName();
    }

}
