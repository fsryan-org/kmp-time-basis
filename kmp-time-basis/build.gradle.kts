@file:OptIn(ExperimentalWasmDsl::class)

import com.android.build.api.dsl.ManagedVirtualDevice
import org.gradle.kotlin.dsl.maybeCreate
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.KotlinPlatformType

plugins {
    alias(libs.plugins.android.multiplatform.library)
    alias(libs.plugins.dokka)
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kover)
    alias(libs.plugins.vanniktech.maven.publish)
}

group = "com.fsryan.util"

dokka {
    // The @sample functions are compiled with the tests. One source set only: Dokka rejects a shared sample root.
    dokkaSourceSets.named("commonMain") {
        samples.from("src/commonTest/kotlin/com/fsryan/util/timebasis/samples")
    }
}

kotlin {
    jvmToolchain(21)

    android {
        namespace = "com.fsryan.util.timebasis"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
        // In the "test" source set tree, so that commonTest runs on the device too, not only androidDeviceTest.
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            multidex {
                enable = true
            }
            managedDevices {
                allDevices {
                    maybeCreate<ManagedVirtualDevice>("pixel2api30").apply {
                        device = "Pixel 2"
                        apiLevel = 30
                        systemImageSource = "google"
                    }
                }
            }
        }
    }
    iosArm64()
    iosSimulatorArm64()
    js {
        outputModuleName.set("kmp-time-basis")
        browser {
            testTask {
                useKarma {
                    useFirefoxHeadless()
                }
            }
        }
        generateTypeScriptDefinitions()
        useEsModules()
        compilerOptions {
            freeCompilerArgs.add("-Xes-long-as-bigint")
            target.set("es2015")
        }
        binaries.library()
    }
    jvm {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }
    wasmJs {
        outputModuleName.set("kmp-time-basis-wasm")
        browser {
            testTask {
                useKarma {
                    useFirefoxHeadless()
                }
            }
        }
        binaries.library()
    }

    // On top of the default hierarchy: "udp" holds the SNTP-over-UDP source for the targets that can open a UDP socket
    // (every target but the browser ones), and "jvmAndAndroid" holds the java.net transport those two share.
    applyDefaultHierarchyTemplate {
        common {
            group("udp") {
                group("jvmAndAndroid") {
                    withJvm()
                    withCompilations { it.platformType == KotlinPlatformType.androidJvm }
                }
                group("ios")
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.kotlinx.coroutines.core)
        }
        androidMain.dependencies {
            api(libs.androidx.startup.runtime)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.turbine)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner)
        }
    }
}
