package com.skaldoria.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project

/** [KotlinMultiplatformConventionPlugin] plus Compose Multiplatform and its compiler plugin. */
class ComposeMultiplatformConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target.pluginManager) {
        apply(KotlinMultiplatformConventionPlugin::class.java)
        apply("org.jetbrains.compose")
        apply("org.jetbrains.kotlin.plugin.compose")
    }
}
