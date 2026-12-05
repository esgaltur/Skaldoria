import com.skaldoria.buildlogic.wasmBrowser

plugins { id("skaldoria.kotlin.multiplatform") }

group = "com.skaldoria"

/**
 * The browser's side of Skaldoria accounts (services/accounts, docs/ACCOUNTS_PLAN.md): typed
 * models of the accounts API, the client that calls it, and its fetch transport.
 *
 * Both the account page (`apps/account`) and the suite (`apps/web`) use it, and Google Drive
 * will build on it. It is Compose-free on purpose: the account page is real HTML, not a canvas.
 * JSON goes through `core.json` from `:skaldoria-markdown`, the project's one JSON grammar.
 */
kotlin {
    // Node tests run commonTest on the same JavaScript engine the browser uses.
    wasmBrowser(nodeTests = true)

    sourceSets {
        commonMain.dependencies {
            implementation(project(":skaldoria-markdown"))
            implementation(libs.kotlinx.coroutines.core)
        }
        // The fetch bridge the rest of the suite uses, with its timeout and cancellation.
        wasmJsMain.dependencies { implementation(project(":skaldoria-platform")) }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
