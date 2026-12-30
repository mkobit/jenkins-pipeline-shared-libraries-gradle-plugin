package com.mkobit.jenkins.pipelines

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.string.shouldContain
import testsupport.gradle.TestedGradleVersion
import testsupport.gradle.withTestProject
import kotlin.io.path.readText
import kotlin.io.path.writeText

class JenkinsIntegrationPluginTest :
  DescribeSpec({
    describe("the deprecated Jenkins integration plugin reports a warning and adds no tasks") {
      withData(TestedGradleVersion.all) { gradleVersion ->
        withTestProject {
          buildFile.writeText(
            """
            plugins {
                id("com.mkobit.jenkins.pipelines.jenkins-integration") apply false
            }

            val taskNamesBefore = tasks.names.toSet()
            pluginManager.apply("com.mkobit.jenkins.pipelines.jenkins-integration")
            check(tasks.names == taskNamesBefore) { "The Jenkins integration plugin changed the tasks." }
            """.trimIndent(),
          )
          runner(gradleVersion).withArguments("help", "--warning-mode=fail").build()

          dir.resolve("build/reports/problems/problems-report.html").readText() shouldContain
            "The com.mkobit.jenkins.pipelines.jenkins-integration plugin is deprecated."
        }
      }
    }
  })
