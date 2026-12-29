import org.gradle.api.tasks.Input

data class JenkinsLtsEntry(
  @get:Input val lts: String,
  @get:Input val version: String,
  @get:Input val bomVersion: String,
  /** Lowest Java version that this Jenkins line runs on. */
  @get:Input val javaVersion: Int,
)
