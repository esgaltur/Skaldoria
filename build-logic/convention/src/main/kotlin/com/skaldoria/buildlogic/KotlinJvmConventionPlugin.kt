package com.skaldoria.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

/** A plain JVM Kotlin library — for code that is JVM-bound by design (e.g. the CV PDF writer). */
class KotlinJvmConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.jvm")
        extensions.configure<KotlinJvmProjectExtension> {
            jvmToolchain(JAVA_VERSION)
            compilerOptions.applySkaldoriaDefaults(target)
        }
    }
}
