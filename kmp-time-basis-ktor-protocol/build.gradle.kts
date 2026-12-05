@file:OptIn(ExperimentalWasmDsl::class)

import com.android.build.api.dsl.ManagedVirtualDevice
import org.gradle.kotlin.dsl.maybeCreate
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.multiplatform.library)
    alias(libs.plugins.dokka)
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kover)
    alias(libs.plugins.vanniktech.maven.publish)
}

group = "com.fsryan.util"

kotlin {
    jvmToolchain(21)

    android {
        namespace = "com.fsryan.util.timebasis.ktor.protocol"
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
        outputModuleName.set("kmp-time-basis-ktor-protocol")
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
        outputModuleName.set("kmp-time-basis-ktor-protocol-wasm")
        browser {
            testTask {
                useKarma {
                    useFirefoxHeadless()
                }
            }
        }
        binaries.library()
    }

    sourceSets {
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner)
        }
    }
}
