import com.skaldoria.buildlogic.wasmBrowser

plugins {
    id("skaldoria.compose.multiplatform")
}

group = "com.skaldoria"
version = rootProject.version

kotlin {
    jvm("desktop")
    wasmBrowser()

    sourceSets {
        commonMain.dependencies {
            implementation(project(":skaldoria-markdown"))
            implementation(libs.compose.material3)
            implementation(libs.compose.material.icons.extended)
            implementation(libs.compose.components.resources)
            implementation(libs.kotlinx.datetime)
        }

        commonTest.dependencies {
            implementation(kotlin("test"))
        }

        getByName("desktopMain") {
            dependencies {
                implementation(compose.desktop.currentOs)
            }
        }
    }
}
