import com.skaldoria.buildlogic.wasmBrowser

plugins {
    id("skaldoria.compose.multiplatform")
}

group = rootProject.group
version = rootProject.version

kotlin {
    wasmBrowser(executable = true)

    sourceSets {
        val wasmJsMain by getting {
            dependencies {
                implementation(project(":skaldoria-markdown"))
                implementation(project(":skaldoria-shared-ui"))
                implementation(project(":skaldoria-presentation"))

                implementation(libs.compose.material3)
                implementation(libs.compose.material.icons.extended)
                implementation(libs.compose.components.resources)
                implementation(libs.kotlinx.coroutines.core)
            }
        }
    }
}
