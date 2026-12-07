rootProject.name = "Skaldoria"

/**
 * Folders say what a module *is*; Gradle paths stay what they always were.
 *
 *  - `core/`  — multiplatform libraries shared by every product (desktop JVM and browser Wasm).
 *  - `apps/`  — runnable application shells and their packaging.
 *
 * Project names are pinned to their historical `:skaldoria-*` paths so task names in CI, the
 * release scripts and `-PreleaseBuildRoot` output folders are unaffected by where code lives.
 */
val modules = linkedMapOf(
    // The markdown engine, extracted so it can be compiled, tested and benchmarked without
    // Compose on the classpath. See `core/markdown/docs/MARKDOWN_UNIFICATION_PLAN.md`, Phase A.
    "skaldoria-markdown" to "core/markdown",
    "skaldoria-shared-ui" to "core/ui",
    "skaldoria-platform" to "core/platform",
    "skaldoria-cv-core" to "core/cv",
    "skaldoria-canvas-core" to "core/canvas",
    "skaldoria-work" to "core/work",
    "skaldoria-accounts-client" to "core/accounts",
    "skaldoria-worker" to "apps/worker",
    "skaldoria-presentation" to "apps/presentation",
    "skaldoria-web" to "apps/web",
    "skaldoria-account-page" to "apps/account",
    "skaldoria-site" to "apps/site",
    "skaldoria-writer" to "apps/writer",
    "skaldoria-canvas" to "apps/canvas",
    "skaldoria-cv" to "apps/cv",
)
modules.forEach { (name, dir) ->
    include(":$name")
    project(":$name").projectDir = file(dir)
}

pluginManagement {
    val workerSource = providers.gradleProperty("offthreadSource").orNull
        ?: providers.environmentVariable("OFFTHREAD_SOURCE").orNull
        ?: file("../../KotlinProjects/WasmWorkers").takeIf { it.isDirectory }?.path
    workerSource?.let { includeBuild(it) }
    // Convention plugins (`skaldoria.*`) — see build-logic/settings.gradle.kts.
    includeBuild("build-logic")
    repositories {
        mavenLocal { content { includeGroup("com.esgaltur.offthread") } }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

val workerSource = providers.gradleProperty("offthreadSource").orNull
    ?: providers.environmentVariable("OFFTHREAD_SOURCE").orNull
    ?: file("../../KotlinProjects/WasmWorkers").takeIf { it.isDirectory }?.path
workerSource?.let { includeBuild(it) }

dependencyResolutionManagement {
    repositories {
        mavenLocal { content { includeGroup("com.esgaltur.offthread") } }
        google()
        mavenCentral()
        maven("https://maven.pkg.jetbrains.space/public/p/compose/dev")
    }
}
