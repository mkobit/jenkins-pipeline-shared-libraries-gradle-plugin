package com.mkobit.jenkins.pipelines

import io.kotest.core.spec.style.DescribeSpec
import io.kotest.datatest.withData
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.gradle.testkit.runner.TaskOutcome
import org.gradle.util.GradleVersion
import testsupport.gradle.TestProject
import testsupport.gradle.TestedGradleVersion
import testsupport.gradle.withTestProject
import testsupport.jenkins.JenkinsCompatEntry
import testsupport.jenkins.TestedJenkinsVersion
import testsupport.jenkins.jenkinsSettings
import testsupport.kotest.JenkinsCompat
import kotlin.io.path.writeText

class SharedLibraryPluginShStepTest :
  DescribeSpec({
    tags(JenkinsCompat)

    val gradleVersion = TestedGradleVersion(GradleVersion.current().version)

    fun withSharedLibraryProject(
      e: JenkinsCompatEntry,
      block: TestProject.() -> Unit,
    ) = withTestProject {
      settingsFile.writeText(jenkinsSettings("sh-step-test"))
      buildFile.writeText(
        """
        plugins {
            id("com.mkobit.jenkins.pipelines.shared-library")
        }
        java {
            toolchain {
                languageVersion = JavaLanguageVersion.of(${e.javaVersion})
            }
        }
        sharedLibrary {
            jenkins {
                version = "${e.jenkinsVersion}"
                bomVersion = "${e.jenkinsBomVersion}"
            }
            plugins {
                plugin("org.jenkins-ci.plugins.workflow:workflow-basic-steps")
                plugin("org.jenkins-ci.plugins.workflow:workflow-durable-task-step")
            }
        }
        """.trimIndent(),
      )
      block()
    }

    describe("Jenkins pipeline using sh and bat steps") {
      withData(TestedJenkinsVersion.filtered) { jenkins ->
        withSharedLibraryProject(jenkins.entry) {
          file("vars/runOsCommand.groovy").writeText(
            """
            def call() {
                node {
                    if (isUnix()) {
                        echo "Shell ran on " + sh(script: 'uname -s', returnStdout: true).trim()
                    } else {
                        echo "Shell ran on " + bat(script: '@echo %OS%', returnStdout: true).trim()
                    }
                }
            }
            """.trimIndent(),
          )

          file("test/integration/java/com/example/RunOsCommandTest.java").writeText(
            """
            package com.example;

            import static org.junit.jupiter.api.Assertions.assertEquals;

            import jenkins.model.Jenkins;
            import org.jenkinsci.plugins.workflow.cps.CpsFlowDefinition;
            import org.jenkinsci.plugins.workflow.job.WorkflowJob;
            import org.jenkinsci.plugins.workflow.job.WorkflowRun;
            import org.junit.jupiter.api.Test;
            import org.jvnet.hudson.test.JenkinsRule;
            import org.jvnet.hudson.test.junit.jupiter.WithJenkins;

            @WithJenkins
            class RunOsCommandTest {
                @Test
                void runsTheShellOfTheOperatingSystem(JenkinsRule rule) throws Exception {
                    WorkflowJob job = rule.createProject(WorkflowJob.class);
                    job.setDefinition(new CpsFlowDefinition("runOsCommand()", true));
                    WorkflowRun run = rule.buildAndAssertSuccess(job);
                    assertEquals("${jenkins.entry.jenkinsVersion}", Jenkins.VERSION);
                    String os = System.getProperty("os.name");
                    String expected = os.startsWith("Windows") ? "Windows_NT" : os.startsWith("Mac") ? "Darwin" : "Linux";
                    rule.assertLogContains("Shell ran on " + expected, run);
                }
            }
            """.trimIndent(),
          )

          val result = runner(gradleVersion).withArguments("integrationTest").build()
          result.task(":integrationTest") shouldNotBeNull { outcome shouldBe TaskOutcome.SUCCESS }
        }
      }
    }
  })
