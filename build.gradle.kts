plugins {
    // The root is an aggregator and the single version authority. Product plugins belong to
    // product modules, so adding another application never turns the root back into one.
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.compose) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    id("com.esgaltur.offthread") version "0.9.0" apply false
}

group = "com.skaldoria"

/** Single source of truth for every Skaldoria application and release artifact. */
val appVersion = "1.4.0"
version = appVersion

/**
 * Local releases build Windows and Linux from the same checkout. Give those builds isolated
 * outputs so an IDE build—or the other operating system—cannot replace classes and jpackage
 * inputs while a release gate is running.
 */
providers.gradleProperty("releaseBuildRoot").orNull?.let { relativeRoot ->
    val releaseRoot = layout.projectDirectory.dir(relativeRoot)
    subprojects {
        layout.buildDirectory.set(releaseRoot.dir(name))
    }
}

/** Each desktop module and the folder name its distributable is packaged under. */
val desktopApplications = mapOf(
    "skaldoria-presentation" to "Skaldoria",
    "skaldoria-writer" to "SkaldoriaWriter",
    "skaldoria-canvas" to "SkaldoriaCanvas",
    "skaldoria-cv" to "SkaldoriaCV"
)

/**
 * `dist/` is the one folder that holds results; every `build/` folder is Gradle's scratch space.
 *
 * Builds every application and syncs it into `dist/`: the desktop apps, ready to run, under
 * `apps/`, and the browser suite under `web/`. Those two folders are synced rather than copied,
 * so they hold exactly the latest build and nothing stale. Everything else in `dist/` is left
 * alone: the installers the release scripts write to `dist/windows` and `dist/linux`, and any
 * file put there by hand.
 */
tasks.register<Sync>("collectResults") {
    group = "distribution"
    description = "Builds every application and collects the results in dist/."
    desktopApplications.forEach { (module, packageName) ->
        dependsOn(":$module:createDistributable")
        from(project(":$module").layout.buildDirectory.dir("compose/binaries/main/app/$packageName")) {
            into("apps/$packageName")
        }
    }
    dependsOn(":skaldoria-web:wasmJsBrowserDistribution")
    from(project(":skaldoria-web").layout.buildDirectory.dir("dist/wasmJs/productionExecutable")) {
        into("web")
    }
    into(layout.projectDirectory.dir("dist"))
    preserve {
        include("**")
        exclude("apps/**", "web/**")
    }
}

/** Makes the authoritative version available to local release scripts. */
tasks.register("printVersion") {
    group = "help"
    description = "Prints the application version, for the local release scripts to read."
    val versionToPrint = appVersion
    doLast { println(versionToPrint) }
}
