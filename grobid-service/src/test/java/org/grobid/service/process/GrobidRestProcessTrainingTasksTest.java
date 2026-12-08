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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import jakarta.ws.rs.core.Response;
import org.apache.commons.io.FileUtils;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import org.grobid.core.utilities.GrobidProperties;

public class GrobidRestProcessTrainingTasksTest {

    private GrobidRestProcessTraining target;
    private final List<File> tokenDirectories = new ArrayList<>();

    @Before
    public void setUp() {
        GrobidProperties.getInstance();
        target = new GrobidRestProcessTraining();
    }

    @After
    public void tearDown() throws IOException {
        for (File tokenDirectory : tokenDirectories) {
            FileUtils.deleteDirectory(tokenDirectory);
        }
    }

    @Test
    public void allTraining_shouldListTrainingsRunningInThisJvm() {
        target.registerRunningTrainingForTest("running-token");

        Response response = target.allTraining();

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        String body = (String) response.getEntity();
        assertTrue(body.contains("running-token"));
    }

    @Test
    public void allTraining_afterRestart_doesNotReportOrphanedOngoingStatusFile() throws Exception {
        // Reproduces the restart bug: an "ongoing" status file is left on disk by a previous JVM,
        // but a fresh instance has an empty registry. allTraining reports live trainings only, so
        // the orphaned token must NOT appear as running.
        String orphanedToken = createTokenWithStatus("ongoing");

        Response response = target.allTraining();

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        String body = (String) response.getEntity();
        assertFalse(
                "an orphaned on-disk 'ongoing' status must not be reported as running",
                body.contains(orphanedToken));
    }

    @Test
    public void killTraining_shouldUpdateStaleOngoingStatus() throws Exception {
        String token = createTokenWithStatus("ongoing");
        File statusFile = new File(getTrainingHistoryDirectory(), token + "/status");

        Response response = target.killTraining(token);

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        assertEquals("killed", FileUtils.readFileToString(statusFile, "UTF-8"));
    }

    @Test
    public void killTraining_shouldReturnBadRequestForUnknownToken() {
        Response response = target.killTraining("unknown-token");
        assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    }

    @Test
    public void killTraining_shouldReturnCurrentStatusForDoneToken() throws Exception {
        String token = createTokenWithStatus("done");

        Response response = target.killTraining(token);

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        String body = (String) response.getEntity();
        assertTrue("Response should contain the existing status", body.contains("done"));
    }

    @Test
    public void killTraining_shouldReturnBadRequestForTraversalToken() {
        Response response = target.killTraining("../etc/passwd");
        assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    }

    @Test
    public void allTraining_shouldReturnJsonWithTokensKey() throws Exception {
        Response response = target.allTraining();

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        String body = (String) response.getEntity();
        assertTrue("JSON response must contain 'tokens' key", body.contains("\"tokens\""));
    }

    @Test
    public void allTraining_shouldDeclareJsonAndCorsHeaders() {
        Response response = target.allTraining();

        assertJsonWithCorsHeaders(response);
    }

    @Test
    public void killTraining_shouldReturnStatusAsJsonWithCorsHeaders() throws Exception {
        String token = createTokenWithStatus("done");

        Response response = target.killTraining(token);

        assertEquals("{\"status\": \"done\"}", response.getEntity());
        assertJsonWithCorsHeaders(response);
    }

    @Test
    public void resultTraining_shouldReturnOngoingStatusAsJsonWithCorsHeaders() throws Exception {
        String token = createTokenWithStatus("ongoing");

        Response response = target.resultTraining(token);

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        assertEquals("{\"status\": \"ongoing\"}", response.getEntity());
        assertJsonWithCorsHeaders(response);
    }

    @Test
    public void resultTraining_shouldReturnStatusAndReportAsJsonWithCorsHeaders() throws Exception {
        String token = createTokenWithStatus("done");
        FileUtils.writeStringToFile(
                new File(getTrainingHistoryDirectory(), token + "/report.txt"),
                "f1 \"micro\"\n90.5",
                "UTF-8");

        Response response = target.resultTraining(token);

        assertEquals(Response.Status.OK.getStatusCode(), response.getStatus());
        assertEquals("{\"status\": \"done\", \"report\": \"f1 \\\"micro\\\"\\n90.5\"}", response.getEntity());
        assertJsonWithCorsHeaders(response);
    }

    @Test
    public void resultTraining_shouldReturnBadRequestWithoutReport() throws Exception {
        String token = createTokenWithStatus("done");

        Response response = target.resultTraining(token);

        assertEquals(Response.Status.BAD_REQUEST.getStatusCode(), response.getStatus());
    }

    private static void assertJsonWithCorsHeaders(Response response) {
        assertEquals("application/json; charset=UTF-8", response.getHeaderString("Content-Type"));
        assertEquals("*", response.getHeaderString("Access-Control-Allow-Origin"));
        assertEquals("GET, POST, DELETE, PUT", response.getHeaderString("Access-Control-Allow-Methods"));
    }

    private String createTokenWithStatus(String status) throws IOException {
        String token = "unit-training-" + System.nanoTime();
        File tokenDirectory = new File(getTrainingHistoryDirectory(), token);
        FileUtils.forceMkdir(tokenDirectory);
        FileUtils.writeStringToFile(new File(tokenDirectory, "status"), status, "UTF-8");
        tokenDirectories.add(tokenDirectory);
        return token;
    }

    private File getTrainingHistoryDirectory() throws IOException {
        File trainingHistoryDirectory = new File(GrobidProperties.getInstance().getGrobidHomePath(),
                "training-history");
        FileUtils.forceMkdir(trainingHistoryDirectory);
        return trainingHistoryDirectory;
    }
}
