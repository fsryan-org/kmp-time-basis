// The server the sample apps sync with: the library's route, opened to browsers on any origin.

plugins {
    kotlin("jvm")
    application
}

kotlin {
    jvmToolchain(21)
}

application {
    mainClass = "com.fsryan.util.timebasis.app.server.MainKt"
}

dependencies {
    implementation(projects.kmpTimeBasisKtorServer)
    implementation(libs.ktor.server.cio)
    implementation(libs.ktor.server.cors)
}
