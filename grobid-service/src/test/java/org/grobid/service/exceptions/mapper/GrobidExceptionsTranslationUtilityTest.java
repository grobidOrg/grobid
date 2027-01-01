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
package org.grobid.service.exceptions.mapper;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.CoreMatchers.startsWith;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.contains;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.slf4j.MDC;

import org.grobid.core.exceptions.GrobidExceptionStatus;
import org.grobid.service.exceptions.GrobidServiceException;

public class GrobidExceptionsTranslationUtilityTest {

    private static final String[] MDC_KEYS = {
            "ExceptionName", "StringErrorCode", "StatusCode", "ReasonPhrase", "StatusFamily", "StackTrace",
            "correlationId"
    };

    private GrobidExceptionsTranslationUtility target;

    @Before
    public void setUp() {
        target = new GrobidExceptionsTranslationUtility();
        removeMdcKeys();
    }

    @After
    public void tearDown() {
        removeMdcKeys();
    }

    private static void removeMdcKeys() {
        for (String key : MDC_KEYS) {
            MDC.remove(key);
        }
    }

    @Test
    public void getExceptionName_noCause_returnsClassOfTheException() {
        String name = target.getExceptionName(new IllegalArgumentException("bad"));

        assertThat(name, is("java.lang.IllegalArgumentException"));
    }

    @Test
    public void getExceptionName_withCause_returnsClassOfTheDirectCause() {
        Throwable exception = new RuntimeException("top", new IllegalStateException("middle", new IOException("root")));

        String name = target.getExceptionName(exception);

        assertThat(name, is("java.lang.IllegalStateException"));
    }

    @Test
    public void getExceptionDescriptions_noMessage_returnsClassNameOnly() {
        List<String> descriptions = target
                .getExceptionDescriptions(new IllegalStateException(), Response.Status.INTERNAL_SERVER_ERROR);

        assertThat(descriptions, contains("java.lang.IllegalStateException"));
    }

    @Test
    public void getExceptionDescriptions_withMessage_returnsClassNameColonMessage() {
        List<String> descriptions = target
                .getExceptionDescriptions(new IllegalStateException("it broke"), Response.Status.INTERNAL_SERVER_ERROR);

        assertThat(descriptions, contains("java.lang.IllegalStateException:it broke"));
    }

    @Test
    public void getExceptionDescriptions_causeChain_returnsOneDescriptionPerThrowableFromTopToRoot() {
        Throwable exception = new RuntimeException("top", new IllegalStateException("middle", new IOException("root")));

        List<String> descriptions = target.getExceptionDescriptions(exception, Response.Status.BAD_REQUEST);

        assertThat(
                descriptions,
                contains(
                        "java.lang.RuntimeException:top",
                        "java.lang.IllegalStateException:middle",
                        "java.io.IOException:root"));
    }

    @Test
    public void getExceptionDescriptions_chainOfFive_returnsAllFive() {
        List<String> descriptions = target.getExceptionDescriptions(chain(5), Response.Status.BAD_REQUEST);

        assertThat(
                descriptions,
                contains(
                        "java.lang.RuntimeException:level 1",
                        "java.lang.RuntimeException:level 2",
                        "java.lang.RuntimeException:level 3",
                        "java.lang.RuntimeException:level 4",
                        "java.lang.RuntimeException:level 5"));
    }

    @Test
    public void getExceptionDescriptions_chainLongerThanFive_stopsAfterFive() {
        List<String> descriptions = target.getExceptionDescriptions(chain(8), Response.Status.BAD_REQUEST);

        assertThat(
                descriptions,
                contains(
                        "java.lang.RuntimeException:level 1",
                        "java.lang.RuntimeException:level 2",
                        "java.lang.RuntimeException:level 3",
                        "java.lang.RuntimeException:level 4",
                        "java.lang.RuntimeException:level 5"));
    }

    @Test
    public void getExceptionDescriptions_cyclicCauses_stopsAfterFive() {
        RuntimeException first = new RuntimeException("first");
        RuntimeException second = new RuntimeException("second", first);
        first.initCause(second);

        List<String> descriptions = target.getExceptionDescriptions(first, Response.Status.BAD_REQUEST);

        assertThat(
                descriptions,
                contains(
                        "java.lang.RuntimeException:first",
                        "java.lang.RuntimeException:second",
                        "java.lang.RuntimeException:first",
                        "java.lang.RuntimeException:second",
                        "java.lang.RuntimeException:first"));
    }

    @Test
    public void buildJson_allFields_returnsThemInOrder() {
        String json = target.buildJson(
                "java.io.IOException",
                Arrays.asList("first line", "second line"),
                Response.Status.BAD_REQUEST,
                GrobidExceptionStatus.BAD_INPUT_DATA,
                "http://localhost:8070/api/processHeaderDocument");

        assertThat(
                json,
                is(
                        "{\"type\":\"java.io.IOException\","
                                + "\"description\":\"first line\\nsecond line\","
                                + "\"code\":400,"
                                + "\"requestUri\":\"http://localhost:8070/api/processHeaderDocument\","
                                + "\"grobidExceptionStatus\":\"BAD_INPUT_DATA\"}"));
    }

    @Test
    public void buildJson_noGrobidStatusNoUriNoCorrelationId_leavesOptionalFieldsOutAndUriNull() throws Exception {
        String json = target.buildJson(
                "java.io.IOException",
                Collections.singletonList("only line"),
                Response.Status.SERVICE_UNAVAILABLE,
                null,
                null);

        JsonNode root = new ObjectMapper().readTree(json);
        assertThat(root.size(), is(4));
        assertThat(root.get("type").asText(), is("java.io.IOException"));
        assertThat(root.get("description").asText(), is("only line"));
        assertThat(root.get("code").asInt(), is(503));
        assertThat(root.get("requestUri").isNull(), is(true));
        assertThat(root.has("correlationId"), is(false));
        assertThat(root.has("grobidExceptionStatus"), is(false));
    }

    @Test
    public void buildJson_noDescriptions_returnsEmptyDescription() throws Exception {
        String json = target.buildJson(
                "java.io.IOException",
                Collections.emptyList(),
                Response.Status.INTERNAL_SERVER_ERROR,
                null,
                null);

        JsonNode root = new ObjectMapper().readTree(json);
        assertThat(root.get("description").asText(), is(""));
        assertThat(root.get("code").asInt(), is(500));
    }

    @Test
    public void buildJson_correlationIdInMdc_addsIt() throws Exception {
        MDC.put("correlationId", "abc-123");

        String json = target.buildJson(
                "java.io.IOException",
                Collections.singletonList("only line"),
                Response.Status.CONFLICT,
                GrobidExceptionStatus.TIMEOUT,
                null);

        JsonNode root = new ObjectMapper().readTree(json);
        assertThat(root.get("correlationId").asText(), is("abc-123"));
        assertThat(root.get("grobidExceptionStatus").asText(), is("TIMEOUT"));
        assertThat(root.get("code").asInt(), is(409));
    }

    @Test
    public void buildJson_descriptionWithQuotesAndNonAscii_isEscapedAsValidJson() throws Exception {
        String description = "Unexpected \"token\" \\ in <title> für Ünïcode";

        String json = target.buildJson(
                "java.io.IOException",
                Collections.singletonList(description),
                Response.Status.BAD_REQUEST,
                null,
                null);

        assertThat(new ObjectMapper().readTree(json).get("description").asText(), is(description));
    }

    @Test
    public void fillMdc_exceptionAndStatus_setsTheFiveKeys() {
        target.fillMdc(new IllegalStateException("it broke"), Response.Status.NOT_FOUND);

        assertThat(MDC.get("ExceptionName"), is("java.lang.IllegalStateException"));
        assertThat(MDC.get("StatusCode"), is("404"));
        assertThat(MDC.get("ReasonPhrase"), is("Not Found"));
        assertThat(MDC.get("StatusFamily"), is("CLIENT_ERROR"));
        assertThat(MDC.get("StackTrace"), startsWith("java.lang.IllegalStateException: it broke"));
        assertThat(MDC.get("StackTrace"), containsString("at " + getClass().getName()));
    }

    @Test
    public void fillMdc_exceptionWithCause_usesTheCauseAsExceptionName() {
        target.fillMdc(new RuntimeException("top", new IOException("root")), Response.Status.INTERNAL_SERVER_ERROR);

        assertThat(MDC.get("ExceptionName"), is("java.io.IOException"));
        assertThat(MDC.get("StatusCode"), is("500"));
        assertThat(MDC.get("ReasonPhrase"), is("Internal Server Error"));
        assertThat(MDC.get("StatusFamily"), is("SERVER_ERROR"));
        assertThat(MDC.get("StackTrace"), startsWith("java.lang.RuntimeException: top"));
        assertThat(MDC.get("StackTrace"), containsString("Caused by: java.io.IOException: root"));
    }

    @Test
    public void cleanMdc_afterFillMdc_removesTheKeysAndKeepsTheOthers() {
        MDC.put("correlationId", "abc-123");
        MDC.put("StringErrorCode", "E42");
        target.fillMdc(new IllegalStateException("it broke"), Response.Status.NOT_FOUND);

        target.cleanMdc();

        assertThat(MDC.get("ExceptionName"), is(nullValue()));
        assertThat(MDC.get("StringErrorCode"), is(nullValue()));
        assertThat(MDC.get("StatusCode"), is(nullValue()));
        assertThat(MDC.get("ReasonPhrase"), is(nullValue()));
        assertThat(MDC.get("StatusFamily"), is(nullValue()));
        assertThat(MDC.get("StackTrace"), is(nullValue()));
        assertThat(MDC.get("correlationId"), is("abc-123"));
    }

    @Test
    public void processException_simpleException_returnsJsonResponseWithTheStatus() throws Exception {
        Response response = target.processException(new IllegalStateException("it broke"), Response.Status.CONFLICT);

        assertThat(response.getStatus(), is(409));
        assertThat(response.getMediaType(), is(MediaType.APPLICATION_JSON_TYPE));
        assertThat(
                (String) response.getEntity(),
                is(
                        "{\"type\":\"java.lang.IllegalStateException\","
                                + "\"description\":\"java.lang.IllegalStateException:it broke\","
                                + "\"code\":409,"
                                + "\"requestUri\":null}"));
    }

    @Test
    public void processException_exceptionWithCause_reportsCauseAsTypeAndWholeChainAsDescription() throws Exception {
        Throwable exception = new RuntimeException("top", new IOException("root"));

        Response response = target.processException(exception, Response.Status.INTERNAL_SERVER_ERROR);

        assertThat(response.getStatus(), is(500));
        assertThat(response.getMediaType(), is(MediaType.APPLICATION_JSON_TYPE));
        JsonNode root = new ObjectMapper().readTree((String) response.getEntity());
        assertThat(root.get("type").asText(), is("java.io.IOException"));
        assertThat(root.get("description").asText(), is("java.lang.RuntimeException:top\njava.io.IOException:root"));
        assertThat(root.get("code").asInt(), is(500));
        assertThat(root.get("requestUri").isNull(), is(true));
        assertThat(root.has("grobidExceptionStatus"), is(false));
    }

    @Test
    public void processException_grobidServiceException_usesTheGivenStatusAndTheExceptionMessage() throws Exception {
        GrobidServiceException exception = new GrobidServiceException("No engine", Response.Status.SERVICE_UNAVAILABLE);

        Response response = target.processException(exception, exception.getResponseCode());

        assertThat(response.getStatus(), is(503));
        JsonNode root = new ObjectMapper().readTree((String) response.getEntity());
        assertThat(root.get("type").asText(), is("org.grobid.service.exceptions.GrobidServiceException"));
        assertThat(
                root.get("description").asText(),
                is("org.grobid.service.exceptions.GrobidServiceException:" + exception.getMessage()));
        assertThat(root.get("description").asText(), containsString("No engine"));
        assertThat(root.get("code").asInt(), is(503));
    }

    @Test
    public void processException_correlationIdInMdc_addsItToTheBody() throws Exception {
        MDC.put("correlationId", "abc-123");

        Response response = target.processException(new IllegalStateException("it broke"), Response.Status.BAD_REQUEST);

        JsonNode root = new ObjectMapper().readTree((String) response.getEntity());
        assertThat(root.get("correlationId").asText(), is("abc-123"));
    }

    @Test
    public void processException_anyException_leavesNoErrorKeysInMdcButKeepsCorrelationId() {
        MDC.put("correlationId", "abc-123");

        target.processException(new IllegalStateException("it broke"), Response.Status.BAD_REQUEST);

        assertThat(MDC.get("ExceptionName"), is(nullValue()));
        assertThat(MDC.get("StatusCode"), is(nullValue()));
        assertThat(MDC.get("ReasonPhrase"), is(nullValue()));
        assertThat(MDC.get("StatusFamily"), is(nullValue()));
        assertThat(MDC.get("StackTrace"), is(nullValue()));
        assertThat(MDC.get("correlationId"), is("abc-123"));
    }

    /**
     * A chain of the given number of exceptions, "level 1" being the top one.
     */
    private static Throwable chain(int length) {
        Throwable current = null;
        for (int level = length; level >= 1; level--) {
            current = new RuntimeException("level " + level, current);
        }
        return current;
    }
}
