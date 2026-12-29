import org.gradle.util.GradleVersion

open class TestMatrix {
  val current: String = GradleVersion.current().version

  val gradleVersions: List<String> =
    listOf("9.4.1", "9.5.1", "9.6.1", "9.7.1", "9.8.2", "9.9.4")
      .map { GradleVersion.version(it) }
      .filter { it != GradleVersion.current() }
      .sorted()
      .map { it.version }

  val javaVersions: List<Int> = listOf(21, 25)

  val jenkinsLtsEntries: List<JenkinsLtsEntry> =
    listOf(
      JenkinsLtsEntry("2.479.x", "2.479.1", "5054.v620b_5d2b_d5e6", 17),
      JenkinsLtsEntry("2.528.x", "2.528.3", "6398.v1d26a_dd495e2", 17),
      JenkinsLtsEntry("2.541.x", "2.541.3", "6364.v16b_76a_4023c7", 17),
      // Jenkins requires Java 21 from this line.
      // Later 2.555.x BOMs (7312 to 7499) pin the workflow-cps "tests" JAR to a release for Jenkins 2.568.
      // Gradle applies the highest version to the whole module, and then Jenkins 2.555 cannot run a pipeline.
      JenkinsLtsEntry("2.555.x", "2.555.3", "7280.ve2096dda_41b_9", 21),
      JenkinsLtsEntry("2.568.x", "2.568.3", "7697.v3f53f37cb_358", 21),
      JenkinsLtsEntry("2.580.x", "2.580.3", "7697.v3f53f37cb_358", 21),
    )

  /** CI fan-out variants: one per Gradle version, Jenkins LTS, and additional Java version. */
  val variants: List<FunctionalTestVariant> =
    gradleVersions.map { version ->
      FunctionalTestVariant(
        taskName = "functionalTestGradle${version.replace(".", "_")}",
        gradleVersion = version,
        tagFilter = "!JenkinsCompat",
      )
    } +
      jenkinsLtsEntries.map { entry ->
        FunctionalTestVariant(
          taskName = "functionalTestJenkins${entry.lts.replace(".", "").replace("x", "")}",
          jenkinsEntries = listOf(entry),
          tagFilter = "JenkinsCompat",
        )
      } +
      javaVersions.map { java ->
        FunctionalTestVariant(
          taskName = "functionalTestJava$java",
          gradleVersion = GradleVersion.current().version,
          javaVersion = java,
          tagFilter = "!JenkinsCompat",
        )
      }
}
