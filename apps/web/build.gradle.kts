import com.skaldoria.buildlogic.wasmBrowser

plugins {
    id("skaldoria.compose.multiplatform")
    id("com.esgaltur.offthread")
}

group = rootProject.group
version = rootProject.version

offthread {
    kernel.set(":skaldoria-worker")
    urlPrefix.set("workers/")
    packageName.set("com.skaldoria.web")
}

/** The account page (apps/account), shipped in this distribution under account/. */
val accountPage by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}
dependencies { accountPage(project(":skaldoria-account-page", "accountPageDistribution")) }
val bundleAccountPage = tasks.register<Sync>("bundleAccountPage") {
    from(accountPage)
    into(layout.buildDirectory.dir("accountPage/account"))
}

kotlin {
    wasmBrowser(executable = true)

    sourceSets {
        val wasmJsMain by getting {
            resources.srcDir(bundleAccountPage.map { it.destinationDir.parentFile })
            dependencies {
                implementation(project(":skaldoria-markdown"))
                implementation(project(":skaldoria-shared-ui"))
                implementation(project(":skaldoria-presentation"))
                implementation(project(":skaldoria-writer"))
                implementation(project(":skaldoria-canvas"))
                implementation(project(":skaldoria-cv"))
                implementation(project(":skaldoria-cv-core"))
                implementation(project(":skaldoria-work"))
                implementation(project(":skaldoria-accounts-client"))
                implementation(libs.kotlinx.browser)

                implementation(libs.compose.material3)
                implementation(libs.compose.material.icons.extended)
                implementation(libs.compose.components.resources)
                implementation(libs.kotlinx.coroutines.core)
            }
        }
    }
}
