import com.skaldoria.buildlogic.wasmBrowser
import com.skaldoria.buildlogic.desktopApplication

plugins {
    id("skaldoria.desktop.application")
}

group = "com.skaldoria.writer"
version = rootProject.version

kotlin {
    jvm("desktop")
    wasmBrowser()

    sourceSets {
        commonMain {
            dependencies {
                implementation(project(":skaldoria-markdown"))
                implementation(project(":skaldoria-shared-ui"))
                
                implementation(libs.compose.material3)
                implementation(libs.compose.material.icons.extended)
                implementation(libs.compose.components.resources)

                implementation(libs.kotlinx.coroutines.core)
            }
        }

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

desktopApplication(
    mainClass = "com.skaldoria.writer.MainKt",
    packageName = "SkaldoriaWriter",
    description = "Skaldoria Writer - Distraction Free Markdown Editor",
    icon = "writer",
)
