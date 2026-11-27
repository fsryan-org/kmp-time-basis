@file:OptIn(ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The non-android sample app launchers: iOS, desktop and WasmJs. The JS target has the Kobweb site, :web:demoSite. AGP
// 9+ does not allow the android application plugin in a kotlin multiplatform module, so the android app lives in
// :androidApp. The UI they all share lives in :appShared.

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.jetbrainsCompose)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvmToolchain(21)

    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "FSTimeBasisApp"
            isStatic = true
            binaryOption("bundleId", "com.fsryan.util.timebasis.app.framework")
        }
    }
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }
    wasmJs {
        outputModuleName.set("kmp-time-basis-app-wasm")
        browser {
            commonWebpackConfig {
                outputFileName = "kmp-time-basis-app.js"
            }
        }
        binaries.executable()
    }

    sourceSets {
        commonMain.dependencies {
            implementation(projects.appShared)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutines.swing)
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.fsryan.util.timebasis.app.MainKt"
    }
}
