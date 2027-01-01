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
package org.grobid.core.jni;

import static org.hamcrest.CoreMatchers.containsString;
import static org.hamcrest.CoreMatchers.is;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import org.grobid.core.exceptions.GrobidException;

public class PythonEnvironmentConfigTest {

    @Rule
    public TemporaryFolder env = new TemporaryFolder();

    @Test
    public void supportedVersions_shouldBeAccepted() throws Exception {
        for (String version : new String[]{"3.10", "3.11", "3.12", "3.13"}) {
            Path root = env.newFolder(version).toPath();
            Path python = Files.createDirectories(root.resolve("lib/python" + version));

            PythonEnvironmentConfig config = PythonEnvironmentConfig.getInstanceForVirtualEnv(root.toString(), null);

            assertThat(config.getPythonVersion(), is(version));
            assertThat(config.getSitePackagesPath(), is(python.resolve("site-packages")));
            assertThat(config.getJepPath(), is(python.resolve("site-packages/jep")));
        }
    }

    @Test
    public void unsupportedVersions_shouldBeRejected() throws Exception {
        for (String version : new String[]{"3.1", "3.9", "3.14"}) {
            Path root = env.newFolder(version).toPath();
            Files.createDirectories(root.resolve("lib/python" + version));

            GrobidException e = assertThrows(
                    GrobidException.class,
                    () -> PythonEnvironmentConfig.getInstanceForVirtualEnv(root.toString(), null));
            assertThat(e.getMessage(), containsString(root.toString()));
        }
    }

    @Test
    public void sitePackages_shouldBeThoseOfTheAcceptedVersion() throws IOException {
        Path root = env.getRoot().toPath();
        for (String version : new String[]{"3.1", "3.9", "3.13"}) {
            Files.createDirectories(root.resolve("lib/python" + version));
        }

        PythonEnvironmentConfig config = PythonEnvironmentConfig.getInstanceForVirtualEnv(null, root.toString());

        assertThat(config.getPythonVersion(), is("3.13"));
        assertThat(config.getSitePackagesPath(), is(root.resolve("lib/python3.13/site-packages")));
    }
}
