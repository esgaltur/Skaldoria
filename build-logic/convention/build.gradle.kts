plugins {
    `kotlin-dsl`
}

group = "com.skaldoria.buildlogic"

kotlin {
    jvmToolchain(25)
}

dependencies {
    // compileOnly: the root build puts these plugins on the classpath (`apply false`), so the
    // conventions compile against them without pinning a second copy.
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.compose.gradle.plugin)
}

gradlePlugin {
    plugins {
        register("kotlinJvm") {
            id = "skaldoria.kotlin.jvm"
            implementationClass = "com.skaldoria.buildlogic.KotlinJvmConventionPlugin"
        }
        register("kotlinMultiplatform") {
            id = "skaldoria.kotlin.multiplatform"
            implementationClass = "com.skaldoria.buildlogic.KotlinMultiplatformConventionPlugin"
        }
        register("composeMultiplatform") {
            id = "skaldoria.compose.multiplatform"
            implementationClass = "com.skaldoria.buildlogic.ComposeMultiplatformConventionPlugin"
        }
        register("desktopApplication") {
            id = "skaldoria.desktop.application"
            implementationClass = "com.skaldoria.buildlogic.DesktopApplicationConventionPlugin"
        }
    }
}
