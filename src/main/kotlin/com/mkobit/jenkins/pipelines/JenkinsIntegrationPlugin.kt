package com.mkobit.jenkins.pipelines

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.problems.ProblemGroup
import org.gradle.api.problems.ProblemId
import org.gradle.api.problems.Problems
import org.gradle.api.problems.Severity
import javax.inject.Inject

/** Reports the deprecation of the former Jenkins integration plugin. */
@Suppress("UnstableApiUsage")
abstract class JenkinsIntegrationPlugin
  @Inject
  constructor(
    private val problems: Problems,
  ) : Plugin<Project> {
    override fun apply(project: Project) {
      problems.reporter.report(DEPRECATED_PLUGIN_ID) {
        severity(Severity.WARNING)
        details("The Jenkins integration tasks were removed in 0.11.0 and have no replacement.")
        solution("Remove com.mkobit.jenkins.pipelines.jenkins-integration from your build.")
      }
    }

    companion object {
      private val DEPRECATED_PLUGIN_ID =
        ProblemId.create(
          "jenkins-integration-deprecated",
          "The com.mkobit.jenkins.pipelines.jenkins-integration plugin is deprecated.",
          ProblemGroup.create("com.mkobit.jenkins.pipelines", "Jenkins Pipeline Shared Libraries"),
        )
    }
  }
