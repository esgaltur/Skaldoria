package com.skaldoria.buildlogic

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.kotlin.dsl.getByType
import org.jetbrains.compose.ComposeExtension
import org.jetbrains.compose.desktop.DesktopExtension
import org.jetbrains.compose.desktop.application.dsl.TargetFormat

/**
 * A packaged Compose Desktop product. Apply it, then call [desktopApplication] once.
 *
 * Every Skaldoria app ships the same installer formats, vendor and version, and keeps its icons
 * at `src/desktopMain/resources/icons/<icon>.{ico,png}`; only the identity differs per app.
 */
class DesktopApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        target.pluginManager.apply(ComposeMultiplatformConventionPlugin::class.java)
    }
}

/**
 * @param packageName jpackage's application name — also the installed folder name, which the
 *   release scripts look up, so it must not change casually.
 * @param icon base name of the `.ico` (Windows) and `.png` (Linux) files under `resources/icons`.
 */
fun Project.desktopApplication(
    mainClass: String,
    packageName: String,
    description: String,
    icon: String,
) {
    val compose = extensions.getByType<ComposeExtension>()
    val desktop = (compose as ExtensionAware).extensions.getByType<DesktopExtension>()
    val iconsDir = file("src/desktopMain/resources/icons")
    val appVersion = rootProject.version.toString()

    desktop.application {
        this.mainClass = mainClass
        jvmArgs += "--enable-native-access=ALL-UNNAMED"
        nativeDistributions {
            targetFormats(
                TargetFormat.Msi,
                TargetFormat.Exe,
                TargetFormat.Deb,
                TargetFormat.Rpm,
                TargetFormat.Dmg,
                TargetFormat.Pkg,
            )
            this.packageName = packageName
            packageVersion = appVersion
            this.description = description
            vendor = "Skaldoria"

            windows { iconFile.set(iconsDir.resolve("$icon.ico")) }
            linux { iconFile.set(iconsDir.resolve("$icon.png")) }
        }
    }
}
