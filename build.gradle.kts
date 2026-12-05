import com.vanniktech.maven.publish.MavenPublishBaseExtension
import io.gitlab.arturbosch.detekt.Detekt
import io.gitlab.arturbosch.detekt.DetektCreateBaselineTask
import org.jetbrains.dokka.gradle.engine.parameters.VisibilityModifier
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.dsl.abi.ExperimentalAbiValidation

plugins {
    // this is necessary to avoid the plugins to be loaded multiple times in each subproject's classloader
    alias(libs.plugins.android.multiplatform.library) apply false
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.dokka)
    // The kobweb plugin puts KSP on the root classpath, so KSP must be declared here too.
    alias(libs.plugins.google.ksp) apply false
    alias(libs.plugins.jetbrainsCompose) apply false
    alias(libs.plugins.kobweb.application) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.kover) apply false
    alias(libs.plugins.vanniktech.maven.publish) apply false
}

private val defaultVersion by lazy {
    determineDefaultVersion()
}

configureVersion()
configureDokka()

subprojects {
    configureVersion()
    // The sample apps for testing by hand, and the server they sync with: not published, so none of the rest applies.
    if (name in setOf("androidApp", "app", "appServer", "appShared", "demoSite")) {
        return@subprojects
    }

    configureAbiValidation()
    configureDetekt()
    configureMavenPublishing()
    configureDokka()
}

/**
 * Derives the version from git history, so no file holds a version to bump: exactly the newest reachable `v*` tag's
 * version on the tagged commit (`v1.2.3` gives `1.2.3`), with `-build.N` added for N later commits, and `0.0.1` when
 * there is no `v*` tag (or no git repository).
 */
fun determineDefaultVersion(): String {
    val described = providers.exec {
        commandLine("git", "describe", "--tags", "--long", "--match", "v[0-9]*")
        isIgnoreExitValue = true
    }.standardOutput.asText.get().trim()
    val match = Regex("""^v(.+)-(\d+)-g[0-9a-f]+$""").matchEntire(described) ?: return "0.0.1"
    val (tagVersion, commitsSinceTag) = match.destructured
    return if (commitsSinceTag == "0") tagVersion else "$tagVersion-build.$commitsSinceTag"
}

fun Project.configureVersion() {
    var versionOverride = findProperty("com.fsryan.versionOverride") as? String
    versionOverride = if (versionOverride?.startsWith("v") == true) versionOverride.substring(1) else null
    version = versionOverride ?: defaultVersion
    println("$name VERSION: $version")
}

/**
 * Dumps the public ABI of every published module, klib targets included, into the module's `api/` directory. A change
 * to public API must commit the regenerated dump (`./gradlew updateKotlinAbi`), and `checkKotlinAbi` fails until it
 * does.
 */
@OptIn(ExperimentalAbiValidation::class)
fun Project.configureAbiValidation() {
    pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
        configure<KotlinMultiplatformExtension> {
            abiValidation()
        }
    }
    // The JVM-only module (the Ktor server) is published too.
    pluginManager.withPlugin("org.jetbrains.kotlin.jvm") {
        configure<KotlinJvmProjectExtension> {
            abiValidation()
        }
    }
}

fun Project.configureDetekt() {
    apply(plugin = "io.gitlab.arturbosch.detekt")
    // detekt 1.23 is compiled against Kotlin 2.0.21 and refuses to run with the project's Kotlin version on its
    // classpath.
    configurations.matching { it.name == "detekt" }.configureEach {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin") {
                useVersion("2.0.21")
            }
        }
    }
    configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension> {
        buildUponDefaultConfig = true
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        // Only the main source sets are published: src/<sourceSet>Main/kotlin in a multiplatform module,
        // src/main/kotlin in a JVM one (the Ktor server).
        source.setFrom(
            provider {
                file("src").listFiles { dir -> dir.isDirectory && (dir.name == "main" || dir.name.endsWith("Main")) }
                    .orEmpty()
                    .map { File(it, "kotlin") }
                    .filter { it.isDirectory }
            }
        )
    }
    tasks.withType<DetektCreateBaselineTask>().configureEach {
        jvmTarget = "21"
    }
    tasks.withType<Detekt>().configureEach {
        jvmTarget = "21"
        reports {
            html.required.set(true)
            xml.required.set(false)
            sarif.required.set(false)
            md.required.set(false)
            txt.required.set(true)
        }
    }
}

/**
 * Publishes every module that applies the vanniktech plugin to Maven Central, with a sources jar, a javadoc jar of
 * Dokka HTML (which javadoc.io serves) and, when [canSignArtifacts] allows, signatures.
 *
 * `publishToMavenCentral` uploads a deployment to the Central Portal and releases it, so the version appears on Maven
 * Central without a step in the Portal. It needs a Portal user token in the Gradle properties `mavenCentralUsername`
 * and `mavenCentralPassword`; the deploy workflow passes them from runner secrets. `publishToMavenLocal` needs neither
 * credentials nor a key.
 */
fun Project.configureMavenPublishing() {
    pluginManager.withPlugin("com.vanniktech.maven.publish") {
        configure<MavenPublishBaseExtension> {
            publishToMavenCentral(automaticRelease = true)
            if (canSignArtifacts()) {
                signAllPublications()
            } else {
                println("[INFO] ${project.name}: not signing; pass -Pcom.fsryan.signArtifacts=true and the three signing.* properties")
            }
            pom { configure(project.name) }
        }
    }
}

/**
 * Signing is double-gated, so local and test-only builds never need a keyring: it must be requested with
 * `-Pcom.fsryan.signArtifacts=true`, and the three `signing.*` properties must exist.
 */
fun Project.canSignArtifacts(): Boolean {
    if (!hasProperty("com.fsryan.signArtifacts")) {
        return false
    }
    return hasProperty("signing.keyId")
            && hasProperty("signing.password")
            && hasProperty("signing.secretKeyRingFile")
}

fun MavenPom.configure(publicationName: String) {
    name.set(publicationName)
    description.set("$publicationName: part of kmp-time-basis, a Kotlin Multiplatform clock anchored to device uptime")
    inceptionYear.set("2026")
    // The GitHub repository is a push mirror of the one on git.fsryan.com, which is where changes are made.
    url.set("https://github.com/fsryan-org/kmp-time-basis")

    issueManagement {
        system.set("GitHub Issues")
        url.set("https://github.com/fsryan-org/kmp-time-basis/issues")
    }

    licenses {
        license {
            name.set("The Apache Software License, Version 2.0")
            url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
            distribution.set("repo")
        }
    }

    developers {
        developer {
            id.set("fsryan")
            name.set("Ryan Scott")
            email.set("ryan@fsryan.com")
            organization.set("FS Ryan")
            organizationUrl.set("https://www.fsryan.com")
        }
    }

    scm {
        url.set("https://github.com/fsryan-org/kmp-time-basis")
        connection.set("scm:git:https://github.com/fsryan-org/kmp-time-basis.git")
    }
}

fun Project.configureDokka() {
    pluginManager.withPlugin("org.jetbrains.dokka") {
        configure<org.jetbrains.dokka.gradle.DokkaExtension> {
            dokkaSourceSets.configureEach {
                reportUndocumented.set(true)
            }
            dokkaPublications.configureEach {
                failOnWarning.set(true)
            }
        }
    }
}

dokka {
    moduleName.set("kmp-time-basis")
    dokkaSourceSets.configureEach {
        documentedVisibilities(VisibilityModifier.Public, VisibilityModifier.Protected)
        jdkVersion.set(21)

        perPackageOption {
            matchingRegex.set(".*internal.*")
            suppress.set(true)
        }
    }
}

dependencies {
    dokka(project(":kmp-time-basis"))
    dokka(project(":kmp-time-basis-http"))
    dokka(project(":kmp-time-basis-ktor-protocol"))
    dokka(project(":kmp-time-basis-ktor-client"))
    dokka(project(":kmp-time-basis-ktor-server"))
    dokka(project(":kmp-time-basis-android-trustedtime"))
}

tasks.withType<org.jetbrains.dokka.gradle.AbstractDokkaTask>().configureEach {
    notCompatibleWithConfigurationCache("debugging")
}
