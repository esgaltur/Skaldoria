import com.skaldoria.buildlogic.wasmBrowser

plugins { id("skaldoria.kotlin.multiplatform") }

group = "com.skaldoria"

/**
 * Lightweight Kotlin/Wasm DOM shell for Skaldoria's static HTML pages:
 * - Landing page & suite app-switcher (`/`)
 * - Markdown syntax guide (`/guide/`)
 *
 * Drives real HTML via `kotlinx.browser` without booting the heavy Compose/Skiko suite
 * bundle (`skaldoria-web.js`), sharing typed account models from `:skaldoria-accounts-client`.
 *
 * `apps/web` bundles this production distribution under `site/` through `siteDistribution`.
 */
kotlin {
    wasmBrowser(executable = true)

    sourceSets {
        wasmJsMain.dependencies {
            implementation(project(":skaldoria-accounts-client"))
            implementation(libs.kotlinx.browser)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}

val siteDistribution by configurations.creating {
    isCanBeConsumed = true
    isCanBeResolved = false
}

artifacts {
    add(siteDistribution.name, layout.buildDirectory.dir("dist/wasmJs/productionExecutable")) {
        builtBy("wasmJsBrowserDistribution")
    }
}
