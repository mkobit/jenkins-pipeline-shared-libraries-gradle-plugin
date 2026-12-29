@file:Suppress("ktlint:standard:no-wildcard-imports", "UnstableApiUsage")

package com.mkobit.jenkins.pipelines

import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.artifacts.type.ArtifactTypeDefinition
import org.gradle.api.attributes.Category
import org.gradle.api.attributes.Usage
import org.gradle.api.component.AdhocComponentWithVariants
import org.gradle.api.plugins.jvm.JvmTestSuite
import org.gradle.api.plugins.quality.CodeNarc
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.api.tasks.compile.GroovyCompile
import org.gradle.jvm.tasks.Jar
import org.gradle.kotlin.dsl.*
import org.gradle.language.base.plugins.LifecycleBasePlugin
import org.gradle.util.GradleVersion
import kotlin.io.path.outputStream

plugins {
  groovy
  `jvm-test-suite`
  codenarc
}

java {
  toolchain {
    languageVersion = JavaLanguageVersion.of(SharedLibraryDefaults.JAVA_VERSION)
  }
}

dependencies {
  components {
    all<JenkinsPluginRule>()
    withModule<JenkinsTestHarnessServletApiRule>(
      "org.jenkins-ci.main:jenkins-test-harness",
    )
  }

  attributesSchema.attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE) {
    compatibilityRules.add(JpiCompatibilityRule::class)
  }
  attributesSchema.attribute(JenkinsPluginRule.JENKINS_ARTIFACT_ATTRIBUTE) {
    disambiguationRules.add(JenkinsArtifactDisambiguationRule::class)
  }
}

val srcDir = layout.projectDirectory.dir("src")
val varsDir = layout.projectDirectory.dir("vars")
val resourcesDir = layout.projectDirectory.dir("resources")

// Register HPI, WAR, and groovyAll configurations early (no properties set yet) so that
// the providers below can reference them before the extension is created.
// Properties are configured later via .configure { } after sharedLibrary exists.
val jenkinsPluginHpis = configurations.register(JENKINS_PLUGIN_HPIS_CONFIGURATION)
val jenkinsWar = configurations.register(JENKINS_WAR_CONFIGURATION)
val groovyAllRuntime = configurations.register(GROOVY_ALL_RUNTIME_CONFIGURATION)

// Lenient view so plain-JAR transitives that don't publish HPI are silently skipped
// rather than failing resolution when artifactType=hpi is requested globally.
// JpiCompatibilityRule makes plain JARs compatible with the HPI request; filter to actual
// .hpi/.jpi files so transitive JARs (e.g. groovy-all) don't leak onto the test classpath.
val hpiFiles: Provider<FileCollection> =
  jenkinsPluginHpis.map { cfg ->
    cfg.incoming
      .artifactView { isLenient = true }
      .artifacts
      .artifactFiles
      .filter { it.name.endsWith(".hpi") || it.name.endsWith(".jpi") }
  }
val prepareJenkinsTestPlugins =
  tasks.register<PrepareJenkinsTestPlugins>("prepareJenkinsTestPlugins") {
    description = "Lays out Jenkins plugins for installation in the embedded Jenkins"
    pluginArchives.from(hpiFiles)
    destinationDir = layout.buildDirectory.dir("jenkins-test-plugins")
  }
val jenkinsWarFile: Provider<File> =
  jenkinsWar.map { cfg -> cfg.files.single { it.extension == "war" } }

// Create the source set early so its output is available when the Jenkins wiring configureEach
// block fires. Src dirs are wired later once generateLocalLibraryFiles is registered.
val localLibraryRetrieverSourceSet =
  sourceSets.create(LOCAL_LIBRARY_RETRIEVER_SOURCE_SET)
localLibraryRetrieverSourceSet.groovy.setSrcDirs(emptyList<Any>())

abstract class JenkinsTestSuiteService : BuildService<BuildServiceParameters.None>

val sharedLibrary = extensions.create<SharedLibraryExtension>("sharedLibrary")

val jenkinsTestSuiteService =
  gradle.sharedServices.registerIfAbsent("jenkinsTestSuite", JenkinsTestSuiteService::class.java) {
    maxParallelUsages = sharedLibrary.maxParallelJenkinsTests
  }

// Each library's source is synced under its own named subdirectory so N libraries can
// coexist without collisions: build/sharedLibrarySource/{libraryName}/{src,vars,resources}.
// This naming convention is the foundation for eventual multi-library support — external
// libraries resolved from Gradle dependencies will land in sibling directories.
val sharedLibrarySourceDir: Provider<Directory> =
  sharedLibrary.libraryName.flatMap { name ->
    layout.buildDirectory.dir("sharedLibrarySource/$name")
  }

val syncSharedLibrarySource =
  tasks.register<SyncSharedLibrarySource>("syncSharedLibrarySource") {
    description = "Copies shared library source (src/, vars/, resources/) into build/sharedLibrarySource/{libraryName}/"
    group = LifecycleBasePlugin.BUILD_GROUP
    srcFiles.from(srcDir)
    varsFiles.from(varsDir)
    resourcesFiles.from(resourcesDir)
    destinationDir = sharedLibrarySourceDir
  }

val jenkinsBom =
  configurations.register(JENKINS_BOM_CONFIGURATION) {
    isCanBeResolved = false
    isCanBeConsumed = false
    description = "Jenkins BOM platform — version alignment for all Jenkins artifacts"
  }
dependencies {
  // BOM is optional: absent when bomVersion is unset (consumer opted out).
  jenkinsBom(
    sharedLibrary.jenkins.bomVersion.flatMap { bomVer ->
      sharedLibrary.jenkins.version.map { v ->
        val (major, minor) = v.split(".")
        project.dependencies.platform("io.jenkins.tools.bom:bom-$major.$minor.x:$bomVer")
      }
    },
  )
}

val jenkinsPlugin =
  configurations.register(JENKINS_PLUGIN_CONFIGURATION) {
    isCanBeResolved = false
    isCanBeConsumed = false
    description = "Jenkins HPI/JPI plugin dependencies for shared library compilation and testing"
    extendsFrom(jenkinsBom)
    fromDependencyCollector(sharedLibrary.plugins.pluginCollector)
  }

// Peer shared library dependencies — declared via `sharedLibrary { dependencies { sharedLibrary(...) } }`.
// Acts as a bucket fed by the DSL's `DependencyCollector`. Flows into:
//   - `compileOnly` on main and on every test suite: peer JAR classes available for symbol resolution
//   - `peerLibrarySource` resolvable config: source-directory variants for Jenkins runtime loading
// Mirrors the `jenkinsPlugin` collector-bucket pattern (line above).
val sharedLibraryDependencies =
  configurations.register(SHARED_LIBRARY_DEPENDENCIES_CONFIGURATION) {
    isCanBeResolved = false
    isCanBeConsumed = false
    description = "Peer Jenkins shared library dependencies"
    fromDependencyCollector(sharedLibrary.dependencies.sharedLibraryCollector)
  }

// Outgoing variant: exposes the Sync task output as a resolvable artifact so other Gradle
// projects can declare this project as a shared library source dependency.
// Registered AFTER `sharedLibraryDependencies` so the `extendsFrom` reference resolves at the
// point the variant is realized (variant attachment below triggers realization eagerly).
configurations.register(SHARED_LIBRARY_SOURCE_ELEMENTS_CONFIGURATION) {
  isCanBeResolved = false
  isCanBeConsumed = true
  description = "Shared library source files for consumption by dependent projects via variant-aware resolution"
  // Source-variant transitivity: a consumer resolving this project's source variant also receives
  // the source directories of every peer library *this* project declared via
  // `sharedLibrary { dependencies { sharedLibrary(...) } }`. Without this, a consumer C that
  // depends on A would see A's source only — never B's, even when A declared peer B itself.
  // The compile-classpath side stays compileOnly (non-transitive) by design so Jenkins' runtime
  // classloader doesn't see duplicate compiled copies; this only affects what Jenkins-runtime
  // source directories get loaded into GlobalLibraries during integrationTest.
  extendsFrom(sharedLibraryDependencies)
  attributes {
    attribute(Category.CATEGORY_ATTRIBUTE, objects.named<Category>(SHARED_LIBRARY_SOURCE_CATEGORY))
    attribute(Usage.USAGE_ATTRIBUTE, objects.named<Usage>(SHARED_LIBRARY_SOURCE_USAGE))
  }
  outgoing.artifact(syncSharedLibrarySource.flatMap { it.destinationDir }) {
    type = "directory"
    builtBy(syncSharedLibrarySource)
  }
}

// Attach the source variant to the `java` SoftwareComponent so peer-library consumers can discover
// it via project dependency metadata (`project(":lib")`) and via composite-build substitution.
// `skip()` excludes the variant from any maven-publish / ivy-publish output: the artefact is a
// directory, which the publication-side checksum/upload pipeline cannot consume. Cross-project
// resolution uses Gradle's in-memory component model, so skip() does not affect project deps or
// includeBuild substitution. Binary-GAV consumers require a future sources-JAR fallback variant.
(components["java"] as AdhocComponentWithVariants).addVariantsFromConfiguration(
  configurations.getByName(SHARED_LIBRARY_SOURCE_ELEMENTS_CONFIGURATION),
) { skip() }

// Resolvable view of peer shared libraries that selects the `sharedLibrarySourceElements` variant
// (Category=jenkins-shared-library, Usage=jenkins-shared-library-source). Each resolved artefact
// is a directory containing the peer library's `src/`, `vars/`, and `resources/`; these are
// injected into Jenkins at integration-test runtime via `test.library.N.location`.
val peerLibrarySource =
  configurations.register(PEER_LIBRARY_SOURCE_CONFIGURATION) {
    isCanBeResolved = true
    isCanBeConsumed = false
    description = "Resolved source directories of peer Jenkins shared libraries"
    extendsFrom(sharedLibraryDependencies)
    attributes {
      attribute(Category.CATEGORY_ATTRIBUTE, objects.named<Category>(SHARED_LIBRARY_SOURCE_CATEGORY))
      attribute(Usage.USAGE_ATTRIBUTE, objects.named<Usage>(SHARED_LIBRARY_SOURCE_USAGE))
    }
  }

val peerLibrarySourceFiles =
  peerLibrarySource.map { it.incoming.artifacts.artifactFiles }
dependencies {
  jenkinsPlugin(sharedLibrary.jenkins.version.map { v -> "org.jenkins-ci.main:jenkins-core:$v" })
  jenkinsPlugin(PIPELINE_GROOVY_LIB_MODULE)
  jenkinsPlugin(WORKFLOW_JOB_MODULE)
  jenkinsPlugin(WORKFLOW_BASIC_STEPS_MODULE)
  jenkinsPlugin(WORKFLOW_DURABLE_TASK_STEP_MODULE)
}

jenkinsPluginHpis.configure {
  isCanBeResolved = true
  isCanBeConsumed = false
  description = "Jenkins plugin HPI archives for embedded Jenkins runtime (integration tests)"
  extendsFrom(jenkinsPlugin)
  attributes {
    attribute(ArtifactTypeDefinition.ARTIFACT_TYPE_ATTRIBUTE, "hpi")
    attribute(JenkinsPluginRule.JENKINS_ARTIFACT_ATTRIBUTE, "hpi")
  }
}
jenkinsWar.configure {
  isCanBeResolved = true
  isCanBeConsumed = false
  description = "Jenkins WAR file for the embedded Jenkins runtime (integration tests)"
}
dependencies {
  jenkinsWar(sharedLibrary.jenkins.version.map { v -> "org.jenkins-ci.main:jenkins-war:$v@war" })
}

sourceSets.main.configure {
  java.setSrcDirs(emptyList<String>())
  groovy.setSrcDirs(listOf("src", "vars"))
  resources.setSrcDirs(listOf("resources"))
}
// Jenkins APIs are compile-only for the shared library; the library runs inside Jenkins at runtime.
// Peer shared libraries follow the same pattern — at runtime Jenkins loads the peer's source via
// our LocalLibraryRetriever, so the consumer's compiled JAR doesn't need peer classes on runtime.
configurations.compileOnly {
  extendsFrom(jenkinsPlugin)
  extendsFrom(sharedLibraryDependencies)
}

// Jenkins' CPS compiler implicitly imports org.jenkinsci.plugins.workflow.libs.Library so that
// @Library works in pipeline scripts without an explicit import statement. Replicate that here so
// vars/ scripts can use @Library the same way they would inside Jenkins.
val groovyCompilerImportsConfig =
  """
  withConfig(configuration) {
      imports {
          normal 'org.jenkinsci.plugins.workflow.libs.Library'
      }
  }
  """.trimIndent()
val groovyImportsConfigFile = layout.buildDirectory.file("tmp/compileGroovyConfig/jenkins-imports.groovy")
val generateGroovyImportsConfig =
  tasks.register("generateGroovyImportsConfig") {
    description = "Writes a Groovy compiler configuration script that adds Jenkins pipeline default imports"
    val output = groovyImportsConfigFile
    // Capture script-level val into a local before doLast so the action lambda does not pull in
    // the surrounding script object — required for configuration cache compatibility.
    val content = groovyCompilerImportsConfig
    inputs.property("content", content)
    outputs.file(output)
    doLast {
      val file = output.get().asFile
      file.parentFile.mkdirs()
      file.writeText(content)
    }
  }
tasks.named<GroovyCompile>("compileGroovy") {
  inputs.files(generateGroovyImportsConfig)
  // Set at configuration time: Gradle 9.7+ finalizes GroovyCompileOptions.configurationScriptFile
  // before execution (doFirst fails), while Gradle < 9.7 only exposes configurationScript: File.
  if (GradleVersion.current() >= GradleVersion.version("9.7")) {
    groovyOptions.configurationScriptFile.set(groovyImportsConfigFile)
  } else {
    groovyOptions.configurationScript = groovyImportsConfigFile.get().asFile
  }
}

// Integration tests need groovy-all at *runtime only* so SandboxInterceptor
// (script-security plugin) can load SqlGroovyMethods and other Groovy 2.4 DGM classes
// that no longer exist in the groovy-3.x module jars. An isolated configuration bypasses
// the groovy-all exclusion on implementation, keeping it off the compile classpath.
//
// FUTURE: this injection is currently unconditional. Once a Jenkins version removes
// groovy-all from the WAR (Jenkins has not done so through 2.541.1 as of 2026-05-04 —
// see `findGroovyAllThreshold` in the root project), this should become conditional via a
// ComponentMetadataRule on jenkins-core: resolve the WAR artifact for the selected Jenkins
// version, inspect WEB-INF/lib/ for groovy-all-*.jar, and skip adding groovyAllRuntime when
// it is absent. Design sketch:
//   dependencies.components.withModule("org.jenkins-ci.main:jenkins-core", GroovyAllCapabilityRule::class.java)
// where GroovyAllCapabilityRule adds a "provides groovy-all" capability to variants where the
// WAR bundles it, and the integrationTestGroovyAllRuntime configuration requires that
// capability — making Gradle skip the add when jenkins-core no longer satisfies it.
// Track via GitHub issue (file after this branch merges). See docs/06-backlog.md M7.
groovyAllRuntime.configure {
  isCanBeResolved = true
  isCanBeConsumed = false
}
dependencies {
  groovyAllRuntime(SharedLibraryDefaults.GROOVY_ALL_COORDINATES)
}

val generateLocalLibraryFiles =
  tasks.register<GenerateLocalLibraryFiles>("generateLocalLibraryFiles") {
    description = "Generates LocalLibraryRetriever and SharedLibraryAutoRegistrar source files"
    javaOutputDir = layout.buildDirectory.dir("generated-src/localLibraryRetriever/java")
    resourcesOutputDir = layout.buildDirectory.dir("generated-src/localLibraryRetriever/resources")
    generateAutoRegistrar = sharedLibrary.autoRegisterLibrary
  }

// Dedicated source set for generated helper classes (LocalLibraryRetriever,
// SharedLibraryAutoRegistrar). Kept separate from integrationTest so the generated
// artifacts are compiled once and shared across all Jenkins test suites,
// rather than re-compiled per suite.
localLibraryRetrieverSourceSet.java.setSrcDirs(listOf(generateLocalLibraryFiles.flatMap { it.javaOutputDir }))
localLibraryRetrieverSourceSet.resources.setSrcDirs(listOf(generateLocalLibraryFiles.flatMap { it.resourcesOutputDir }))

// Jenkins APIs are needed to compile LocalLibraryRetriever / SharedLibraryAutoRegistrar.
configurations.named(localLibraryRetrieverSourceSet.compileOnlyConfigurationName) {
  extendsFrom(jenkinsPlugin)
}

testing {
  suites {
    // TODO(gradle/gradle#28162): Gradle does not generate a KotlinDSL accessor for extensions
    // registered on JvmTestSuite instances via configureEach — suites must be accessed by name.
    // https://github.com/gradle/gradle/issues/28162
    named<JvmTestSuite>("test") {
      useJUnitJupiter()
      sources {
        java.setSrcDirs(listOf("test/unit/java"))
        groovy.setSrcDirs(listOf("test/unit/groovy"))
        resources.setSrcDirs(listOf("test/unit/resources"))
      }
      dependencies {
        implementation(sharedLibrary.pipelineUnitVersion.map { v -> dependencyFactory.create("com.lesfurets:jenkins-pipeline-unit:$v") })
        runtimeOnly(SharedLibraryDefaults.IVY_COORDINATES)
      }
    }
  }
}

// JvmTestSuite and Project both extend ExtensionAware. Inside this lambda Kotlin resolves
// bare `extensions` to Project.extensions (outer scope). The explicit cast reaches the suite's
// own container. The extension is registered eagerly — before integrationTest and any
// user-registered suites — so Gradle's KotlinDSL accessor generator produces a
// `val JvmTestSuite.jenkins` accessor for consumer build scripts.
//
// The harness deps are lazy providers that resolve to absent when useTestHarness = false —
// the same deferred-evaluation guarantee as withDependencies, without leaving the suite model.
testing.suites.withType<JvmTestSuite>().configureEach {
  val jenkinsExt =
    (this as ExtensionAware)
      .extensions
      .create<JenkinsTestSuiteExtension>("jenkins")
      .also { it.useTestHarness.convention(false) }
  configurations.named(sources.implementationConfigurationName) {
    extendsFrom(jenkinsPlugin)
    exclude(mapOf("group" to "org.codehaus.groovy", "module" to "groovy-all"))
  }
  // Peer classes are compile-only for test code. On the runtime classpath they would shadow
  // Jenkins' own compile-from-source loader and load via AppClassLoader instead, breaking
  // cross-library type visibility between peers in a pipeline run.
  configurations.named(sources.compileOnlyConfigurationName) {
    extendsFrom(sharedLibraryDependencies)
  }
  dependencies {
    implementation(SharedLibraryDefaults.GROOVY_COORDINATES)
    implementation(
      jenkinsExt.useTestHarness
        .filter { it }
        .map { dependencyFactory.create("org.jenkins-ci.main:jenkins-test-harness:${SharedLibraryDefaults.TEST_HARNESS_VERSION}") },
    )
    implementation(
      jenkinsExt.useTestHarness
        .filter { it }
        .map { dependencyFactory.create(localLibraryRetrieverSourceSet.output) },
    )
    implementation(
      jenkinsExt.useTestHarness
        .filter { it }
        .map { dependencyFactory.create(SharedLibraryDefaults.IVY_COORDINATES) },
    )
  }

  // Hoist script-level references into local vals so the Provider chains and task action lambdas
  // below do not capture the surrounding script object — required for configuration cache.
  val capturedLibraryName = sharedLibrary.libraryName
  val capturedLibraryImplicit = sharedLibrary.implicit
  val capturedDependencySpecs = sharedLibrary.dependencies.specs
  val capturedPeerLibrarySource = peerLibrarySource
  val capturedPeerLibrarySourceFiles = peerLibrarySourceFiles
  val syncTaskProvider = tasks.named<SyncSharedLibrarySource>("syncSharedLibrarySource")
  val unitTestTaskProvider = tasks.test
  val capturedJenkinsTestSuiteService = jenkinsTestSuiteService
  val capturedHpiFiles = hpiFiles
  val capturedTestPluginsDir = prepareJenkinsTestPlugins.flatMap { it.destinationDir }
  val capturedGroovyAllRuntime = groovyAllRuntime
  val capturedJenkinsWarFile = jenkinsWarFile

  // Resolved peer library metadata — maps each artifact back to its DSL spec to derive
  // libraryName and implicit. Computed once per suite; injected into every target task.
  //
  // The intermediate `moduleVersionByComponent` map is computed outside the inner zip combiner
  // and captured as a plain Map — keeping the Configuration (cfg) out of the combiner closure,
  // which is what the configuration cache serializes.
  val peerLibraryEntries =
    capturedPeerLibrarySource.flatMap { cfg ->
      // Composite build substitution: a GAV dependency resolved via includeBuild() produces a
      // ProjectComponentIdentifier whose projectPath is ":" (the root of the included build),
      // losing the original group:artifact identity. Retain it by consulting resolutionResult,
      // which preserves the declared module version even after substitution.
      val moduleVersionByComponent: Map<ComponentIdentifier, String> =
        cfg.incoming.resolutionResult.allComponents
          .mapNotNull { c -> c.moduleVersion?.let { mv -> c.id to "${mv.group}:${mv.name}" } }
          .toMap()
      cfg.incoming.artifacts.resolvedArtifacts.zip(capturedDependencySpecs) { artifacts, specs ->
        val specByIdentifier: Map<String, PeerLibrarySpec> = specs.associateBy { it.identifier.get() }
        artifacts.map { artifact ->
          val owner = artifact.id.componentIdentifier
          val ownerId: String =
            when (owner) {
              is ModuleComponentIdentifier -> {
                "${owner.group}:${owner.module}"
              }

              is ProjectComponentIdentifier -> {
                // Prefer the retained module GAV when the project path is ":" (composite root),
                // otherwise the project path identifies the subproject within the same build.
                moduleVersionByComponent[owner]?.takeIf { owner.projectPath == ":" }
                  ?: owner.projectPath
              }

              else -> {
                owner.displayName
              }
            }
          val spec = specByIdentifier[ownerId]
          val defaultName = ownerId.substringAfterLast(":").ifEmpty { ownerId }
          SharedLibraryEntry(
            libraryName = spec?.libraryName?.getOrElse(defaultName) ?: defaultName,
            locationPath = artifact.file.absolutePath,
            implicit = spec?.implicit?.getOrElse(true) ?: true,
          )
        }
      }
    }

  // Capture the resolved peer library entries into a local before the targets.configureEach block
  // so the per-target Provider chain does not pick up the script-level binding name.
  val capturedPeerLibraryEntries = peerLibraryEntries

  targets.configureEach {
    testTask.configure {
      // Library metadata (self + peers) is exposed on every suite — useTestHarness only gates the
      // embedded Jenkins runtime wiring below. JPU tests in the default `test` suite read these
      // system properties to register peer libraries dynamically.
      val selfLibraryEntry =
        syncTaskProvider.flatMap { it.destinationDir }.map { dir ->
          SharedLibraryEntry(
            libraryName = capturedLibraryName.get(),
            locationPath = dir.asFile.absolutePath,
            implicit = capturedLibraryImplicit.get(),
          )
        }
      jvmArgumentProviders.add(
        objects.newInstance<SharedLibrariesArgumentProvider>().apply {
          entries = selfLibraryEntry.zip(capturedPeerLibraryEntries) { self, peers -> listOf(self) + peers }
          sourceDirectories.from(syncTaskProvider.flatMap { it.destinationDir })
          sourceDirectories.from(capturedPeerLibrarySourceFiles)
        },
      )

      if (!jenkinsExt.useTestHarness.getOrElse(false)) return@configure

      // Embedded Jenkins (JenkinsRule) wiring — only for suites that opt in.
      val suiteJenkinsDir = layout.buildDirectory.dir("jenkins-for-test/$name")
      mustRunAfter(unitTestTaskProvider)
      usesService(capturedJenkinsTestSuiteService)
      jvmArgumentProviders.add(
        objects.newInstance<BuildDirJvmArgumentProvider>().apply {
          dir = suiteJenkinsDir
        },
      )
      outputs.dir(suiteJenkinsDir)
      // HPI archives require attribute-based resolution (artifactType=hpi) set up at the
      // project level — must be added via classpath += rather than suite.dependencies.
      classpath += files(capturedHpiFiles)
      classpath += files(capturedTestPluginsDir)
      // groovy-all:2.4 is required by CpsFlowDefinition at runtime. classpath += bypasses
      // version-conflict resolution intentionally: without it, Gradle would prefer groovy:3.x.
      classpath += files(capturedGroovyAllRuntime)
      maxParallelForks = 1
      maxHeapSize = SharedLibraryDefaults.INTEGRATION_TEST_MAX_HEAP_SIZE
      jvmArgumentProviders.add(
        objects.newInstance<JenkinsWarJvmArgumentProvider>().apply {
          warFile.fileProvider(capturedJenkinsWarFile)
        },
      )
      jvmArgs(
        "-XX:+ExitOnOutOfMemoryError",
        "-XX:+UseG1GC",
      )
      // Jenkins uses XStream, Guice, and other reflection-heavy libraries that
      // require access to JDK internals sealed by Java 9+ strong encapsulation.
      jvmArgs(
        "--add-opens=java.base/java.util=ALL-UNNAMED",
        "--add-opens=java.base/java.lang=ALL-UNNAMED",
        "--add-opens=java.base/java.lang.reflect=ALL-UNNAMED",
        "--add-opens=java.base/java.text=ALL-UNNAMED",
        "--add-opens=java.base/java.util.concurrent=ALL-UNNAMED",
        "--add-opens=java.desktop/java.awt=ALL-UNNAMED",
      )
    }
  }
}

val integrationTestSuite =
  testing.suites.register<JvmTestSuite>(INTEGRATION_TEST_SUITE) {
    sources {
      java.setSrcDirs(listOf("test/integration/java"))
      groovy.setSrcDirs(listOf("test/integration/groovy"))
      resources.setSrcDirs(listOf("test/integration/resources"))
    }
    jenkins.useTestHarness = true
  }

tasks.check {
  dependsOn(integrationTestSuite)
}

tasks {
  register<Jar>("sourcesJar") {
    description = "Assembles a JAR of the source"
    archiveClassifier = "sources"
    from(sourceSets.main.map { it.allSource })
  }
  register<Jar>("groovydocJar") {
    description = "Assembles the Groovydoc JAR"
    archiveClassifier = "javadoc"
    from(tasks.groovydoc.map { it.destinationDir })
  }
}
val ivy =
  configurations.register(IVY_CONFIGURATION) {
    isCanBeResolved = true
    isCanBeConsumed = false
    description = "Ivy for @Grab support in shared library Groovy sources"
  }
dependencies {
  ivy(SharedLibraryDefaults.IVY_COORDINATES)
}
tasks.withType<GroovyCompile>().configureEach {
  groovyClasspath += files(ivy)
}

// Enhanced Classpath Rules (rulesets/jenkins.xml) need Jenkins JARs to resolve
// type hierarchies (Serializable checks, CPS annotations, etc.), and the compiled
// class output so the rules can inspect the actual class hierarchy.
// compileGroovyTask captured outside so the TaskProvider.flatMap overload is used
// (inside configureEach, Kotlin resolves flatMap to Iterable.flatMap instead).
// files() wraps the providers into FileCollection; Gradle traces through them to
// infer the compileGroovy task dependency via @InputFiles — no dependsOn needed.
val compileGroovyTask = tasks.compileGroovy
tasks.withType<CodeNarc>().configureEach {
  compilationClasspath +=
    files(
      sourceSets.main.map { it.compileClasspath },
      compileGroovyTask.flatMap { it.destinationDirectory },
    )
}

// Extract bundled XML configs to build-dir files with .xml extensions so CodeNarc
// parses them as XML rather than as Groovy DSL scripts. getResourceAsStream works
// in both JAR and IDE classpath-directory layouts; fromArchiveEntry would require
// a concrete archive file and fails when resources are unpacked during development.
val jenkinsConfigFile = layout.buildDirectory.file("generated/codenarc/codenarc-jenkins.xml")
val extractJenkinsCodeNarcConfig =
  tasks.register<ExtractJenkinsCodeNarcConfig>("extractJenkinsCodeNarcConfig") {
    group = "build setup"
    description = "Extracts the bundled Jenkins CodeNarc XML ruleset into the build directory."
    outputFile = jenkinsConfigFile
  }
val codenarcJenkinsMain =
  tasks.register<CodeNarc>("codenarcJenkinsMain") {
    description = "Runs Jenkins CPS/Serializable CodeNarc rules against the main source set."
    setSource(sourceSets.main.map { it.groovy })
    dependsOn(extractJenkinsCodeNarcConfig)
    config = resources.text.fromFile(jenkinsConfigFile)
    codenarcClasspath = files(configurations.codenarc)
  }

val defaultCodeNarcConfigFile = layout.buildDirectory.file("generated/codenarc/shared-library-default.xml")
val extractDefaultCodeNarcConfig =
  tasks.register<ExtractDefaultCodeNarcConfig>("extractDefaultCodeNarcConfig") {
    group = "build setup"
    description = "Extracts the bundled default CodeNarc XML ruleset into the build directory."
    outputFile = defaultCodeNarcConfigFile
  }

// Wire the bundled-default config onto every auto-created CodeNarc task except codenarcJenkinsMain.
// The consumer's codenarc.configFile is checked at task configuration time (inside configureEach,
// which runs lazily after all build scripts have been evaluated). If it exists on disk it is used
// directly; otherwise the bundled default is substituted.
tasks.withType<CodeNarc>().configureEach {
  if (name != "codenarcJenkinsMain") {
    dependsOn(extractDefaultCodeNarcConfig)
    val consumerFile = codenarc.configFile
    config =
      if (consumerFile.exists()) {
        resources.text.fromFile(consumerFile)
      } else {
        resources.text.fromFile(defaultCodeNarcConfigFile)
      }
  }
}

tasks.check {
  dependsOn(codenarcJenkinsMain)
}
