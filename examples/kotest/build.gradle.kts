plugins {
    id("com.mkobit.jenkins.pipelines.shared-library")
    kotlin("jvm") version "2.5.0"
}

testing {
    suites {
        named<JvmTestSuite>("test") {
            sources {
                kotlin.setSrcDirs(listOf("test/unit/kotlin"))
            }
            dependencies {
                implementation(platform("io.kotest:kotest-bom:6.2.7"))
                implementation("io.kotest:kotest-framework-engine")
                implementation("io.kotest:kotest-assertions-core")
                implementation("io.kotest:kotest-extensions-decoroutinator")
                runtimeOnly("io.kotest:kotest-runner-junit5")
            }
        }
        named<JvmTestSuite>("integrationTest") {
            useJUnitJupiter()
            sources {
                kotlin.setSrcDirs(listOf("test/integration/kotlin"))
            }
            dependencies {
                implementation(platform("io.kotest:kotest-bom:6.2.7"))
                implementation("io.kotest:kotest-framework-engine")
                implementation("io.kotest:kotest-assertions-core")
                implementation("io.kotest:kotest-extensions-decoroutinator")
                runtimeOnly("io.kotest:kotest-runner-junit5")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.11.0")
            }
        }
    }
}
