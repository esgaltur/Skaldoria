import com.skaldoria.buildlogic.wasmBrowser
plugins {
    id("skaldoria.kotlin.multiplatform")
    alias(libs.plugins.kotlin.serialization)
}
kotlin {
    jvm("desktop")
    wasmBrowser(nodeTests = true)
    sourceSets {
        commonMain.dependencies {
            implementation(project(":skaldoria-markdown"))
            implementation(libs.kotlinx.serialization.core)
        }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
