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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class CorpusFileOrderTest {
    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void sortsDifferentListingsByOrdinalFileName() {
        File upper = new File("Z.xml");
        File lower = new File("a.xml");
        File accented = new File("\u00e9.xml");
        File[] expected = {upper, lower, accented};
        File directory = mock(File.class);
        FilenameFilter filter = (dir, name) -> name.endsWith(".xml");
        when(directory.listFiles(filter))
                .thenReturn(new File[]{accented, lower, upper}, new File[]{lower, upper, accented});

        assertArrayEquals(expected, AbstractTrainer.listCorpusFiles(directory, filter));
        assertArrayEquals(expected, AbstractTrainer.listCorpusFiles(directory, filter));
    }

    @Test
    public void preservesListingFilterAndInvalidDirectoryResult() throws IOException {
        File matching = folder.newFile("entry.xml");
        File excluded = folder.newFile("entry.txt");
        FilenameFilter filter = (dir, name) -> name.endsWith(".xml");

        assertArrayEquals(new File[]{matching}, AbstractTrainer.listCorpusFiles(folder.getRoot(), filter));
        assertNull(AbstractTrainer.listCorpusFiles(excluded, filter));
    }
}
