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
package org.grobid.service.util;

import jakarta.ws.rs.core.HttpHeaders;
import jakarta.ws.rs.core.Response;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GrobidRestUtils {

    private static final Logger LOGGER = LoggerFactory
            .getLogger(GrobidRestUtils.class);

    // type of PDF annotation for visualization purposes
    public enum Annotation {
        CITATION, BLOCK, FIGURE
    }

    /**
     * Check whether the result is null or empty.
     */
    public static boolean isResultNullOrEmpty(String result) {
        return StringUtils.isBlank(result);
    }

    /**
     * A 200 response with the given entity, declared with the given media type in UTF-8.
     */
    public static Response okResponse(Object entity, String mediaType) {
        return Response.status(Response.Status.OK)
                .entity(entity)
                .header(HttpHeaders.CONTENT_TYPE, mediaType + "; charset=UTF-8")
                .build();
    }

    /**
     * A 200 response with the given text, or a 204 response when the text is null or blank.
     */
    public static Response textResponse(String result, String mediaType) {
        if (isResultNullOrEmpty(result)) {
            return Response.status(Response.Status.NO_CONTENT).build();
        }
        return okResponse(result, mediaType);
    }

    public static Annotation getAnnotationFor(int type) {
        GrobidRestUtils.Annotation annotType = null;
        if (type == 0)
            annotType = GrobidRestUtils.Annotation.CITATION;
        else if (type == 1)
            annotType = GrobidRestUtils.Annotation.BLOCK;
        else if (type == 2)
            annotType = GrobidRestUtils.Annotation.FIGURE;

        return annotType;
    }

}
