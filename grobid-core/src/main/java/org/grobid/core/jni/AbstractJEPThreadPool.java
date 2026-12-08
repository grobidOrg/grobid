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
import java.nio.file.Path;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import jep.Jep;
import jep.JepConfig;
import jep.JepException;
import jep.SharedInterpreter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.grobid.core.exceptions.GrobidResourceException;
import org.grobid.core.utilities.GrobidProperties;

/**
 * For using DeLFT deep learning models, we use JEP as JNI CPython interpreter.
 * JEP presents the following constraint: A thread that creates a JEP instance
 * must be reused for all method calls to that JEP instance. For ensuring this,
 * the Jep instances are pooled in singleton classes, which share this implementation
 * and only differ by the Python packages they import in a new interpreter.
 */
public abstract class AbstractJEPThreadPool {
    private final Logger logger = LoggerFactory.getLogger(getClass());

    private final ExecutorService executor;
    private final ConcurrentMap<Long, Jep> jepInstances;
    private final AtomicBoolean shutdownStarted = new AtomicBoolean(false);

    /**
     * @param workerThreadName name of the single thread owning the JEP instance
     * @param shutdownHookMessage message logged when the JVM shutdown closes the pool
     */
    protected AbstractJEPThreadPool(String workerThreadName, String shutdownHookMessage) {
        // daemon thread so that a wedged Python interpreter can never prevent the JVM from exiting
        executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, workerThreadName);
            t.setDaemon(true);
            return t;
        });
        // each of these threads is associated to a JEP instance
        jepInstances = new ConcurrentHashMap<>();

        // Add a shutdown hook to close all JEP instances when the JVM exits
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            logger.info(shutdownHookMessage);
            shutdown();
        }));
    }

    /**
     * Import in a new interpreter the Python packages used through this pool.
     */
    protected abstract void initializeJepInstance(Jep jep, File delftPath) throws JepException;

    private File getAndValidateDelftPath() {
        File delftPath = new File(GrobidProperties.getDeLFTFilePath());
        if (!delftPath.exists()) {
            throw new GrobidResourceException("DeLFT installation path does not exist");
        }
        if (!delftPath.isDirectory()) {
            throw new GrobidResourceException("DeLFT installation path is not a directory");
        }
        return delftPath;
    }

    private JepConfig getJepConfig(File delftPath, Path sitePackagesPath) {
        JepConfig config = new JepConfig();
        config.addIncludePaths(delftPath.getAbsolutePath());
        config.redirectStdout(System.out);
        config.redirectStdErr(System.err);
        if (sitePackagesPath != null) {
            config.addIncludePaths(sitePackagesPath.toString());
        }
        config.setClassLoader(Thread.currentThread().getContextClassLoader());
        return config;
    }

    private Jep createJEPInstance() {
        Jep jep = null;
        boolean success = false;
        try {
            File delftPath = this.getAndValidateDelftPath();
            JepConfig config = this.getJepConfig(
                    delftPath,
                    PythonEnvironmentConfig.getInstance().getSitePackagesPath());
            //jep = new SubInterpreter(config);
            try {
                SharedInterpreter.setConfig(config);
            } catch (Exception e) {
                logger.info("JEP interpreter already initialized");
            }
            jep = new SharedInterpreter();
            this.initializeJepInstance(jep, delftPath);
            success = true;
            return jep;
        } catch (JepException e) {
            logger.error("JEP initialization failed", e);
            throw new RuntimeException("JEP initialization failed", e);
        } catch (GrobidResourceException e) {
            logger.error("DeLFT installation path invalid, JEP initialization failed", e);
            throw new RuntimeException("DeLFT installation path invalid, JEP initialization failed", e);
        } catch (UnsatisfiedLinkError e) {
            logger.error(
                    "JEP environment not correctly installed or has incompatible binaries, JEP initialization failed",
                    e);
            throw new RuntimeException(
                    "JEP environment not correctly installed or has incompatible binaries, JEP initialization failed",
                    e);
        } finally {
            if (!success) {
                if (jep != null) {
                    try {
                        jep.close();
                    } catch (JepException e) {
                        logger.error("Failed to close JEP instance", e);
                    }
                } else {
                    logger.error("JEP initialisation failed");
                    throw new RuntimeException("JEP initialisation failed");
                }
            }
        }
    }

    /**
     * To be called by the thread executing python commands via JEP.
     * The method will return to the thread its dedicated Jep instance
     * (or create one the first time).
     */
    public synchronized Jep getJEPInstance() {
        long threadId = Thread.currentThread().getId();
        Jep jep = jepInstances.get(threadId);
        if (jep == null) {
            logger.info("Creating JEP instance for thread " + threadId);
            jep = this.createJEPInstance();
            jepInstances.put(threadId, jep);
        }
        try {
            jep.isValidThread();
        } catch (JepException e) {
            logger.warn("JEP instance no longer usable, creating new instance", e);
            jep = this.createJEPInstance();
            jepInstances.put(threadId, jep);
        }
        return jep;
    }

    public void run(Runnable task) throws InterruptedException {
        logger.debug("running thread: " + Thread.currentThread().getId());
        Future<?> future = executor.submit(task);
        try {
            future.get(); // blocks until done, propagates exceptions
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new RuntimeException(cause);
        }
    }

    public String call(Callable<String> task) throws InterruptedException, ExecutionException {
        Future<String> future = executor.submit(task);
        // block until done
        return future.get();
    }

    /**
     * Close the JEP instance for the current thread and remove it from the map.
     * This should be called when the thread is done using JEP to free resources.
     */
    public synchronized void closeCurrentJEPInstance() {
        long threadId = Thread.currentThread().getId();
        Jep jep = jepInstances.remove(threadId);
        if (jep != null) {
            try {
                logger.info("Closing JEP instance for thread " + threadId);
                jep.close();
            } catch (JepException e) {
                logger.error("Failed to close JEP instance for thread " + threadId, e);
            }
        }
    }

    /**
     * Close all JEP instances and shutdown the executor.
     * This should be called when the application is shutting down.
     * JEP only allows a Python interpreter to be closed by the thread that
     * created it, so the close is delegated to the executor worker thread;
     * not synchronized, otherwise the worker could deadlock against the
     * caller on the singleton monitor.
     */
    public void shutdown() {
        if (!shutdownStarted.compareAndSet(false, true)) {
            return;
        }
        logger.info("Shutting down " + getClass().getSimpleName());
        try {
            Future<?> closeTask = executor.submit(this::closeCurrentJEPInstance);
            closeTask.get(10, TimeUnit.SECONDS);
        } catch (RejectedExecutionException | ExecutionException | TimeoutException e) {
            logger.warn("Could not close JEP instance on its owning thread", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }

        // remaining instances belong to dead or replaced threads and cannot be
        // closed by any other thread without corrupting the Python thread state
        for (Long threadId : jepInstances.keySet()) {
            logger.warn(
                    "Abandoning JEP instance of thread "
                            + threadId
                            + ", it can only be closed by its creating thread");
        }
        jepInstances.clear();

        // Shutdown the executor
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
