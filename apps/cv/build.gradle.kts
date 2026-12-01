import com.skaldoria.buildlogic.wasmBrowser
import com.skaldoria.buildlogic.desktopApplication

plugins {
    id("skaldoria.desktop.application")
}

group = "com.skaldoria.cv"
version = rootProject.version

kotlin {
    jvm("desktop")
    wasmBrowser()

    sourceSets {
        commonMain {
            dependencies {
                implementation(project(":skaldoria-cv-core"))
                implementation(project(":skaldoria-shared-ui"))
                // The shared line grammar and highlight tokenizer. Without this the editor's
                // highlighter reimplemented both, and drifted from CvMarkdownAdapter.
                implementation(project(":skaldoria-markdown"))
                implementation(libs.compose.material3)
                implementation(libs.compose.material.icons.extended)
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
                implementation(compose.desktop.currentOs)
                // Test-only, as in :skaldoria-cv-core — reads back what the hand-rolled writer
                // produced, here through the real Compose measurer rather than a fake.
                implementation(libs.pdfbox)
            }
        }
    }
}

desktopApplication(
    mainClass = "com.skaldoria.cv.MainKt",
    packageName = "SkaldoriaCV",
    description = "Skaldoria CV - Markdown CV and resume authoring",
    icon = "cv",
)
