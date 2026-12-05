plugins {
    kotlin("jvm")
    alias(libs.plugins.dokka)
    alias(libs.plugins.kover)
    alias(libs.plugins.vanniktech.maven.publish)
}

group = "com.fsryan.util"

java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    api(projects.kmpTimeBasisKtorProtocol)
    api(libs.ktor.server.core)

    testImplementation(kotlin("test"))
    testImplementation(libs.ktor.server.auth)
    testImplementation(libs.ktor.server.test.host)
    // The end-to-end test: this library's client source against the route, over a real socket.
    testImplementation(projects.kmpTimeBasisKtorClient)
    testImplementation(libs.ktor.client.cio)
    testImplementation(libs.ktor.server.cio)
    // The Java consumer test drives every JVM artifact from Java source.
    testImplementation(libs.kotlinx.coroutines.core)
}
