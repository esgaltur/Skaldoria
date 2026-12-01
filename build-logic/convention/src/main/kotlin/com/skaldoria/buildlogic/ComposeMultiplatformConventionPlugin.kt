package com.skaldoria.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/** [KotlinMultiplatformConventionPlugin] plus Compose Multiplatform and its compiler plugin. */
class ComposeMultiplatformConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply(KotlinMultiplatformConventionPlugin::class.java)
        pluginManager.apply("org.jetbrains.compose")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
        compileAgainstRuntimeCompose()
    }
}

/**
 * Compiles every target against the Compose the apps run on.
 *
 * Material 3 for Compose Multiplatform stays at 1.9.0 and brings Compose 1.9.1 with it. Desktop
 * builds were lifted to the catalog's Compose by `compose.desktop`, but the browser build compiled
 * the libraries against 1.9.1 while the web app ran them on the newer Compose, so any API that
 * changed in between failed to link only when the browser reached it.
 */
private fun Project.compileAgainstRuntimeCompose() {
    val foundation = extensions.getByType<VersionCatalogsExtension>().named("libs").findLibrary("compose-foundation").get()
    extensions.configure<KotlinMultiplatformExtension> {
        sourceSets.getByName("commonMain").dependencies { implementation(foundation) }
    }
}
