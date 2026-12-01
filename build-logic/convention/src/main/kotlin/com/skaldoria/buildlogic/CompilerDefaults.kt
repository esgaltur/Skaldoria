package com.skaldoria.buildlogic

import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.KotlinCommonCompilerOptions

/** The JDK toolchain and bytecode target for every JVM and Desktop compilation. */
internal const val JAVA_VERSION = 25

/**
 * CI and the release scripts pass `-PwarningsAsErrors`; local builds stay lenient so a warning
 * never blocks an edit-run loop. One switch, read the same way by every module.
 */
internal fun KotlinCommonCompilerOptions.applySkaldoriaDefaults(project: Project) {
    freeCompilerArgs.add("-Xexpect-actual-classes")
    allWarningsAsErrors.set(project.providers.gradleProperty("warningsAsErrors").isPresent)
}
