import com.skaldoria.buildlogic.wasmBrowser
plugins { id("skaldoria.kotlin.multiplatform") }
kotlin {
    wasmBrowser(executable = true)
    sourceSets.wasmJsMain.dependencies {
        implementation(project(":skaldoria-work"))
        implementation("com.esgaltur.offthread:offthread-core:0.9.0")
    }
}
