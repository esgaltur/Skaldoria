import com.skaldoria.buildlogic.wasmBrowser
plugins {
    id("skaldoria.kotlin.multiplatform")
    alias(libs.plugins.kotlin.serialization)
}
group = "com.skaldoria.cv"
version = rootProject.version
kotlin {
    jvm()
    wasmBrowser(nodeTests = true)
    sourceSets {
        commonMain.dependencies { api(project(":skaldoria-markdown")) }
        commonMain.dependencies { implementation(libs.kotlinx.serialization.core) }
        commonTest.dependencies { implementation(kotlin("test")) }
        jvmTest.dependencies { implementation(libs.pdfbox) }
    }
}
tasks.withType<Test>().configureEach { workingDir = rootProject.projectDir }
// Preserve the historical verification entry point used by local release scripts.
tasks.register("test") { dependsOn("jvmTest") }
