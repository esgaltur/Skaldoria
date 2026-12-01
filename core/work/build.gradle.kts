import com.skaldoria.buildlogic.wasmBrowser
plugins {
    id("skaldoria.kotlin.multiplatform")
    alias(libs.plugins.kotlin.serialization)
}
kotlin {
    jvm()
    wasmBrowser(nodeTests = true)
    sourceSets {
        commonMain.dependencies {
            api(project(":skaldoria-canvas-core"))
            api(project(":skaldoria-cv-core"))
            api("com.esgaltur.offthread:offthread-core:0.9.0")
            implementation(libs.kotlinx.serialization.cbor)
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmTest.dependencies { implementation(libs.pdfbox) }
    }
}
tasks.withType<Test>().configureEach { workingDir = rootProject.projectDir }
