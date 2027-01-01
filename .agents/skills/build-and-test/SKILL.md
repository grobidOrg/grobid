---
name: build-and-test
description: Build Grobid, run its tests and the checks CI applies to a branch. Use when compiling the project, running or writing unit tests, preparing a commit or a pull request, or when a CI job fails on spotlessCheck, codespell, the documentation links or the citation metadata.
---

# Build and test Grobid

Reference pages: `doc/Install-Grobid.md`, `doc/Notes-grobid-developers.md` ("Unit tests of Grobid Parsers").

## Requirements

- **JDK 21.** Check `java -version` first: on many machines the default `java` is older. The Gradle
  wrapper (9.x) does not start on a JVM older than 17, and the build compiles with a Java 21 toolchain
  that Gradle will not download (`org.gradle.java.installations.auto-download=false` in
  `gradle.properties`). Set the JDK for the command instead of changing the system default:
  `JAVA_HOME=/path/to/jdk-21 ./gradlew ...`. Installing it: `doc/Install-Grobid.md`.
- Linux or macOS, x86_64 or arm64. The native libraries (Wapiti, pdfalto, JEP) are under
  `grobid-home/lib/` and `grobid-home/pdfalto/`, one directory per platform.

## Commands

| Goal | Command |
|---|---|
| Compile and package, no tests | `./gradlew clean assemble` |
| What CI runs | `./gradlew spotlessCheck` (step "Check code formatting") then `./gradlew assemble test` |
| All tests, without the coverage agent (faster) | `./gradlew test -PskipCoverage` |
| Tests of one module | `./gradlew :grobid-core:test` |
| One test class | `./gradlew :grobid-core:test --tests '*HeaderParserTest'` (or its full name, `org.grobid.core.engines.HeaderParserTest`) |
| One test method | `./gradlew :grobid-core:test --tests '*HeaderParserTest.<method>'` |
| Format the Java and Kotlin sources | `./gradlew spotlessApply` |
| Start the service on port 8070 | `./gradlew run` (stays at about 88%: the service runs in the Gradle JVM) |

The modules are `grobid-core`, `grobid-trainer`, `grobid-service` and `grobid-home`. `assemble` writes
the standalone jars `grobid-core/build/libs/grobid-core-<version>-onejar.jar` and
`grobid-trainer/build/libs/grobid-trainer-<version>-onejar.jar`. `-PskipCoverage` can be added to any
of the test commands.

## Tests

- JUnit 5 with the vintage engine: JUnit 4 and JUnit 5 tests both run. Tests are in Java
  (`src/test/java`) or Kotlin (`src/test/kotlin`); follow the style of the neighbouring tests. Mockito
  and EasyMock are available.
- By convention a test class named `*Test` does not need a model on disk, and a test that loads a real
  model or processes a PDF end to end is named `*IntegrationTest`. Nothing in the build separates them:
  both run in `./gradlew test` and in CI, so an integration test must work with the models of the
  repository and stay fast.
- To test the logic of a parser without loading its model, instantiate it with `GrobidModels.DUMMY`, and
  mock the lexicon when the code under test uses it (example in `doc/Notes-grobid-developers.md`).
- All the test classes of a module share one JVM (`forkEvery = 0` in `build.gradle`). Static state, such
  as `GrobidProperties` or a loaded native library, is seen by the following classes: a test that changes
  it restores it.
- `FeatureGenerationGoldenTest` pins the exact feature strings sent to the models. If it fails after a
  change you did not intend to touch the features, the change is wrong: the shipped models were trained
  on those strings. If the feature change is deliberate, rewrite the golden files by running the test
  with the environment variable `GROBID_UPDATE_GOLDEN` set, review the diff, and plan the retraining of
  the models concerned (skill `train-model`).

## Before committing

1. `./gradlew spotlessApply`, then commit what it changed. CI runs `spotlessCheck` before anything else
   and stops there on a formatting difference; when a pull request already failed on it, apply, commit
   and push. It covers the Java sources (Eclipse formatter `eclipse-formatter.xml`, import order) and
   the Kotlin ones (ktlint), and adds the licence header of `config/license-header.txt` to a new file
   that lacks it. Its first run downloads the formatter, so it needs the network.
2. Run the tests of the modules you changed.
3. A change a user can see gets a line in `CHANGELOG.md` under `## [Unreleased]`, in `### Added`,
   `### Changed` or `### Fixed`.
4. If you edited `doc/`, `Readme.md` or `CHANGELOG.md`, the checks below apply.

## The other checks of CI

| Workflow | What it checks | How to fix |
|---|---|---|
| `ci-build-unstable.yml` | `spotlessCheck`, then `assemble test` on Linux and macOS (x86_64 and arm64), then the Docker build | reproduce with the commands above |
| `codespell.yml` | spelling of `doc`, `Readme.md` and `CHANGELOG.md` on a pull request (the whole repository only when run manually) | fix the word; for a legitimate one add an inline `codespell:ignore <word>` comment, or the word to `ignore-words-list` in `.codespellrc` with a comment saying why |
| `check-doc-links.yml` | relative links and `#anchor` fragments between the pages of `doc/` | renaming a heading changes its anchor: update the links that point to it |
| `citation.yml` | `codemeta.json` is in sync with `CITATION.cff` | never edit `codemeta.json` by hand, regenerate it as described in `doc/Notes-grobid-developers.md` ("Release") |
| `evaluation.yml` | end-to-end scores, only on request | see the skill `e2e-evaluation` |

When editing a workflow: the actions it uses are locked by commit in `.github/workflows/actions.lock`.
After adding an action or changing its version, regenerate that file with `gh actions-lock` (an extension
of the GitHub command line: `gh extension install github/gh-actions-lock`), never by hand, and commit it
with the workflow.

## Traps

- **Never run `./gradlew --stop` on a machine shared with other work.** It stops every Gradle daemon of
  that version for the user, in every checkout, including a model training that has been running for
  hours. Idle daemons expire on their own.
- A training or an evaluation running in the same checkout writes to `grobid-home/tmp` and
  `grobid-home/models`: check `ps -eo pid,etime,cmd | grep -E "train_|jatsEval"` before a `clean`, and
  prefer a separate checkout or git worktree for a second task.
- `grobid-home/tmp`, `**/build`, `*.old` and `*.log` are ignored by git: a model backup `model.wapiti.old`
  never needs to be committed or removed by hand.
- The models under `grobid-home/models` are tracked as plain files, not with Git LFS. Do not reformat,
  re-encode or "clean" anything under `grobid-home/` or `grobid-trainer/resources/dataset/`.
