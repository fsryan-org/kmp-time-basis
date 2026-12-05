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

kotlin {
    jvmToolchain(21)

    android {
        namespace = "com.fsryan.util.timebasis.ktor.client"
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
        outputModuleName.set("kmp-time-basis-ktor-client")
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
        outputModuleName.set("kmp-time-basis-ktor-client-wasm")
        browser {
            testTask {
                useKarma {
                    useFirefoxHeadless()
                }
            }
        }
        binaries.library()
    }

    // On top of the default hierarchy: "jvmAndAndroid" holds the entry points for Java callers.
    applyDefaultHierarchyTemplate {
        common {
            group("jvmAndAndroid") {
                withJvm()
                withCompilations { it.platformType == KotlinPlatformType.androidJvm }
            }
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(projects.kmpTimeBasisHttp)
            api(projects.kmpTimeBasisKtorProtocol)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner)
        }
    }
}
