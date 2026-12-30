# Jenkins pipeline shared library Gradle plugin

[![Plugin Version](https://img.shields.io/maven-metadata/v/https/plugins.gradle.org/m2/com/mkobit/jenkins/pipelines/jenkins-pipeline-shared-libraries-gradle-plugin/maven-metadata.xml.svg?label=Gradle%20Plugin%20Portal)](https://plugins.gradle.org/plugin/com.mkobit.jenkins.pipelines.shared-library)
[![Build](https://github.com/mkobit/jenkins-pipeline-shared-libraries-gradle-plugin/actions/workflows/build.yml/badge.svg?branch=main)](https://github.com/mkobit/jenkins-pipeline-shared-libraries-gradle-plugin/actions/workflows/build.yml)
[![License](https://img.shields.io/github/license/mkobit/jenkins-pipeline-shared-libraries-gradle-plugin)](LICENSE.txt)

| | Tested versions |
|---|---|
| ![Gradle](https://img.shields.io/badge/Gradle--green?logo=gradle) | ![9.4.1](https://img.shields.io/badge/9.4.1--green) ![9.5.1](https://img.shields.io/badge/9.5.1--green) ![9.6.1](https://img.shields.io/badge/9.6.1--green) ![9.7.1](https://img.shields.io/badge/9.7.1--green) ![9.8.2](https://img.shields.io/badge/9.8.2--green) ![9.9.4](https://img.shields.io/badge/9.9.4--green) |
| ![Java](https://img.shields.io/badge/Java--orange?logo=openjdk) | ![17](https://img.shields.io/badge/17--orange) ![21](https://img.shields.io/badge/21--orange) ![25](https://img.shields.io/badge/25--orange) |
| ![Jenkins LTS](https://img.shields.io/badge/Jenkins_LTS--blue?logo=jenkins) | ![2.479.x](https://img.shields.io/badge/2.479.x--blue) ![2.528.x](https://img.shields.io/badge/2.528.x--blue) ![2.541.x](https://img.shields.io/badge/2.541.x--blue) ![2.555.x](https://img.shields.io/badge/2.555.x--blue) ![2.568.x](https://img.shields.io/badge/2.568.x--blue) ![2.580.x](https://img.shields.io/badge/2.580.x--blue) |

A Gradle plugin for developing and testing [Jenkins Pipeline Shared Libraries](https://jenkins.io/doc/book/pipeline/shared-libraries/).

## Features

- Groovy compilation of `src/` and `vars/` against Jenkins APIs.
- Unit testing via [Jenkins Pipeline Unit](https://github.com/lesfurets/JenkinsPipelineUnit).
- Integration testing via [Jenkins Test Harness](https://github.com/jenkinsci/jenkins-test-harness) (`JenkinsRule`).
- Automatic Jenkins BOM injection and dependency alignment.
- Local library auto-registration for integration tests (no network needed).
- Configuration cache compliant.

## Quick start

`gradle/libs.versions.toml`

```toml
[plugins]
jenkins-shared-library = { id = "com.mkobit.jenkins.pipelines.shared-library", version = "VERSION" }
```

`build.gradle.kts`

```kotlin
plugins {
    alias(libs.plugins.jenkins.shared.library)
}

dependencies {
    jenkinsPlugin("org.jenkinsci.plugins:pipeline-model-definition")
}
```

The plugin configures by convention:

- `src/` and `vars/` compile as Groovy against Jenkins core and the default workflow plugins
- `test/unit/` → `test` suite with JenkinsPipelineUnit on the classpath
- `test/integration/` → `integrationTest` suite with `jenkins-test-harness`

No `sharedLibrary {}` block is required for the default configuration.
The default Jenkins line is 2.580.x LTS, with a Java 21 toolchain — see [Changing the Jenkins LTS line](#changing-the-jenkins-lts-line) to target a different version.

## Source layout

Jenkins SCM loading imposes hard constraints on the main source directories.
When Jenkins loads a shared library, it places `src/` directly on the Groovy classpath, so classes must be rooted there (`src/com/example/Util.groovy` → `com.example.Util`).
`vars/` and `resources/` must also sit at the repository root.

```
src/                              ← Groovy shared library classes
vars/                             ← pipeline step scripts (filename = step name)
resources/                        ← files accessible via libraryResource()
test/
  unit/groovy/                    ← JenkinsPipelineUnit (fast, no Jenkins runtime)
  unit/java/                      ← Java unit tests (optional)
  integration/groovy/             ← JenkinsRule integration tests (embedded Jenkins)
  integration/java/               ← Java integration tests (optional)
```

Test sources may also be in `test/unit/kotlin/` or `test/integration/kotlin/` for Kotlin consumers.

## `sharedLibrary {}` extension

All properties have sensible defaults and are optional.

```kotlin
sharedLibrary {
    jenkins {
        version = "2.541.3"                         // Jenkins core version (default: 2.580.3)
        bomVersion = "6364.v16b_76a_4023c7"          // BOM auto-injected into jenkinsPlugin
    }
    plugins {
        plugin("org.jenkins-ci.plugins:git")        // additional Jenkins plugins
    }
    dependencies {
        sharedLibrary(project(":peer-lib"))          // peer shared library (multi-project)
        sharedLibrary("com.example:config-lib:1.0") // peer via composite build (includeBuild)
    }
    pipelineUnitVersion = "1.29"                    // JenkinsPipelineUnit version (test suite)
    libraryName = "my-shared-lib"                   // Jenkins library name (default: project.name)
    implicit = true                                 // register library as implicit (default: true)
}
```

The Jenkins BOM for the configured LTS line is injected automatically into `jenkinsPlugin` — no explicit `jenkinsPlugin(platform(...))` call is needed.
The BOM module coordinate is derived from `jenkins.version` (e.g., `2.580.3` → `bom-2.580.x`).
The `plugins {}` block is equivalent to `dependencies { jenkinsPlugin("...") }` — use whichever reads more naturally in your build.

## Examples

The [`examples/`](examples/) directory contains standalone Gradle composite builds demonstrating common usage patterns.

| Example | Demonstrates |
|---|---|
| [`basic`](examples/basic) | Minimal plugin apply; JenkinsPipelineUnit unit tests and `JenkinsRule` integration tests |
| [`additional-test-suites`](examples/additional-test-suites) | Custom third test suite wired via `jenkins.useTestHarness = true` |
| [`explicit-library-name`](examples/explicit-library-name) | `libraryName` override and `implicit = false` |
| [`junit-groovy`](examples/junit-groovy) | Unit tests written in Groovy using JenkinsPipelineUnit |
| [`kotest`](examples/kotest) | Kotlin source with Kotest unit and integration test suites |
| [`library-resource`](examples/library-resource) | Steps that read files via `libraryResource()` |
| [`spock`](examples/spock) | Spock 2.x integration tests, and Spock 1.3 for tests with `sandbox=true` |
| [`peer-libraries`](examples/peer-libraries) | Declaring another shared library as a peer dependency for cross-library step access |
| [`peer-libraries-composite`](examples/peer-libraries-composite) | Peer libraries across separate Gradle builds via `includeBuild` and GAV notation; transitive nested composite |
| [`version-catalog`](examples/version-catalog) | Version catalog wiring for plugin versions and Jenkins plugin coordinates |

Run all examples from the repo root:

```shell
./gradlew :examples:check
```

For a complete standalone example see the [example repository](https://github.com/mkobit/jenkins-pipeline-shared-library-example).

### IntelliJ IDEA import

The main project and all examples load together in a single IntelliJ IDEA import.
Open or import the root project directory in the IDE.
The composite build configuration automatically registers each example as an included build.
You can run and debug tasks (such as `:examples:example-*` or individual tests) directly from the IDE's Gradle tool window or from the code editor.
See [examples/README.md](examples/README.md) for detailed instructions and troubleshooting notes on importing and running examples in the IDE.

## Pull requests and releases

The `Required build` check reports the results of the build and compatibility jobs for every pull request.
Merge to `main` with a squash commit after this check passes.

Release Please keeps the existing `vMAJOR.MINOR.PATCH` tag format and creates a draft GitHub release.
The release workflow attaches JARs to the draft, publishes to the Gradle Plugin Portal, and then publishes the GitHub release.
If only the final publication job fails, rerun the failed job to publish the draft without repeating the Plugin Portal upload.

## Running tests

```shell
./gradlew test             # JenkinsPipelineUnit unit tests
./gradlew integrationTest  # JenkinsRule integration tests (downloads Jenkins WAR on first run)
./gradlew check            # all suites
```

Jenkins downloads the WAR and plugins on first run; subsequent runs use the Gradle module cache.

## Changing the Jenkins LTS line

Set `version` and `bomVersion` together to target a different LTS line.
The default BOM version exists only for the default LTS line.

```kotlin
java {
    toolchain {
        languageVersion = JavaLanguageVersion.of(17) // only for a controller that runs on Java 17
    }
}

sharedLibrary {
    jenkins {
        version = "2.541.3"
        bomVersion = "6364.v16b_76a_4023c7"
    }
}
```

The plugin selects the BOM module from `version` (e.g., `2.541.3` → `bom-2.541.x`).
CI starts Jenkins and runs a pipeline with each of these combinations:

| LTS line | `version` | `bomVersion` | Tested Java toolchain |
|---|---|---|---|
| 2.479.x | `2.479.1` | `5054.v620b_5d2b_d5e6` | 17 |
| 2.528.x | `2.528.3` | `6398.v1d26a_dd495e2` | 17 |
| 2.541.x | `2.541.3` | `6364.v16b_76a_4023c7` | 17 |
| 2.555.x | `2.555.3` | `7280.ve2096dda_41b_9` | 21 |
| 2.568.x | `2.568.3` | `7697.v3f53f37cb_358` | 21 |
| 2.580.x (default) | `2.580.3` | `7697.v3f53f37cb_358` | 21 (default) |

For 2.555.x, do not use BOM versions `7312` to `7499`.
With Gradle, they select a `workflow-cps` release that needs Jenkins 2.568, and pipelines fail with `NoClassDefFoundError: jenkins/model/menu/event/Event`.

Jenkins 2.555.1 and later [do not support Java 17](https://www.jenkins.io/doc/book/platform-information/support-policy-java/).
With a Java 17 toolchain, compilation against these lines fails with `class file has wrong version 65.0, should be 61.0`.

## Additional test suites

Register extra suites and opt them into full Jenkins wiring with `jenkins.useTestHarness`:

```kotlin
import com.mkobit.jenkins.pipelines.jenkins

testing {
    suites {
        register<JvmTestSuite>("smokeTest") {
            jenkins.useTestHarness = true
        }
    }
}
```

This applies the same wiring as the built-in `integrationTest` suite: `jenkins-test-harness`, HPI classpath, WAR path, system properties, JVM `--add-opens` flags, `maxParallelForks = 1`, and heap defaults.

See the [`additional-test-suites`](examples/additional-test-suites) example.

Wire additional suites into `check` if they should run in CI:

```kotlin
tasks.check {
    dependsOn(
        tasks.named("smokeTest"),
    )
}
```

> [!NOTE]
> Spock 2.x brings Groovy 3.x onto the runtime classpath, which conflicts with the bundled `groovy-all:2.4.21` when `sandbox=true`.
> For Spock 2.x suites, use `sandbox=false` in `CpsFlowDefinition`. To test with `sandbox=true`, use Spock 1.3 for Groovy 2.4, as the [`spock`](examples/spock) example shows.
> JUnit-based suites (the default `test` and `integrationTest`) are unaffected and should keep using `sandbox=true`.
> The restriction applies to every tested LTS line, because Jenkins still bundles Groovy 2.4.21 in 2.580.x. See [issue #159](https://github.com/mkobit/jenkins-pipeline-shared-libraries-gradle-plugin/issues/159).

## Peer libraries

A shared library can declare other shared libraries as peer dependencies.
Each declared peer is registered with the embedded Jenkins as a normal Jenkins Global Library — the same entries an admin would configure in *Manage Jenkins → Global Pipeline Libraries* — so pipelines call peer steps and reference peer classes exactly as they would in production.

```kotlin
sharedLibrary {
    dependencies {
        sharedLibrary(project(":peer-lib"))                    // subproject in the same build
        sharedLibrary("com.example:config-lib:1.0.0")         // composite build (includeBuild)
        sharedLibrary(project(":config-lib")) {
            libraryName = "config"   // override the Jenkins library name
            implicit = false         // require @Library('config') _ in pipelines
        }
    }
}
```

> [!NOTE]
> Binary GAV coordinates (`"group:artifact:version"`) work when the peer is declared via `includeBuild(...)` in `settings.gradle.kts` and Gradle substitutes the coordinate with the local project.
> Resolution from a remote Maven repository is not supported: the `sharedLibrarySourceElements` variant ships a directory artifact that Maven's publishing pipeline cannot upload.
> See [issue #165](https://github.com/mkobit/jenkins-pipeline-shared-libraries-gradle-plugin/issues/165).

See the [`peer-libraries`](examples/peer-libraries) example.

## JUnit 4

The built-in `integrationTest` suite defaults to JUnit Jupiter.
If you have an existing JUnit 4 test suite, configure it explicitly:

```kotlin
testing {
    suites {
        named<JvmTestSuite>("integrationTest") {
            useJUnit()
            dependencies {
                implementation(libs.junit)
            }
        }
    }
}
```

## Migration to 0.14.0

`sharedLibrary.autoRegisterLibrary` is deprecated and will be removed in 0.15.0.
Remove the setting, and remove the `GlobalLibraries.get().setLibraries(...)` calls from your tests.
The plugin registers your library and its peers automatically.

To turn off automatic registration in an exceptional case, set the system property on the test task:

```kotlin
tasks.integrationTest {
    systemProperty("test.library.auto.register", "false")
}
```

## Migration to 0.13.0

The default Jenkins version changes from 2.479.1 to 2.580.3, and the default toolchain for your library changes from Java 17 to Java 21.
Gradle itself can still run on Java 17.

- If you do not set `sharedLibrary { jenkins { ... } }`, install a JDK 21 or let Gradle download it with the [Foojay toolchain resolver](https://plugins.gradle.org/plugin/org.gradle.toolchains.foojay-resolver-convention).
- If you write Groovy or Spock tests with Groovy 3, use Groovy 3.0.25 or Spock 2.4 or later. With Spock 2.3, compilation fails with `Unsupported class file major version 65`.
- Replace `sharedLibrary.withJenkins(this)` with `jenkins.useTestHarness = true` in the test suite, and add `import com.mkobit.jenkins.pipelines.jenkins` to the build script. `withJenkins()` was deprecated in 0.12.0 and is removed.
- If your Jenkins controller runs an earlier LTS line, [set `version`, `bomVersion`, and the toolchain](#changing-the-jenkins-lts-line) to agree with it.
- If your controller runs on Java 17, keep a Java 17 toolchain. With Java 21, tests can pass for code that uses an API that the controller does not have.

## Migration from 0.10.x

See the [0.11.0 entry in CHANGELOG.md](CHANGELOG.md) for the full API diff.

Version 0.11.0 removed the `com.mkobit.jenkins.pipelines.jenkins-integration` plugin.
Version 0.14.0 makes the plugin ID available for one final release. It reports a deprecation warning and adds no tasks.
There is no replacement for `retrieveJenkinsGdsl`, `retrieveJenkinsPluginData`, or `retrieveJenkinsVersion`.
Remove the plugin ID from your build.

## Troubleshooting

### `OutOfMemoryError` in a large integration test suite

Symptom: the test JVM stops with `Terminating due to java.lang.OutOfMemoryError` after many `JenkinsRule` tests pass.
Jenkins does not release all the memory of a stopped instance, so each test adds to the heap of the test JVM.
Start a new JVM after a number of test classes:

```kotlin
tasks.integrationTest {
  forkEvery = 5
}
```

A smaller number uses less memory, but each new JVM adds start time.
You can also increase `maxHeapSize`. The default is `2g`.

### Jenkins WAR not found at runtime

Symptom: `WarExploder` or `JenkinsRule` fails with "WAR not found".
The plugin injects `jth.jenkins-war.path` automatically.
If you see this error, verify that `integrationTest` is configured by the plugin (not manually) and that `jenkins-war` is on the `jenkinsPlugin` configuration.

### `groovy-all` conflict with `sandbox=true` and Spock 2.x

The plugin injects `groovy-all:2.4.21` at integration test runtime to satisfy `SandboxInterceptor`.
Spock 2.x also brings `groovy:3.x` onto the classpath.
These conflict when `sandbox=true`.
Use `sandbox=false`, or use `spock-core:1.3-groovy-2.4` with JUnit 4 for the specifications that need `sandbox=true`. See the [`spock`](examples/spock) example.
A newer LTS line does not help, because Jenkins still bundles Groovy 2.4.21 in 2.580.x.

### `@Grab` in shared library source

`@Grab` annotations resolve at Jenkins runtime via Grape/Ivy — not at Gradle build time.
Gradle's `compileGroovy` task runs in an isolated classloader that cannot resolve `@Grab` dependencies.
For tests that exercise `@Grab`-annotated code, use `JenkinsRule` (`integrationTest`) with network access, or set up a local Ivy repository pointed at the Gradle module cache.

### `ClassFilter` errors with custom `LocalLibraryRetriever`

The generated `META-INF/hudson.remoting.ClassFilter` resource whitelists `LocalLibraryRetriever` for Jenkins remoting.
If you see `ClassFilter` rejections for the generated class, ensure `generateLocalLibraryFiles` has run (it is wired as a dependency of `compileIntegrationTestJava` automatically).
