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
package org.grobid.service.data;

import java.util.List;
import java.util.stream.Collectors;

import org.grobid.core.GrobidModel;
import org.grobid.core.GrobidModels;

/**
 * A flavor known to the service, with the models that have their own variant for it.
 */
public class FlavorInfo {

    private String flavor;

    private List<String> models;

    public FlavorInfo() {
    }

    public FlavorInfo(GrobidModels.Flavor flavor) {
        this.flavor = flavor.getLabel();
        this.models = GrobidModels.getFlavoredModels(flavor)
                .stream()
                .map(GrobidModel::getModelName)
                .collect(Collectors.toList());
    }

    /**
     * The label of the flavor, which is the value of the request parameter <code>flavor</code>.
     */
    public String getFlavor() {
        return flavor;
    }

    public void setFlavor(String flavor) {
        this.flavor = flavor;
    }

    /**
     * The names of the models available for this flavor. The standard models are used for the others.
     */
    public List<String> getModels() {
        return models;
    }

    public void setModels(List<String> models) {
        this.models = models;
    }
}
