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
package org.grobid.trainer;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertThrows;

import org.junit.BeforeClass;
import org.junit.Test;

import org.grobid.core.GrobidModels.Flavor;
import org.grobid.core.exceptions.GrobidException;
import org.grobid.core.utilities.GrobidProperties;

/**
 * Training a flavor must never read the corpus of the standard model nor replace that model. There is no
 * header or segmentation model on disk for the 3GPP flavor, nor a corpus.
 */
public class FlavorTrainerTest {

    @BeforeClass
    public static void init() {
        GrobidProperties.getInstance();
    }

    @Test
    public void flavorWithoutModelOnDisk_shouldNotFallBackToTheStandardModel() {
        assertThat(new HeaderTrainer(Flavor._3GPP).getModel().getFolderName(), is("header/sdo/3gpp"));
        assertThat(new SegmentationTrainer(Flavor._3GPP).getModel().getFolderName(), is("segmentation/sdo/3gpp"));
        assertThat(new FulltextTrainer(Flavor._3GPP).getModel().getFolderName(), is("fulltext/sdo/3gpp"));
    }

    @Test
    public void flavorWithoutCorpus_shouldFail() {
        GrobidException e = assertThrows(GrobidException.class, () -> new HeaderTrainer(Flavor._3GPP).train());
        assertThat(e.getMessage(), containsString("header/sdo/3gpp"));
    }

    @Test
    public void flavorArgument() {
        assertThat(AbstractTrainer.parseFlavor(new String[]{}), is(nullValue()));
        assertThat(AbstractTrainer.parseFlavor(new String[]{""}), is(nullValue()));
        assertThat(AbstractTrainer.parseFlavor(new String[]{"sdo/ietf"}), is(Flavor.IETF));
        assertThrows(GrobidException.class, () -> AbstractTrainer.parseFlavor(new String[]{"ietf"}));
    }
}
