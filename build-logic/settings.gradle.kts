/**
 * Convention plugins shared by every Skaldoria module.
 *
 * An included build rather than `buildSrc` so editing a convention does not invalidate the whole
 * build's configuration, and so the plugins read the very same version catalog as the modules.
 */
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "build-logic"
include(":convention")
