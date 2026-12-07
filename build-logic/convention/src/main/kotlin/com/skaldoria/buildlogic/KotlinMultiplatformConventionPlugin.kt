package com.skaldoria.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Kotlin Multiplatform with Skaldoria's compiler defaults.
 *
 * Targets stay declared in each module: which platforms a module supports is a fact about that
 * module, not a convention. [wasmBrowser] exists so the browser target is configured identically
 * wherever it is declared.
 */
class KotlinMultiplatformConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.multiplatform")
        extensions.configure<KotlinMultiplatformExtension> {
            jvmToolchain(JAVA_VERSION)
            compilerOptions {
                applySkaldoriaDefaults(target)
                // Uuid and Clock are the multiplatform replacements for java.util.UUID and
                // System.currentTimeMillis; code shared with the browser build uses them.
                optIn.add("kotlin.uuid.ExperimentalUuidApi")
                optIn.add("kotlin.time.ExperimentalTime")
            }
        }
        // Java 24+ (JEP 472) warns when unnamed modules call System.load, which Skiko does to load
        // its native rendering library on desktop tests.
        tasks.withType<Test>().configureEach {
            jvmArgs("--enable-native-access=ALL-UNNAMED")
            if (providers.gradleProperty("skipRenderTests").isPresent ||
                providers.gradleProperty("skipRobotTests").isPresent
            ) {
                systemProperty("skaldoria.skipRobotTests", "true")
            }
        }
    }
}

/**
 * The browser (`wasmJs`) target.
 *
 * @param nodeTests also run `commonTest` under Node.js — cheaper than a headless browser, and
 *   still exercises the JavaScript RegExp engine that `Regex` delegates to on this target.
 */
@OptIn(ExperimentalWasmDsl::class)
fun KotlinMultiplatformExtension.wasmBrowser(
    nodeTests: Boolean = false,
    executable: Boolean = false
) {
    wasmJs {
        browser()
        if (nodeTests) nodejs()
        if (executable) binaries.executable()
    }
}
