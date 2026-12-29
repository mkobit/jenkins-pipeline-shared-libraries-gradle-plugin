import com.mkobit.jenkins.pipelines.jenkins

plugins {
    id("com.mkobit.jenkins.pipelines.shared-library")
}

testing {
    suites {
        named<JvmTestSuite>("integrationTest") {
            useSpock("2.3-groovy-3.0")
            sources {
                groovy.setSrcDirs(listOf("test/integration/groovy"))
            }
            dependencies {
                // JenkinsRule uses JUnit 4 @Rule; spock-junit4 wires that into Spock 2.x.
                implementation("org.spockframework:spock-junit4:2.5-groovy-3.0")
            }
        }
        // Spock 1.3 is built for Groovy 2.4, the version that Jenkins runs, so sandbox=true works.
        // It uses JUnit 4. Do not upgrade it to Spock 2.x, which has no Groovy 2.4 release.
        register<JvmTestSuite>("sandboxIntegrationTest") {
            useJUnit("4.13.2")
            jenkins.useTestHarness = true
            sources {
                groovy.setSrcDirs(listOf("test/sandbox-integration/groovy"))
            }
            dependencies {
                // The plugin supplies Groovy 2.4.21.
                implementation("org.spockframework:spock-core:1.3-groovy-2.4") {
                    exclude(group = "org.codehaus.groovy")
                }
            }
            targets.configureEach {
                tasks.check { dependsOn(testTask) }
            }
        }
    }
}
