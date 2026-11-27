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

    // Android is the only target: Google's TrustedTime API exists nowhere else.
    android {
        namespace = "com.fsryan.util.timebasis.android.trustedtime"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
        withHostTest {}
    }

    sourceSets {
        androidMain.dependencies {
            api(projects.kmpTimeBasis)
            api(libs.androidx.startup.runtime)
            implementation(libs.google.play.services.time)
        }
        getByName("androidHostTest").dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}
