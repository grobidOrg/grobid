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

import java.io.File;

import jep.Jep;
import jep.JepException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Pool of the JEP instance used for the DeLFT sequence labelling models.
 */
public class JEPThreadPool extends AbstractJEPThreadPool {
    private static final Logger LOGGER = LoggerFactory.getLogger(JEPThreadPool.class);

    private static volatile JEPThreadPool instance;

    public static JEPThreadPool getInstance() {
        if (instance == null) {
            getNewInstance();
        }
        return instance;
    }

    /**
     * Creates a new instance.
     */
    private static synchronized void getNewInstance() {
        LOGGER.debug("Get new instance of JEPThreadPool");
        instance = new JEPThreadPool();
    }

    /**
     * Hidden constructor
     */
    private JEPThreadPool() {
        super("jep-pool-worker", "JVM shutdown detected, closing all JEP instances");
    }

    @Override
    protected void initializeJepInstance(Jep jep, File delftPath) throws JepException {
        // import packages
        jep.eval("import os");
        jep.eval("os.chdir('" + delftPath.getAbsolutePath() + "')");

        // for using legacy Keras 2, and not Keras 3 installed by default by TensorFlow from version 2.16
        jep.eval("os.environ[\"TF_USE_LEGACY_KERAS\"] = \"1\"");
        jep.eval("os.environ[\"KERAS_BACKEND\"] = \"tensorflow\"");
        // tf_keras only exists with the TensorFlow-backed DeLFT; the PyTorch delft (dev branch)
        // ships no tf_keras, so guard the import to keep the JEP pool initialising under Torch.
        jep.eval("exec(\"try:\\n    import tf_keras as keras\\nexcept ImportError:\\n    keras = None\")");

        jep.eval("from delft.utilities.Embeddings import Embeddings");
        jep.eval("import delft.sequenceLabelling");
        jep.eval("from delft.sequenceLabelling import Sequence");
        jep.eval("from delft.sequenceLabelling.reader import load_data_and_labels_crf_file");
        jep.eval("from delft.sequenceLabelling.reader import load_data_crf_string");
        jep.eval("from sklearn.model_selection import train_test_split");
    }
}
