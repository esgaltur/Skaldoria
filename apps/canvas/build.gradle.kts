import com.skaldoria.buildlogic.wasmBrowser
import com.skaldoria.buildlogic.desktopApplication
import com.skaldoria.buildlogic.registerBuildInfo

plugins {
    id("skaldoria.desktop.application")
}

group = "com.skaldoria.canvas"
version = rootProject.version

/** `com.skaldoria.canvas.BuildInfo`, so the running Canvas app can report its own version. */
val generateBuildInfo = registerBuildInfo("com.skaldoria.canvas")

kotlin {
    jvm("desktop")
    wasmBrowser()

    sourceSets {
        commonMain {
            // Passing the task provider (not a path) lets Gradle wire the dependency itself.
            kotlin.srcDir(generateBuildInfo)

            dependencies {
                api(project(":skaldoria-canvas-core"))
                implementation(project(":skaldoria-markdown"))
                implementation(project(":skaldoria-shared-ui"))
                
                implementation(libs.compose.material3)
                implementation(libs.compose.material.icons.extended)
                implementation(libs.compose.components.resources)

                implementation(libs.kotlinx.coroutines.core)
            }
        }

        getByName("wasmJsMain").dependencies { implementation(project(":skaldoria-work")) }

        getByName("desktopMain").dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
        }

        getByName("desktopTest") {
            dependencies {
                implementation(kotlin("test"))
                @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
                implementation(compose.uiTest)
                implementation(compose.desktop.currentOs)
            }
        }
    }
}

tasks.withType<Test>().configureEach {
    // Tests read the repository-root sample canvas. Pin the root rather than relying on the
    // module directory, whose depth changed when modules moved under apps/.
    workingDir = rootProject.projectDir
}

desktopApplication(
    mainClass = "com.skaldoria.canvas.MainKt",
    packageName = "SkaldoriaCanvas",
    description = "Skaldoria Canvas - Spatial Markdown Whiteboard & Presentation Compiler",
    icon = "canvas",
)
