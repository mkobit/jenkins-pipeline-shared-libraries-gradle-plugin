package com.mkobit.jenkins.pipelines

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import testsupport.gradle.TestProject
import testsupport.gradle.TestedGradleVersion
import testsupport.gradle.withTestProject
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

class SharedLibraryPluginDeprecationTest :
  DescribeSpec({
    fun TestProject.problemsReport(): String =
      dir
        .resolve("build/reports/problems/problems-report.html")
        .takeIf { it.exists() }
        ?.readText()
        .orEmpty()

    describe("no deprecation warnings emitted on plugin application") {
      withData(TestedGradleVersion.all) { gradleVersion ->
        withTestProject {
          buildFile.writeText(
            """
            plugins {
                id("com.mkobit.jenkins.pipelines.shared-library")
            }
            """.trimIndent(),
          )
          val result =
            runner(gradleVersion)
              .withArguments("help", "--warning-mode=fail")
              .build()
          result.output shouldNotContain "Deprecated Gradle features were used"
        }
      }
    }

    describe("setting autoRegisterLibrary reports its removal") {
      withData(TestedGradleVersion.all) { gradleVersion ->
        withTestProject {
          // The Groovy DSL does not show the Kotlin compiler warning, so only the runtime report can pass this test.
          file("build.gradle").writeText(
            """
            plugins {
                id 'com.mkobit.jenkins.pipelines.shared-library'
            }
            sharedLibrary {
                autoRegisterLibrary = true
            }
            """.trimIndent(),
          )
          runner(gradleVersion).withArguments("help").build()
          problemsReport() shouldContain "sharedLibrary.autoRegisterLibrary is deprecated and will be removed in 0.15.0."
        }
      }
    }

    describe("a build that does not set autoRegisterLibrary has no report about it") {
      withData(TestedGradleVersion.all) { gradleVersion ->
        withTestProject {
          file("build.gradle").writeText(
            """
            plugins {
                id 'com.mkobit.jenkins.pipelines.shared-library'
            }
            sharedLibrary {
                implicit = true
            }
            """.trimIndent(),
          )
          runner(gradleVersion).withArguments("generateLocalLibraryFiles").build()
          problemsReport() shouldNotContain "autoRegisterLibrary"
        }
      }
    }
  })
