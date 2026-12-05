import com.skaldoria.buildlogic.wasmBrowser

plugins { id("skaldoria.kotlin.multiplatform") }

group = "com.skaldoria"

/**
 * The account page at /account/ (docs/ACCOUNTS_PLAN.md): real HTML that Kotlin fills in and
 * drives, not the suite's Compose canvas. It opens without loading the suite, and its text
 * selects, finds and reads aloud like any web page.
 *
 * The suite ships it: apps/web copies this module's production distribution into its own,
 * under account/, through the `accountPageDistribution` configuration below.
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

val accountPageDistribution by configurations.creating {
    isCanBeConsumed = true
    isCanBeResolved = false
}

artifacts {
    add(accountPageDistribution.name, layout.buildDirectory.dir("dist/wasmJs/productionExecutable")) {
        builtBy("wasmJsBrowserDistribution")
    }
}
