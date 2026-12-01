import com.skaldoria.buildlogic.wasmBrowser
plugins { id("skaldoria.kotlin.multiplatform") }
kotlin {
    jvm("desktop")
    wasmBrowser()
    sourceSets {
        commonMain.dependencies { implementation(libs.kotlinx.coroutines.core) }
        getByName("desktopMain").dependencies { implementation(project(":skaldoria-markdown")) }
    }
}
