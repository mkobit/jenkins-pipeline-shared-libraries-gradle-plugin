package com.mkobit.jenkins.pipelines

import org.gradle.api.DefaultTask
import org.gradle.api.InvalidUserDataException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.tasks.InputFiles
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.util.jar.JarFile
import javax.inject.Inject

/**
 * Lays out plugin archives so that `jenkins-test-harness` installs them in the embedded Jenkins.
 *
 * The harness reads the classpath resource `test-dependencies/index`, which lists one plugin ID per
 * line, and installs the `<plugin ID>.jpi` file next to it. Without the index, plugin classes load
 * from the test classpath, but `PluginManager.getPlugin(...)` returns null. Steps that look up their
 * own plugin, such as `sh` and `bat` in `durable-task`, then fail.
 */
@DisableCachingByDefault(because = "Copies files that Gradle already has in the module cache")
abstract class PrepareJenkinsTestPlugins : DefaultTask() {
  @get:Inject
  abstract val fileSystemOperations: FileSystemOperations

  @get:InputFiles
  @get:PathSensitive(PathSensitivity.NAME_ONLY)
  abstract val pluginArchives: ConfigurableFileCollection

  /** Classpath root that contains the `test-dependencies` directory. */
  @get:OutputDirectory
  abstract val destinationDir: DirectoryProperty

  @TaskAction
  fun prepare() {
    val pluginIds = pluginArchives.files.associateWith { pluginId(it) }
    fileSystemOperations.sync {
      from(pluginArchives)
      eachFile { name = "${pluginIds.getValue(file)}.jpi" }
      into(destinationDir.dir(TEST_DEPENDENCIES))
    }
    destinationDir
      .file("$TEST_DEPENDENCIES/index")
      .get()
      .asFile
      .writeText(pluginIds.values.sorted().joinToString("\n", postfix = "\n"))
  }

  private fun pluginId(archive: File): String =
    JarFile(archive).use { it.manifest?.mainAttributes?.getValue("Short-Name") }
      ?: throw InvalidUserDataException("$archive is not a Jenkins plugin: its manifest has no Short-Name")

  private companion object {
    const val TEST_DEPENDENCIES = "test-dependencies"
  }
}
