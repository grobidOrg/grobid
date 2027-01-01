/*
 * Copyright 2008-2027 GROBID contributors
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
package org.grobid.core.data;

import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.CoreMatchers.nullValue;
import static org.hamcrest.MatcherAssert.assertThat;

import org.junit.Test;

public class BiblioItemIdentifierTest {

    private static BiblioItem check(String pubnum) {
        BiblioItem item = new BiblioItem();
        item.setPubnum(pubnum);
        item.checkIdentifier();
        return item;
    }

    @Test
    public void checkIdentifier_arXivWithPrefix_shouldKeepTheWholeText() {
        BiblioItem item = check("arXiv: 1411.2357 [hep-ex]");
        assertThat(item.getArXivId(), is("arXiv:1411.2357[hep-ex]"));
        assertThat(item.getPubnum(), is(nullValue()));
    }

    @Test
    public void checkIdentifier_arXivOldStyleWithoutPrefix_shouldSetArXivId() {
        for (String pubnum : new String[]{"hep-ph/9610479", "[hep -ph/ 9610479].", "arXiv preprint hep-ph/9610479",
                "http://arxiv.org/abs/hep-ph/9610479"}) {
            BiblioItem item = check(pubnum);
            assertThat(pubnum, item.getArXivId(), is("hep-ph/9610479"));
            assertThat(pubnum, item.getPubnum(), is(nullValue()));
        }
    }

    @Test
    public void checkIdentifier_arXivOldStyleWithReportNumber_shouldKeepTheReportNumber() {
        BiblioItem item = check("CERN-TH/96-279, hep-ph/9610479");
        assertThat(item.getArXivId(), is("hep-ph/9610479"));
        assertThat(item.getPubnum(), is("CERN-TH/96-279, hep-ph/9610479"));
    }

    @Test
    public void checkIdentifier_otherNumber_shouldStayGeneric() {
        BiblioItem item = check("CERN-TH/96-279");
        assertThat(item.getArXivId(), is(nullValue()));
        assertThat(item.getPubnum(), is("CERN-TH/96-279"));
    }
}
