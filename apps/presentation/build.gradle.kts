import com.skaldoria.buildlogic.desktopApplication
import com.skaldoria.buildlogic.registerBuildInfo
import com.skaldoria.buildlogic.wasmBrowser

plugins {
    id("skaldoria.desktop.application")
}

group = rootProject.group
version = rootProject.version

/** `com.skaldoria.BuildInfo`, generated from the root project's single version authority. */
val generateBuildInfo = registerBuildInfo("com.skaldoria")

kotlin {
    jvm("desktop")
    wasmBrowser()

    sourceSets {
        commonMain {
            kotlin.srcDir(generateBuildInfo)

            dependencies {
                implementation(project(":skaldoria-markdown"))
                implementation(project(":skaldoria-shared-ui"))

                implementation(libs.compose.material3)
                implementation(libs.compose.material.icons.extended)
                implementation(libs.compose.components.resources)
                implementation(libs.kotlinx.coroutines.core)
            }
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        getByName("desktopMain") {
            dependencies {
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
            }
        }

        getByName("desktopTest") {
            dependencies {
                implementation(kotlin("test-junit5"))
                implementation(libs.junit.jupiter)
                implementation(libs.playwright)
                implementation(libs.pdfbox)
                @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
                implementation(compose.uiTest)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()

    // Several integration tests intentionally consume root-level examples and README content.
    // Pin the repository root instead of depending on Gradle's implicit working-directory
    // choice, which changed when the application moved out of the root project.
    workingDir = rootProject.projectDir

    systemProperty(
        "skaldoria.configDir",
        layout.buildDirectory.dir("test-config").get().asFile.absolutePath
    )

    if (providers.gradleProperty("skipRenderTests").isPresent) {
        systemProperty("skaldoria.skipRenderTests", "true")
    }

    // Browser tests need a Chromium build, which Playwright downloads on first use. Offline
    // machines can stand them down explicitly; they are then reported as skipped, not passed.
    if (providers.gradleProperty("skipBrowserTests").isPresent) {
        systemProperty("skaldoria.skipBrowserTests", "true")
    } else {
        dependsOn(":skaldoria-web:wasmJsBrowserDistribution")
    }
}

desktopApplication(
    mainClass = "com.skaldoria.MainKt",
    packageName = "Skaldoria",
    description = "Skaldoria - Native Markdown Presentation Studio",
    icon = "app",
)
