plugins {
    kotlin("jvm")
    alias(libs.plugins.dokka)
    alias(libs.plugins.kover)
    `maven-publish`
    signing
}

group = "com.fsryan.util"

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
    withSourcesJar()
}

// The root build configures POMs/signing on every MavenPublication, but only
// the KMP plugin creates publications automatically. A plain JVM module must
// register its own.
publishing {
    publications {
        create<MavenPublication>("jvm") {
            from(components["java"])
        }
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    api(projects.kmpTimeBasisKtorProtocol)
    api(libs.ktor.server.core)

    testImplementation(kotlin("test"))
}
