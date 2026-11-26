@file:OptIn(ExperimentalWasmDsl::class)

import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.multiplatform.library)
    alias(libs.plugins.dokka)
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kover)
    `maven-publish`
    signing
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

    sourceSets {
        commonMain.dependencies {
            api(projects.kmpTimeBasisHttp)
            api(projects.kmpTimeBasisKtorProtocol)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}
