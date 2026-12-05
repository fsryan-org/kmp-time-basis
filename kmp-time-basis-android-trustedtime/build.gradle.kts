import com.android.build.api.dsl.ManagedVirtualDevice
import org.gradle.kotlin.dsl.maybeCreate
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

    // Android is the only target: Google's TrustedTime API exists nowhere else.
    android {
        namespace = "com.fsryan.util.timebasis.android.trustedtime"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
        // Both in the "test" source set tree, so that commonTest runs on the host and on the device.
        withHostTestBuilder {
            sourceSetTreeName = "test"
        }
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

    sourceSets {
        androidMain.dependencies {
            api(projects.kmpTimeBasis)
            api(libs.androidx.startup.runtime)
            implementation(libs.google.play.services.time)
            // Play services calls androidx.core's PendingIntentCompat when it is out of date, but declares a core without that
            // class. The source checks the version before connecting, so it should not reach that call; this keeps an
            // application that pulls in no newer core from crashing if anything else does.
            implementation(libs.androidx.core)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.test.runner)
        }
    }
}
