import com.skaldoria.buildlogic.wasmBrowser

plugins {
    id("skaldoria.compose.multiplatform")
    id("com.esgaltur.offthread")
}

group = rootProject.group
version = rootProject.version

offthread {
    kernel.set(":skaldoria-worker")
    urlPrefix.set("workers/")
    packageName.set("com.skaldoria.web")
}

kotlin {
    wasmBrowser(executable = true)

    sourceSets {
        val wasmJsMain by getting {
            dependencies {
                implementation(project(":skaldoria-markdown"))
                implementation(project(":skaldoria-shared-ui"))
                implementation(project(":skaldoria-presentation"))
                implementation(project(":skaldoria-writer"))
                implementation(project(":skaldoria-canvas"))
                implementation(project(":skaldoria-cv"))
                implementation(project(":skaldoria-cv-core"))
                implementation(project(":skaldoria-work"))

                implementation(libs.compose.material3)
                implementation(libs.compose.material.icons.extended)
                implementation(libs.compose.components.resources)
                implementation(libs.kotlinx.coroutines.core)
            }
        }
    }
}
