---
name: run-dl-models
description: Run Grobid with its Deep Learning (DeLFT) models outside the Docker image, through JEP, on a development machine. Use when setting up DeLFT and JEP for Grobid, switching a model between the wapiti and delft engines, when a DeLFT model fails to load or the JVM crashes at start, or when a bug is only seen with the full image and must be reproduced locally.
---

# Run the Deep Learning models locally

Reference pages: `doc/Deep-Learning-models.md` ("Getting started with Deep Learning", "Configuration",
"Troubleshooting"), `doc/Notes-grobid-developers.md` ("Deep learning models on Linux with Conda"),
`doc/Upgrading.md`.

If Docker is available and the code under test is released or built in an image, the full image
(`doc/Grobid-docker.md`) is the quickest way: everything below is already in it. Set up a local
environment when the change is in the working tree, or when no Docker is at hand.

The default configuration (`grobid.yaml`) runs every model with Wapiti. The full image uses
`grobid-full.yaml`, where some models run with DeLFT (`header`, `citation`, `reference-segmenter`,
`affiliation-address`, `funding-acknowledgement`, `patent-citation`) and the others stay on Wapiti
(`segmentation`, `fulltext`, `name-header`, `name-citation`, `date`, `figure`, `table`). Results obtained
with the default configuration do not tell how the full image behaves, in either direction. Read the
preset to know which engine, and which DeLFT architecture, the model you care about has there.

To reproduce a report, also check out the version it was made with (the revision given by
`/api/version` of the reporter's service, or the tag of the image).

## Set-up

Versions are not free choices; read them from the tree, do not assume them:

| What | Where the version is |
|---|---|
| DeLFT | `DELFT_VERSION` in `Dockerfile.delft` |
| JEP | the `black.ninia:jep` dependency in `build.gradle` |
| Java | 21 |
| Python | `PYTHON_VERSION` in `Dockerfile.delft` is the one the image uses. Grobid accepts an environment with Python 3.10 to 3.13 (`PythonEnvironmentConfig`), the versions DeLFT 1.x supports |

1. Create a **new** Python environment (venv or conda) with that Python, and install DeLFT at that
   version with the `tensorflow-models` extra, from the CPU or the CUDA index of PyTorch, as in
   `doc/Deep-Learning-models.md`. The extra is what loads the shipped models, which were trained with
   DeLFT 0.4.x (`model_weights.hdf5`).
2. Install JEP **after** DeLFT, in the same environment, at the version of `build.gradle`
   (`pip install jep==<version>`, with `JAVA_HOME` set to the JDK 21), so that it builds against the
   numpy DeLFT installed. The version must be the one of the Java dependency.
   `grobid-home/scripts/install_jep_lib.sh` (Linux x86_64 and macOS) does this with the version read from
   `build.gradle`, and copies the native library under `grobid-home/lib/`: run it again after changing
   the Python version of the environment.
3. Choose the DeLFT directory, the one `delft.install` will point to: a source checkout of DeLFT at
   that version, or, to run models only, any directory that will hold the embeddings. From that
   directory, fetch the embeddings (about 2 GB, into `data/db/`) and test DeLFT alone before involving
   the JVM, with a model the configuration will use:

   ```bash
   python <grobid>/grobid-home/scripts/preload_embeddings.py --registry <grobid>/grobid-home/config/resources-registry.json
   python -c "from delft.sequenceLabelling import Sequence; m = Sequence('<model>-<architecture>'); m.load(dir_path='<grobid>/grobid-home/models')"
   ```

   `<model>-<architecture>` is a directory of `grobid-home/models`, for example
   `header-BidLSTM_ChainCRF_FEATURES`, the header model of `grobid-full.yaml`.
4. Configure, in this order:
   - copy the preset you need over `grobid-home/config/grobid.yaml` (`grobid-full.yaml` is what the full
     image uses, `grobid-evaluation.yaml` the configuration of the end-to-end evaluation), rather than
     switching models one by one. Do not commit that copy;
   - then set `delft.install` in it to the DeLFT directory: the presets hold the path of the image;
   - to change one model only: `engine: "delft"` and `delft.architecture` in its block.
5. Start the service **with the environment activated**: `./gradlew run`. The build adds the JEP
   library of the environment to `java.library.path` from `CONDA_PREFIX` or `VIRTUAL_ENV`; setting
   `delft.pythonVirtualEnv` in the configuration does not replace this. On Linux with conda, also
   `export LD_PRELOAD=$CONDA_PREFIX/lib/libpython<version>.so` before starting, as in
   `doc/Notes-grobid-developers.md`. With the standalone jars, pass
   `-Djava.library.path=grobid-home/lib/lin-64:<env>/lib:<env>/lib/python<version>/site-packages/jep`
   yourself.

## Verify before trusting any output

```bash
curl -s localhost:8070/api/health
```

- `models.failed` must be empty and `models.totalFailed` must be `0`;
- `models.loaded` gives the engine of each model (`wapiti` or `delft`): it must be the one you expect.
  It does not give the architecture, and several DeLFT models of the same name can be on disk: read it
  in the log of the service, where each model is announced when it loads, at start with the default
  `modelPreload: true` (`Loading DeLFT model for header with architecture BidLSTM_ChainCRF_FEATURES...`).

Do this every time, before processing documents: a service that started is not a service that runs the
models you configured.

A model that cannot be loaded or called must make the request fail. When working on this code, never
add a fallback to another engine or to an empty result: the output would look valid and be worse, and
nothing downstream could tell.

## Failures and their cause

| Symptom | Cause |
|---|---|
| `No DeLFT model <name>-<architecture> under .../grobid-home/models` | `architecture` or `suffix` of the model in `grobid.yaml` does not match a directory of `grobid-home/models`; a flavor inherits them from its base model |
| `Cannot find a suitable version of python (3.10, 3.11, 3.12, 3.13) in your virtual environment` | the environment has another Python version than the ones Grobid accepts |
| the weights of a shipped model are refused, or cannot be read | DeLFT installed without the `tensorflow-models` extra; or `delft.install` is a DeLFT checkout of another version than the installed package: Grobid changes directory to `delft.install`, so a `delft/` package found there is imported instead of the installed one |
| the JVM stops at start without a Java stack trace | a dependency problem when JEP starts, typically JEP built against another Python or numpy than the one running: reinstall JEP in the environment, after DeLFT |
| `UnsatisfiedLinkError` on `jep` | the service was not started from the activated environment, or `java.library.path` lacks its `site-packages/jep` directory |
| `GLIBCXX_... not found` | the system `libstdc++` is older than the one the Python packages need: see "Troubleshooting" in `doc/Deep-Learning-models.md` |
| Gradle does not start, or reports an unsupported Java version | the default `java` is not 21 (skill `build-and-test`) |
| tagging is very slow on CPU | every model call uses a pool of threads: set `OMP_NUM_THREADS` and `MKL_NUM_THREADS` (the full image uses `4`), not `1` |
| the first start or the first request takes minutes | the embeddings are being downloaded or loaded |

## Notes

- There is no Deep Learning model for `fulltext`; mixing engines is the normal case.
- The Deep Learning models are much slower than Wapiti on CPU. For a quick functional test of a code
  change that does not depend on the engine, the default configuration is enough; say which
  configuration a result was obtained with.
- To train a DeLFT model, see the skill `train-model`.
