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
package org.grobid.service;

import static org.grobid.core.GrobidModels.Flavor.BLANK;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.stream.Collectors;

import com.codahale.metrics.annotation.Timed;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import jakarta.ws.rs.*;
import jakarta.ws.rs.core.Context;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;
import jakarta.ws.rs.core.UriInfo;
import org.apache.commons.lang3.StringUtils;
import org.glassfish.jersey.media.multipart.FormDataBodyPart;
import org.glassfish.jersey.media.multipart.FormDataParam;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.grobid.core.GrobidModels;
import org.grobid.core.engines.Engine;
import org.grobid.core.engines.config.GrobidAnalysisConfig;
import org.grobid.core.engines.tagging.TaggerFactory;
import org.grobid.core.factory.AbstractEngineFactory;
import org.grobid.core.factory.GrobidPoolingFactory;
import org.grobid.core.layout.AreaType;
import org.grobid.core.utilities.GrobidProperties;
import org.grobid.service.data.FlavorInfo;
import org.grobid.service.data.ServiceInfo;
import org.grobid.service.exceptions.GrobidServiceException;
import org.grobid.service.process.GrobidRestProcessFiles;
import org.grobid.service.process.GrobidRestProcessGeneric;
import org.grobid.service.process.GrobidRestProcessString;
import org.grobid.service.process.GrobidRestProcessTraining;
import org.grobid.service.util.BibTexMediaType;
import org.grobid.service.util.ExpectedResponseType;
import org.grobid.service.util.GrobidRestUtils;
import org.grobid.service.util.ZipUtils;

/**
 * RESTful service for the GROBID system.
 *
 */
@Timed
@Singleton
@Path(GrobidPaths.PATH_GROBID)
public class GrobidRestService implements GrobidPaths {

    private static final Logger LOGGER = LoggerFactory.getLogger(GrobidRestService.class);

    private static volatile boolean initialized = false;
    private static volatile String initializationError = null;

    public static boolean isInitialized() {
        return initialized;
    }

    public static String getInitializationError() {
        return initializationError;
    }

    private static final String NAMES = "names";
    private static final String DATE = "date";
    private static final String AFFILIATIONS = "affiliations";
    public static final String CITATION = "citations";
    private static final String TEXT = "text";
    private static final String SHA1 = "sha1";
    private static final String XML = "xml";
    public static final String INPUT = "input";
    public static final String FLAVOR = "flavor";
    public static final String CONSOLIDATE_CITATIONS = "consolidateCitations";
    public static final String CONSOLIDATE_HEADER = "consolidateHeader";
    public static final String CONSOLIDATE_FUNDERS = "consolidateFunders";
    public static final String INCLUDE_RAW_AFFILIATIONS = "includeRawAffiliations";
    public static final String INCLUDE_RAW_CITATIONS = "includeRawCitations";
    public static final String INCLUDE_TEXT_STYLES = "includeTextStyles";
    public static final String INCLUDE_DISCARDED_TEXT = "includeDiscardedText";
    public static final String INCLUDE_RAW_COPYRIGHTS = "includeRawCopyrights";
    public static final String INCLUDE_FIGURES_TABLES = "includeFiguresTables";
    public static final String DEBUG_MODE = "debugMode";
    public static final String MODELS = "models";

    @Inject
    private GrobidRestProcessFiles restProcessFiles;

    @Inject
    private GrobidRestProcessGeneric restProcessGeneric;

    @Inject
    private GrobidRestProcessString restProcessString;

    @Inject
    private GrobidRestProcessTraining restProcessTraining;

    @Inject
    public GrobidRestService(GrobidServiceConfiguration configuration) {
        GrobidProperties.setGrobidHome(new File(configuration.getGrobid().getGrobidHome()).getAbsolutePath());
        /*if (configuration.getGrobid().getGrobidProperties() != null) {
            GrobidProperties.setGrobidPropertiesPath(new File(configuration.getGrobid().getGrobidProperties()).getAbsolutePath());
        } else {
            GrobidProperties.setGrobidPropertiesPath(new File(configuration.getGrobid().getGrobidHome(), "/config/grobid.properties").getAbsolutePath());
        }*/
        GrobidProperties.getInstance();
        GrobidProperties.setContextExecutionServer(true);
        LOGGER.info("Initiating Servlet GrobidRestService");
        AbstractEngineFactory.init();
        Engine engine = null;
        try {
            // this will init or not all the models in memory
            engine = Engine.getEngine(configuration.getGrobid().getModelPreload());
        } catch (NoSuchElementException nseExp) {
            LOGGER.error("Could not get an engine from the pool within configured time.");
            initializationError = "Could not get an engine from the pool within configured time.";
        } catch (Exception exp) {
            LOGGER.error("An unexpected exception occurs when initiating the grobid engine. ", exp);
            initializationError = "An unexpected exception occurs when initiating the grobid engine: "
                    + exp.getMessage();
        } finally {
            if (engine != null) {
                GrobidPoolingFactory.returnEngine(engine);
            }
        }

        if (initializationError == null && TaggerFactory.hasFailures()) {
            Map<String, String> failed = TaggerFactory.getFailedModels();
            initializationError = "Models failed to load: " + String.join(", ", failed.keySet());
        }
        if (initializationError == null) {
            initialized = true;
        }
        LOGGER.info("Initiating of Servlet GrobidRestService finished.");
    }

    /**
     * @see org.grobid.service.process.GrobidRestProcessGeneric#isAlive()
     */
    @Path(GrobidPaths.PATH_IS_ALIVE)
    @Produces(MediaType.TEXT_PLAIN)
    @GET
    public Response isAlive() {
        return restProcessGeneric.isAlive();
    }

    @Path(GrobidPaths.PATH_GET_VERSION)
    @Produces(MediaType.APPLICATION_JSON)
    @GET
    public ServiceInfo getVersion() {
        return new ServiceInfo(GrobidProperties.getVersion(), GrobidProperties.getRevision());
    }

    /**
     * The flavors known to this service, each with the models available for it.
     */
    @Path(GrobidPaths.PATH_FLAVORS)
    @Produces(MediaType.APPLICATION_JSON)
    @GET
    public List<FlavorInfo> getFlavors() {
        return Arrays.stream(GrobidModels.Flavor.values())
                .map(FlavorInfo::new)
                .collect(Collectors.toList());
    }

    /**
     * @see org.grobid.service.process.GrobidRestProcessGeneric#getDescription_html(UriInfo)
     */
    @Produces(MediaType.TEXT_HTML)
    @GET
    @Path("grobid")
    public Response getDescription_html(@Context UriInfo uriInfo) {
        return restProcessGeneric.getDescription_html(uriInfo);
    }

    @Path(PATH_HEADER)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_XML)
    @POST
    public Response processHeaderDocumentReturnXml_post(
            @FormDataParam(INPUT) InputStream inputStream,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_HEADER) String consolidate,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_AFFILIATIONS) String includeRawAffiliations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_COPYRIGHTS) String includeRawCopyrights,
            @DefaultValue("0") @FormDataParam(INCLUDE_DISCARDED_TEXT) String includeDiscardedText,
            @DefaultValue("0") @FormDataParam(INCLUDE_TEXT_STYLES) String includeTextStyles,
            @DefaultValue("0") @FormDataParam("start") int startPage,
            @DefaultValue("2") @FormDataParam("end") int endPage,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models,
            @FormDataParam("typedAreas") String typedAreas) {
        int consol = validateConsolidationParam(consolidate);
        List<org.grobid.core.layout.TypedArea> typedAreasList = parseTypedAreas(typedAreas);
        return restProcessFiles.processStatelessHeaderDocument(
                inputStream,
                consol,
                validateIncludeRawParam(includeRawAffiliations),
                validateIncludeRawParam(includeRawCopyrights),
                validateIncludeRawParam(includeDiscardedText),
                validateIncludeRawParam(includeTextStyles),
                startPage,
                endPage,
                typedAreasList,
                ExpectedResponseType.XML,
                validateIncludeRawParam(debugMode),
                models);
    }

    @Path(PATH_HEADER_FUNDING)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_XML)
    @POST
    public Response processHeaderFundingDocumentReturnXml_post(
            @FormDataParam(INPUT) InputStream inputStream,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_HEADER) String consolidateHeader,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_FUNDERS) String consolidateFunders,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_AFFILIATIONS) String includeRawAffiliations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_COPYRIGHTS) String includeRawCopyrights,
            @DefaultValue("0") @FormDataParam(INCLUDE_DISCARDED_TEXT) String includeDiscardedText,
            @FormDataParam("typedAreas") String typedAreas) {
        int consolHeader = validateConsolidationParam(consolidateHeader);
        int consolFunders = validateConsolidationParam(consolidateFunders);
        List<org.grobid.core.layout.TypedArea> typedAreasList = parseTypedAreas(typedAreas);
        return restProcessFiles.processStatelessHeaderFundingDocument(
                inputStream,
                consolHeader,
                consolFunders,
                validateIncludeRawParam(includeRawAffiliations),
                validateIncludeRawParam(includeRawCopyrights),
                validateIncludeRawParam(includeDiscardedText),
                typedAreasList);
    }

    @Path(PATH_HEADER)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_XML)
    @PUT
    public Response processStatelessHeaderDocumentReturnXml(
            @FormDataParam(INPUT) InputStream inputStream,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_HEADER) String consolidate,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_AFFILIATIONS) String includeRawAffiliations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_COPYRIGHTS) String includeRawCopyrights,
            @DefaultValue("0") @FormDataParam(INCLUDE_DISCARDED_TEXT) String includeDiscardedText,
            @DefaultValue("0") @FormDataParam(INCLUDE_TEXT_STYLES) String includeTextStyles,
            @DefaultValue("0") @FormDataParam("start") int startPage,
            @DefaultValue("2") @FormDataParam("end") int endPage,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models,
            @FormDataParam("typedAreas") String typedAreas) {
        return processHeaderDocumentReturnXml_post(
                inputStream,
                consolidate,
                includeRawAffiliations,
                includeRawCopyrights,
                includeDiscardedText,
                includeTextStyles,
                startPage,
                endPage,
                debugMode,
                models,
                typedAreas);
    }

    @Path(PATH_HEADER)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(BibTexMediaType.MEDIA_TYPE_QS)
    @POST
    public Response processHeaderDocumentReturnBibTeX_post(
            @FormDataParam(INPUT) InputStream inputStream,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_HEADER) String consolidate,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_AFFILIATIONS) String includeRawAffiliations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_COPYRIGHTS) String includeRawCopyrights,
            @DefaultValue("0") @FormDataParam("start") int startPage,
            @DefaultValue("2") @FormDataParam("end") int endPage,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models,
            @FormDataParam("typedAreas") String typedAreas) {
        int consol = validateConsolidationParam(consolidate);
        List<org.grobid.core.layout.TypedArea> typedAreasList = parseTypedAreas(typedAreas);
        return restProcessFiles.processStatelessHeaderDocument(
                inputStream,
                consol,
                validateIncludeRawParam(includeRawAffiliations),
                validateIncludeRawParam(includeRawCopyrights),
                false, // includeDiscardedText - not used in BibTeX mode
                false, // includeTextStyles - not used in BibTeX mode
                startPage,
                endPage,
                typedAreasList,
                ExpectedResponseType.BIBTEX,
                validateIncludeRawParam(debugMode),
                models);
    }

    @Path(PATH_HEADER)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(BibTexMediaType.MEDIA_TYPE_QS)
    @PUT
    public Response processStatelessHeaderDocumentReturnBibTeX(
            @FormDataParam(INPUT) InputStream inputStream,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_HEADER) String consolidate,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_AFFILIATIONS) String includeRawAffiliations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_COPYRIGHTS) String includeRawCopyrights,
            @DefaultValue("0") @FormDataParam("start") int startPage,
            @DefaultValue("2") @FormDataParam("end") int endPage,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models,
            @FormDataParam("typedAreas") String typedAreas) {
        return processHeaderDocumentReturnBibTeX_post(
                inputStream,
                consolidate,
                includeRawAffiliations,
                includeRawCopyrights,
                startPage,
                endPage,
                debugMode,
                models,
                typedAreas);
    }

    @Path(PATH_FULL_TEXT)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_XML)
    @POST
    public Response processFulltextDocument_post(
            @FormDataParam(INPUT) InputStream inputStream,
            @FormDataParam(FLAVOR) String flavor,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_HEADER) String consolidateHeader,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidateCitations,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_FUNDERS) String consolidateFunders,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_AFFILIATIONS) String includeRawAffiliations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_COPYRIGHTS) String includeRawCopyrights,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations,
            @DefaultValue("0") @FormDataParam(INCLUDE_DISCARDED_TEXT) String includeDiscardedText,
            @DefaultValue("-1") @FormDataParam("start") int startPage,
            @DefaultValue("-1") @FormDataParam("end") int endPage,
            @FormDataParam("generateIDs") String generateIDs,
            @FormDataParam("segmentSentences") String segmentSentences,
            @DefaultValue("0") @FormDataParam(INCLUDE_TEXT_STYLES) String includeTextStyles,
            @FormDataParam("teiCoordinates") List<FormDataBodyPart> coordinates,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models,
            @FormDataParam("typedAreas") String typedAreas) throws Exception {
        return processFulltext(
                inputStream,
                flavor,
                consolidateHeader,
                consolidateCitations,
                consolidateFunders,
                includeRawAffiliations,
                includeRawCitations,
                includeRawCopyrights,
                includeDiscardedText,
                startPage,
                endPage,
                generateIDs,
                segmentSentences,
                includeTextStyles,
                coordinates,
                debugMode,
                models,
                typedAreas);
    }

    @Path(PATH_FULL_TEXT)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_XML)
    @PUT
    public Response processFulltextDocument(
            @FormDataParam(INPUT) InputStream inputStream,
            @FormDataParam(FLAVOR) String flavor,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_HEADER) String consolidateHeader,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidateCitations,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_FUNDERS) String consolidateFunders,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_AFFILIATIONS) String includeRawAffiliations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_COPYRIGHTS) String includeRawCopyrights,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations,
            @DefaultValue("0") @FormDataParam(INCLUDE_DISCARDED_TEXT) String includeDiscardedText,
            @DefaultValue("-1") @FormDataParam("start") int startPage,
            @DefaultValue("-1") @FormDataParam("end") int endPage,
            @FormDataParam("generateIDs") String generateIDs,
            @FormDataParam("segmentSentences") String segmentSentences,
            @DefaultValue("0") @FormDataParam(INCLUDE_TEXT_STYLES) String includeTextStyles,
            @FormDataParam("teiCoordinates") List<FormDataBodyPart> coordinates,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models,
            @FormDataParam("typedAreas") String typedAreas) throws Exception {
        return processFulltext(
                inputStream,
                flavor,
                consolidateHeader,
                consolidateCitations,
                consolidateFunders,
                includeRawAffiliations,
                includeRawCitations,
                includeRawCopyrights,
                includeDiscardedText,
                startPage,
                endPage,
                generateIDs,
                segmentSentences,
                includeTextStyles,
                coordinates,
                debugMode,
                models,
                typedAreas);
    }

    private Response processFulltext(
            InputStream inputStream,
            String flavor,
            String consolidateHeader,
            String consolidateCitations,
            String consolidateFunders,
            String includeRawAffiliations,
            String includeRawCitations,
            String includeRawCopyrights,
            String includeDiscardedText,
            int startPage,
            int endPage,
            String generateIDs,
            String segmentSentences,
            String includeTextStyles,
            List<FormDataBodyPart> coordinates,
            String debugMode,
            String models,
            String typedAreas) throws Exception {
        int consolHeader = validateConsolidationParam(consolidateHeader);
        int consolCitations = validateConsolidationParam(consolidateCitations);
        int consolFunders = validateConsolidationParam(consolidateFunders);
        boolean includeRaw = validateIncludeRawParam(includeRawCitations);
        boolean generate = validateGenerateIdParam(generateIDs);
        boolean segment = validateGenerateIdParam(segmentSentences);
        boolean debug = validateIncludeRawParam(debugMode);
        GrobidModels.Flavor flavorValidated = validateModelFlavor(flavor);

        List<String> teiCoordinates = collectCoordinates(coordinates);
        List<org.grobid.core.layout.TypedArea> typedAreasList = parseTypedAreas(typedAreas);

        if (flavorValidated == BLANK) {
            return restProcessFiles.processFulltextDocumentBlank(
                    inputStream,
                    startPage,
                    endPage,
                    false,
                    false,
                    new ArrayList<>());
        }

        return restProcessFiles.processFulltextDocument(
                inputStream,
                flavorValidated,
                consolHeader,
                consolCitations,
                consolFunders,
                validateIncludeRawParam(includeRawAffiliations),
                includeRaw,
                validateIncludeRawParam(includeRawCopyrights),
                validateIncludeRawParam(includeDiscardedText),
                startPage,
                endPage,
                generate,
                segment,
                validateIncludeRawParam(includeTextStyles),
                teiCoordinates,
                debug,
                models,
                typedAreasList);
    }

    /**
     * The flavor of the given label, or null if there is no label. A known flavor without trained
     * models is accepted, the standard models are then used.
     *
     * @throws GrobidServiceException (BAD_REQUEST) if the label is not the one of a known flavor
     */
    private GrobidModels.Flavor validateModelFlavor(String flavor) {
        if (StringUtils.isBlank(flavor)) {
            return null;
        }
        GrobidModels.Flavor validated = GrobidModels.Flavor.fromLabel(flavor);
        if (validated == null) {
            throw new GrobidServiceException(
                    "Unknown flavor: "
                            + abbreviate(flavor)
                            + ". Known flavors: "
                            + String.join(", ", GrobidModels.Flavor.getLabels()),
                    Response.Status.BAD_REQUEST);
        }
        return validated;
    }

    private List<String> collectCoordinates(List<FormDataBodyPart> coordinates) {
        List<String> teiCoordinates = new ArrayList<>();
        if (coordinates != null) {
            for (FormDataBodyPart coordinate : coordinates) {
                String v = coordinate.getValueAs(String.class);
                teiCoordinates.add(v);
            }
        }
        return teiCoordinates;
    }

    /**
     * Parse the typedAreas form parameter into typed areas.
     *
     * Two different failures, deliberately handled differently.
     *
     * A payload that cannot be read as a list of areas at all -- not JSON, or JSON that is not
     * an array -- is treated as no typed areas: the request proceeds unmasked, as if the
     * parameter had been omitted, and the reason is logged at ERROR. The caller plainly did not
     * supply a mask list, and failing the whole request adds nothing.
     *
     * A payload that *is* a list but carries an unusable entry aborts with HTTP 400. This is the
     * dangerous case: previously such entries were skipped, so the request returned an ordinary
     * 200 having applied only a subset of the masks -- invisible to the caller, and quietly
     * contaminating a batch run. Applying part of a mask set is never what the caller wanted.
     *
     * An absent or empty parameter is not an error: it simply means no masking.
     */
    private List<org.grobid.core.layout.TypedArea> parseTypedAreas(String typedAreasJson) {
        List<org.grobid.core.layout.TypedArea> typedAreasList = new ArrayList<>();

        if (typedAreasJson == null || typedAreasJson.trim().isEmpty()) {
            return typedAreasList;
        }

        JsonNode rootNode;
        try {
            rootNode = new ObjectMapper().readTree(typedAreasJson);
        } catch (Exception e) {
            LOGGER.error(
                    "typedAreas is not valid JSON, proceeding without typed areas: {} ({})",
                    e.getMessage(),
                    abbreviate(typedAreasJson));
            return typedAreasList;
        }

        if (rootNode == null || !rootNode.isArray()) {
            LOGGER.error(
                    "typedAreas is not a JSON array, proceeding without typed areas: {}",
                    abbreviate(typedAreasJson));
            return typedAreasList;
        }

        List<String> rejections = new ArrayList<>();
        int index = 0;
        for (JsonNode node : rootNode) {
            try {
                if (!node.has("type")) {
                    rejections.add("[" + index + "] missing required 'type' field");
                    continue;
                }
                for (String field : new String[]{"page", "x", "y", "width", "height"}) {
                    if (!node.has(field)) {
                        throw new IllegalArgumentException("missing required '" + field + "' field");
                    }
                }
                org.grobid.core.layout.AreaType areaType = org.grobid.core.layout.AreaType
                        .fromString(node.get("type").asText());
                typedAreasList.add(
                        new org.grobid.core.layout.TypedArea(
                                node.get("page").asInt(),
                                node.get("x").asDouble(),
                                node.get("y").asDouble(),
                                node.get("width").asDouble(),
                                node.get("height").asDouble(),
                                areaType));
            } catch (Exception e) {
                rejections.add("[" + index + "] " + e.getMessage());
            } finally {
                index++;
            }
        }

        if (!rejections.isEmpty()) {
            String detail = rejections.size() <= 5
                    ? String.join("; ", rejections)
                    : String.join("; ", rejections.subList(0, 5))
                            + "; and "
                            + (rejections.size() - 5)
                            + " more";
            LOGGER.warn("Rejected {} of {} typed areas: {}", rejections.size(), index, detail);
            throw badTypedAreas(
                    "typedAreas: rejected "
                            + rejections.size()
                            + " of "
                            + index
                            + " entries: "
                            + detail);
        }

        Map<AreaType, Long> countsByType = typedAreasList.stream()
                .collect(
                        java.util.stream.Collectors.groupingBy(
                                org.grobid.core.layout.TypedArea::getType,
                                java.util.stream.Collectors.counting()));
        LOGGER.info("Accepted all {} typed areas: {}", typedAreasList.size(), countsByType);

        return typedAreasList;
    }

    private static String abbreviate(String s) {
        return s.length() <= 200 ? s : s.substring(0, 200) + "...";
    }

    private static jakarta.ws.rs.WebApplicationException badTypedAreas(String message) {
        return new jakarta.ws.rs.WebApplicationException(
                Response.status(Response.Status.BAD_REQUEST)
                        .entity(message)
                        .type(jakarta.ws.rs.core.MediaType.TEXT_PLAIN)
                        .build());
    }

    private boolean validateGenerateIdParam(String generateIDs) {
        boolean generate = false;
        if ((generateIDs != null) && (generateIDs.equals("1") || generateIDs.equals("true"))) {
            generate = true;
        }
        return generate;
    }

    private boolean validateIncludeRawParam(String includeRaw) {
        return ((includeRaw != null) && (includeRaw.equals("1") || includeRaw.equals("true")));
    }

    private int validateConsolidationParam(String consolidate) {
        int consol = 0;
        if (consolidate != null) {
            try {
                consol = Integer.parseInt(consolidate);
            } catch (Exception e) {
                LOGGER.warn("Invalid consolidation parameter (should be an integer): " + consolidate, e);
            }
        }
        return consol;
    }

    @Path(PATH_FULL_TEXT_ASSET)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces("application/zip")
    @POST
    public Response processFulltextAssetDocument_post(
            @FormDataParam(INPUT) InputStream inputStream,
            @FormDataParam(FLAVOR) String flavor,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_HEADER) String consolidateHeader,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidateCitations,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_FUNDERS) String consolidateFunders,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_AFFILIATIONS) String includeRawAffiliations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_COPYRIGHTS) String includeRawCopyrights,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations,
            @DefaultValue("-1") @FormDataParam("start") int startPage,
            @DefaultValue("-1") @FormDataParam("end") int endPage,
            @FormDataParam("generateIDs") String generateIDs,
            @FormDataParam("segmentSentences") String segmentSentences,
            @DefaultValue("0") @FormDataParam(INCLUDE_TEXT_STYLES) String includeTextStyles,
            @FormDataParam("teiCoordinates") List<FormDataBodyPart> coordinates,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models,
            @FormDataParam("typedAreas") String typedAreas) throws Exception {
        return processStatelessFulltextAssetHelper(
                inputStream,
                flavor,
                consolidateHeader,
                consolidateCitations,
                consolidateFunders,
                includeRawAffiliations,
                includeRawCitations,
                includeRawCopyrights,
                startPage,
                endPage,
                generateIDs,
                segmentSentences,
                includeTextStyles,
                coordinates,
                debugMode,
                models,
                typedAreas);
    }

    @Path(PATH_FULL_TEXT_ASSET)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces("application/zip")
    @PUT
    public Response processStatelessFulltextAssetDocument(
            @FormDataParam(INPUT) InputStream inputStream,
            @FormDataParam(FLAVOR) String flavor,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_HEADER) String consolidateHeader,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidateCitations,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_FUNDERS) String consolidateFunders,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_AFFILIATIONS) String includeRawAffiliations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_COPYRIGHTS) String includeRawCopyrights,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations,
            @DefaultValue("-1") @FormDataParam("start") int startPage,
            @DefaultValue("-1") @FormDataParam("end") int endPage,
            @FormDataParam("generateIDs") String generateIDs,
            @FormDataParam("segmentSentences") String segmentSentences,
            @DefaultValue("0") @FormDataParam(INCLUDE_TEXT_STYLES) String includeTextStyles,
            @FormDataParam("teiCoordinates") List<FormDataBodyPart> coordinates,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models,
            @FormDataParam("typedAreas") String typedAreas) throws Exception {
        return processStatelessFulltextAssetHelper(
                inputStream,
                flavor,
                consolidateHeader,
                consolidateCitations,
                consolidateFunders,
                includeRawAffiliations,
                includeRawCitations,
                includeRawCopyrights,
                startPage,
                endPage,
                generateIDs,
                segmentSentences,
                includeTextStyles,
                coordinates,
                debugMode,
                models,
                typedAreas);
    }

    private Response processStatelessFulltextAssetHelper(
            InputStream inputStream,
            String flavor,
            String consolidateHeader,
            String consolidateCitations,
            String consolidateFunders,
            String includeRawAffiliations,
            String includeRawCitations,
            String includeRawCopyrights,
            int startPage,
            int endPage,
            String generateIDs,
            String segmentSentences,
            String includeTextStyles,
            List<FormDataBodyPart> coordinates,
            String debugMode,
            String models,
            String typedAreas) throws Exception {
        int consolHeader = validateConsolidationParam(consolidateHeader);
        int consolCitations = validateConsolidationParam(consolidateCitations);
        int consolFunders = validateConsolidationParam(consolidateFunders);
        boolean includeRaw = validateIncludeRawParam(includeRawCitations);
        boolean generate = validateGenerateIdParam(generateIDs);
        boolean segment = validateGenerateIdParam(segmentSentences);
        boolean debug = validateIncludeRawParam(debugMode);
        List<String> teiCoordinates = collectCoordinates(coordinates);
        List<org.grobid.core.layout.TypedArea> typedAreasList = parseTypedAreas(typedAreas);
        GrobidModels.Flavor validatedModelFlavor = validateModelFlavor(flavor);

        return restProcessFiles.processStatelessFulltextAssetDocument(
                inputStream,
                validatedModelFlavor,
                consolHeader,
                consolCitations,
                consolFunders,
                validateIncludeRawParam(includeRawAffiliations),
                includeRaw,
                validateIncludeRawParam(includeRawCopyrights),
                startPage,
                endPage,
                generate,
                segment,
                validateIncludeRawParam(includeTextStyles),
                teiCoordinates,
                debug,
                models,
                typedAreasList);
    }

    /*@Path(PATH_CITATION_PATENT_TEI)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_XML)
    @POST
    public StreamingOutput processCitationPatentTEI(@FormDataParam(INPUT) InputStream pInputStream,
                                                    @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String consolidate) throws Exception {
        int consol = validateConsolidationParam(consolidate);
        return restProcessFiles.processCitationPatentTEI(pInputStream, consol);
    }*/

    @Path(PATH_CITATION_PATENT_ST36)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_XML)
    @POST
    public Response processCitationPatentST36(
            @FormDataParam(INPUT) InputStream pInputStream,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations) throws Exception {
        int consol = validateConsolidationParam(consolidate);
        boolean includeRaw = validateIncludeRawParam(includeRawCitations);

        pInputStream = ZipUtils.decompressStream(pInputStream);

        return restProcessFiles.processCitationPatentST36(pInputStream, consol, includeRaw);
    }

    @Path(PATH_CITATION_PATENT_PDF)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_XML)
    @POST
    public Response processCitationPatentPDF(
            @FormDataParam(INPUT) InputStream pInputStream,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations) throws Exception {
        int consol = validateConsolidationParam(consolidate);
        boolean includeRaw = validateIncludeRawParam(includeRawCitations);
        return restProcessFiles.processCitationPatentPDF(pInputStream, consol, includeRaw);
    }

    @Path(PATH_CITATION_PATENT_TXT)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_XML)
    @POST
    public Response processCitationPatentTXT_post(
            @FormParam(INPUT) String text,
            @DefaultValue("0") @FormParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormParam(INCLUDE_RAW_CITATIONS) String includeRawCitations) {
        int consol = validateConsolidationParam(consolidate);
        boolean includeRaw = validateIncludeRawParam(includeRawCitations);
        return restProcessString.processCitationPatentTXT(text, consol, includeRaw);
    }

    /**
     * @see org.grobid.service.process.GrobidRestProcessString#processDate(String)
     */
    @Path(PATH_DATE)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_PLAIN)
    @POST
    public Response processDate_post(@FormParam(DATE) String date) {
        return restProcessString.processDate(date);
    }

    /**
     * @see org.grobid.service.process.GrobidRestProcessString#processDate(String)
     */
    @Path(PATH_DATE)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_PLAIN)
    @PUT
    public Response processDate(@FormParam(DATE) String date) {
        return restProcessString.processDate(date);
    }

    /**
     * @see org.grobid.service.process.GrobidRestProcessString#processNamesHeader(String)
     */
    @Path(PATH_HEADER_NAMES)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_PLAIN)
    @POST
    public Response processNamesHeader_post(@FormParam(NAMES) String names) {
        return restProcessString.processNamesHeader(names);
    }

    /**
     * @see org.grobid.service.process.GrobidRestProcessString#processNamesHeader(String)
     */
    @Path(PATH_HEADER_NAMES)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_PLAIN)
    @PUT
    public Response processNamesHeader(@FormParam(NAMES) String names) {
        return restProcessString.processNamesHeader(names);
    }

    /**
     * @see org.grobid.service.process.GrobidRestProcessString#processNamesCitation(String)
     */
    @Path(PATH_CITE_NAMES)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_PLAIN)
    @POST
    public Response processNamesCitation_post(@FormParam(NAMES) String names) {
        return restProcessString.processNamesCitation(names);
    }

    /**
     * @see org.grobid.service.process.GrobidRestProcessString#processNamesCitation(String)
     */
    @Path(PATH_CITE_NAMES)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_PLAIN)
    @PUT
    public Response processNamesCitation(@FormParam(NAMES) String names) {
        return restProcessString.processNamesCitation(names);
    }

    /**
     * @see org.grobid.service.process.GrobidRestProcessString#processAffiliations(String)
     */
    @Path(PATH_AFFILIATION)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_PLAIN)
    @POST
    public Response processAffiliations_post(@FormParam(AFFILIATIONS) String affiliations) {
        return restProcessString.processAffiliations(affiliations);
    }

    /**
     * @see org.grobid.service.process.GrobidRestProcessString#processAffiliations(String)
     */
    @Path(PATH_AFFILIATION)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_PLAIN)
    @PUT
    public Response processAffiliations(@FormParam(AFFILIATIONS) String affiliation) {
        return restProcessString.processAffiliations(affiliation);
    }

    @Path(PATH_CITATION)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_XML)
    @POST
    public Response processCitationReturnXml_post(
            @FormParam(CITATION) String citation,
            @DefaultValue("0") @FormParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormParam(INCLUDE_RAW_CITATIONS) String includeRawCitations) {
        GrobidAnalysisConfig config = new GrobidAnalysisConfig.GrobidAnalysisConfigBuilder()
                .consolidateCitations(validateConsolidationParam(consolidate))
                .includeRawCitations(validateIncludeRawParam(includeRawCitations))
                .build();
        return restProcessString.processCitation(citation, config, ExpectedResponseType.XML);
    }

    @Path(PATH_CITATION)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_XML)
    @PUT
    public Response processCitationReturnXml(
            @FormParam(CITATION) String citation,
            @DefaultValue("0") @FormParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormParam(INCLUDE_RAW_CITATIONS) String includeRawCitations) {
        return processCitationReturnXml_post(citation, consolidate, includeRawCitations);
    }

    @Path(PATH_CITATION)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(BibTexMediaType.MEDIA_TYPE_QS)
    @POST
    public Response processCitationReturnBibTeX_post(
            @FormParam(CITATION) String citation,
            @DefaultValue("0") @FormParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormParam(INCLUDE_RAW_CITATIONS) String includeRawCitations) {
        GrobidAnalysisConfig config = new GrobidAnalysisConfig.GrobidAnalysisConfigBuilder()
                .consolidateCitations(validateConsolidationParam(consolidate))
                .includeRawCitations(validateIncludeRawParam(includeRawCitations))
                .build();
        return restProcessString.processCitation(citation, config, ExpectedResponseType.BIBTEX);
    }

    @Path(PATH_CITATION)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(BibTexMediaType.MEDIA_TYPE_QS)
    @PUT
    public Response processCitationReturnBibTeX(
            @FormParam(CITATION) String citation,
            @DefaultValue("0") @FormParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormParam(INCLUDE_RAW_CITATIONS) String includeRawCitations) {
        return processCitationReturnBibTeX_post(citation, consolidate, includeRawCitations);
    }

    @Path(PATH_CITATION_LIST)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_XML)
    @POST
    public Response processCitationListReturnXml_post(
            @FormParam(CITATION) List<String> citations,
            @DefaultValue("0") @FormParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormParam(INCLUDE_RAW_CITATIONS) String includeRawCitations) {
        GrobidAnalysisConfig config = new GrobidAnalysisConfig.GrobidAnalysisConfigBuilder()
                .consolidateCitations(validateConsolidationParam(consolidate))
                .includeRawCitations(validateIncludeRawParam(includeRawCitations))
                .build();
        return restProcessString.processCitationList(citations, config, ExpectedResponseType.XML);
    }

    @Path(PATH_CITATION_LIST)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(BibTexMediaType.MEDIA_TYPE_QS)
    @POST
    public Response processCitationListReturnBibTeX_post(
            @FormParam(CITATION) List<String> citations,
            @DefaultValue("0") @FormParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormParam(INCLUDE_RAW_CITATIONS) String includeRawCitations) {
        GrobidAnalysisConfig config = new GrobidAnalysisConfig.GrobidAnalysisConfigBuilder()
                .consolidateCitations(validateConsolidationParam(consolidate))
                .includeRawCitations(validateIncludeRawParam(includeRawCitations))
                .build();
        return restProcessString.processCitationList(citations, config, ExpectedResponseType.BIBTEX);
    }

    @Path(PATH_REFERENCES)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_XML)
    @POST
    public Response processStatelessReferencesDocumentReturnXml_post(
            @FormDataParam(INPUT) InputStream inputStream,
            @FormDataParam(FLAVOR) String flavor,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models) {
        int consol = validateConsolidationParam(consolidate);
        boolean includeRaw = validateIncludeRawParam(includeRawCitations);
        return restProcessFiles.processStatelessReferencesDocument(
                inputStream,
                validateModelFlavor(flavor),
                consol,
                includeRaw,
                ExpectedResponseType.XML,
                validateIncludeRawParam(debugMode),
                models);
    }

    @Path(PATH_REFERENCES)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_XML)
    @PUT
    public Response processStatelessReferencesDocumentReturnXml(
            @FormDataParam(INPUT) InputStream inputStream,
            @FormDataParam(FLAVOR) String flavor,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models) {
        return processStatelessReferencesDocumentReturnXml_post(
                inputStream,
                flavor,
                consolidate,
                includeRawCitations,
                debugMode,
                models);
    }

    @Path(PATH_REFERENCES)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(BibTexMediaType.MEDIA_TYPE_QS)
    @POST
    public Response processStatelessReferencesDocumentReturnBibTeX_post(
            @FormDataParam(INPUT) InputStream inputStream,
            @FormDataParam(FLAVOR) String flavor,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models) {
        int consol = validateConsolidationParam(consolidate);
        boolean includeRaw = validateIncludeRawParam(includeRawCitations);
        return restProcessFiles.processStatelessReferencesDocument(
                inputStream,
                validateModelFlavor(flavor),
                consol,
                includeRaw,
                ExpectedResponseType.BIBTEX,
                validateIncludeRawParam(debugMode),
                models);
    }

    @Path(PATH_REFERENCES)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(BibTexMediaType.MEDIA_TYPE_QS)
    @PUT
    public Response processStatelessReferencesDocumentReturnBibTeX(
            @FormDataParam(INPUT) InputStream inputStream,
            @FormDataParam(FLAVOR) String flavor,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations,
            @DefaultValue("0") @FormDataParam(DEBUG_MODE) String debugMode,
            @FormDataParam(MODELS) String models) {
        return processStatelessReferencesDocumentReturnBibTeX_post(
                inputStream,
                flavor,
                consolidate,
                includeRawCitations,
                debugMode,
                models);
    }

    @Path(PATH_PDF_ANNOTATION)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces("application/pdf")
    @POST
    public Response processAnnotatePDF(
            @FormDataParam(INPUT) InputStream inputStream,
            @FormDataParam(INPUT) FormDataBodyPart inputBodyPart,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_HEADER) String consolidateHeader,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidateCitations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_AFFILIATIONS) String includeRawAffiliations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations,
            @FormDataParam("type") int type) throws Exception {
        String fileName = inputBodyPart.getFormDataContentDisposition().getFileName();
        int consolHeader = validateConsolidationParam(consolidateHeader);
        int consolCitations = validateConsolidationParam(consolidateCitations);
        boolean includeRaw = validateIncludeRawParam(includeRawCitations);

        return restProcessFiles.processPDFAnnotation(
                inputStream,
                fileName,
                consolHeader,
                consolCitations,
                validateIncludeRawParam(includeRawAffiliations),
                includeRaw,
                GrobidRestUtils.getAnnotationFor(type));
    }

    @Path(PATH_REFERENCES_PDF_ANNOTATION)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_JSON)
    @POST
    public Response processPDFReferenceAnnotation(
            @FormDataParam(INPUT) InputStream inputStream,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_HEADER) String consolidateHeader,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidateCitations,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations,
            @DefaultValue("0") @FormDataParam(INCLUDE_FIGURES_TABLES) String includeFiguresTables) throws Exception {
        int consolHeader = validateConsolidationParam(consolidateHeader);
        int consolCitations = validateConsolidationParam(consolidateCitations);
        boolean includeRaw = validateIncludeRawParam(includeRawCitations);
        boolean includeFig = validateIncludeRawParam(includeFiguresTables);
        return restProcessFiles
                .processPDFReferenceAnnotation(inputStream, consolHeader, consolCitations, includeRaw, includeFig);
    }

    @Path(PATH_CITATIONS_PATENT_PDF_ANNOTATION)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces(MediaType.APPLICATION_JSON)
    @POST
    public Response annotatePDFPatentCitation(
            @FormDataParam(INPUT) InputStream inputStream,
            @DefaultValue("0") @FormDataParam(CONSOLIDATE_CITATIONS) String consolidate,
            @DefaultValue("0") @FormDataParam(INCLUDE_RAW_CITATIONS) String includeRawCitations) throws Exception {
        int consol = validateConsolidationParam(consolidate);
        boolean includeRaw = validateIncludeRawParam(includeRawCitations);
        return restProcessFiles.annotateCitationPatentPDF(inputStream, consol, includeRaw);
    }

    public void setRestProcessFiles(GrobidRestProcessFiles restProcessFiles) {
        this.restProcessFiles = restProcessFiles;
    }

    public void setRestProcessGeneric(GrobidRestProcessGeneric restProcessGeneric) {
        this.restProcessGeneric = restProcessGeneric;
    }

    public void setRestProcessString(GrobidRestProcessString restProcessString) {
        this.restProcessString = restProcessString;
    }

    @Path(PATH_FUNDING_ACKNOWLEDGEMENT)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.TEXT_PLAIN)
    @POST
    public Response processFundingAcknowledgementPost(
            @FormParam(TEXT) String text,
            @DefaultValue("0") @FormParam("generateIDs") String generateIDs,
            @DefaultValue("0") @FormParam("segmentSentences") String segmentSentences) {
        boolean generate = validateGenerateIdParam(generateIDs);
        boolean segment = validateGenerateIdParam(segmentSentences);
        return restProcessString.processFundingAcknowledgement(text, generate, segment);
    }

    // API for training

    @Path(PATH_MODEL_TRAINING)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_JSON)
    @POST
    public Response trainModel(
            @FormParam("model") String model,
            @DefaultValue("crf") @FormParam("architecture") String architecture,
            @DefaultValue("split") @FormParam("type") String type,
            @DefaultValue("0.9") @FormParam("ratio") double ratio,
            @DefaultValue("10") @FormParam("n") int n,
            @DefaultValue("0") @FormParam("incremental") String incremental) {
        boolean incrementalVal = validateIncludeRawParam(incremental);
        return restProcessTraining.trainModel(model, architecture, type, ratio, n, incrementalVal);
    }

    @Path(PATH_TRAINING_RESULT)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces(MediaType.APPLICATION_JSON)
    @POST
    public Response resultTraining(@FormParam("token") String token) {
        return restProcessTraining.resultTraining(token);
    }

    @Path(PATH_ALL_TRAINING)
    @Produces(MediaType.APPLICATION_JSON)
    @GET
    public Response allTraining() {
        return restProcessTraining.allTraining();
    }

    @Path(PATH_KILL_TRAINING)
    @Produces(MediaType.APPLICATION_JSON)
    @DELETE
    public Response killTraining(@QueryParam("token") String token) {
        return restProcessTraining.killTraining(token);
    }

    @Path(PATH_MODEL)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces("application/zip")
    @GET
    public Response getModel(
            @QueryParam("model") String model,
            @QueryParam("architecture") String architecture) {
        return restProcessTraining.getModel(model, architecture);
    }

    @Path(PATH_MODEL)
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    @Produces("application/zip")
    @POST
    public Response getModel_post(
            @FormParam("model") String model,
            @FormParam("architecture") String architecture) {
        return restProcessTraining.getModel(model, architecture);
    }

    @Path(PATH_CREATE_TRAINING)
    @Consumes(MediaType.MULTIPART_FORM_DATA)
    @Produces("application/zip")
    @POST
    public Response createTraining_post(
            @FormDataParam(INPUT) InputStream inputStream,
            @FormDataParam(INPUT) FormDataBodyPart inputBodyPart,
            @FormDataParam(FLAVOR) String flavor) {
        GrobidModels.Flavor validatedModelFlavor = validateModelFlavor(flavor);
        String fileName = inputBodyPart.getFormDataContentDisposition().getFileName();
        return restProcessTraining.createTraining(
                inputStream,
                fileName,
                validatedModelFlavor);
    }

}
