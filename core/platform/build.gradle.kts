import com.skaldoria.buildlogic.wasmBrowser
plugins { id("skaldoria.kotlin.multiplatform") }
kotlin {
    jvm("desktop")
    wasmBrowser()
    sourceSets {
        commonMain.dependencies { implementation(libs.kotlinx.coroutines.core) }
        commonTest.dependencies { implementation(kotlin("test")) }
        getByName("desktopMain").dependencies { implementation(project(":skaldoria-markdown")) }
    }
}
