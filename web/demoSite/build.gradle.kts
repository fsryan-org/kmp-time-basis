import com.varabyte.kobweb.gradle.application.util.configAsKobwebApplication

// The kmp-time-basis demo site: the sample for testing the library's JS target by hand. Not published. Run with `kobweb
// run` from this directory.

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.kobweb.application)
}

// Kobweb resolves "."-relative paths against the group, so it is the site's root package.
group = "com.fsryan.util.timebasis.web.demo"

kobweb {
    app {
        index {
            description.set("kmp-time-basis demo")
            lang.set("en")
        }
    }
}

kotlin {
    configAsKobwebApplication("demosite")

    sourceSets {
        jsMain.dependencies {
            implementation(libs.compose.runtime.web)
            implementation(libs.compose.html.core)
            implementation(libs.kobweb.core)
            implementation(libs.kobweb.silk)
            implementation(libs.ktor.client.js)
            implementation(projects.kmpTimeBasis)
            implementation(projects.kmpTimeBasisKtorClient)
        }
    }
}
