// Not "kmp-time-basis": the primary module has that name, and the typesafe project accessors cannot generate two
// accessors called kmpTimeBasis.
rootProject.name = "kmp-time-basis-root"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

// This project is open source: every plugin and dependency must resolve from the public repositories below. Do not add
// a private or authenticated repository.
pluginManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        mavenCentral()
    }
}

include(":kmp-time-basis")
include(":kmp-time-basis-http")
include(":kmp-time-basis-ktor-protocol")
include(":kmp-time-basis-ktor-client")
include(":kmp-time-basis-ktor-server")
include(":kmp-time-basis-android-trustedtime")

// The sample apps for testing by hand on every platform, and the server they sync with. None is published.
include(":androidApp")
include(":app")
include(":appServer")
include(":appShared")
// The Kobweb site: the sample for the JS target. The Compose launchers in :app cover WasmJs.
include(":web:demoSite")
