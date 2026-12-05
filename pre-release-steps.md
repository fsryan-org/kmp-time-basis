# Steps Before the First Release

What still has to happen to the build, CI and repository before `kmp-time-basis` can be published. The library work itself (Phases 1 to 7) and the release checklist (Phase 8) are in [the plan](kmp-time-basis-plan.md); this file covers what the plan does not spell out.

## Build decisions a newcomer needs to know

The build follows the FS Ryan library playbooks, minus everything internal. The differences are deliberate:

- **No kmphelper plugin.** Each module's `build.gradle.kts` spells out its targets directly. There are no per-host target gates, so a build needs JDK 21, the Android SDK and (for iOS) macOS with Xcode.
- **No fs-versioning plugin.** `determineDefaultVersion()` in the root `build.gradle.kts` derives the version from `git describe` on `v*` tags: `1.2.3` on the tagged commit, `1.2.3-build.N` after it, `0.0.1` with no tag. `-Pcom.fsryan.versionOverride=v1.2.3` overrides it.
- **No Reposilite, no Bookstack.** Repositories are Maven Central, Google and the Gradle Plugin Portal only. Dokka produces HTML only.
- **The root project is named `kmp-time-basis-root`.** The typesafe project accessors cannot generate two `kmpTimeBasis` accessors when the root and the primary module share a name.
- **The JS target is browser-only**, so there is no `jsNodeTest` task.
- **The ABI dumps are a review aid, not a compatibility gate**, until 1.0 or the first external consumer. A change to public API commits the regenerated dump, and the reviewer checks that removed and edited lines were intended. From 1.0, a removed or edited line is a binary break.
- **detekt rules switched off or loosened** are listed, with the reason, in `config/detekt/detekt.yml`.
- **The primary module has two extra source sets**: `udpMain` (JVM, Android, iOS) for the SNTP source, and `jvmAndAndroidMain` for the `java.net` transport those two share.
- **Tests use fakes, not a mocking library**, as the plan asks for the source, uptime and boot identifier, and each module declares the few it needs; there is no testtools artifact. Test objects come from `Companion.test(...)` factories in `Test<Type>.kt` files.
- **No `object` declarations**, apart from members of a sealed interface: an `object` is never reclaimed. Built-ins without parameters are functions (`FSTimeBasisUptimeSource.system()`, `FSTimeBasisBootIdentifierSource.none()`) that return a new instance.
- **No explicit API mode and no redundant `public`.** detekt and Dokka still fail the build on an undocumented public declaration.
- **Types are named `FSTimeBasis…`**, per the FS Ryan naming rule, and each module has one package, with `internal` visibility instead of an `internal` sub-package.
- **Five modules are sample apps, not artifacts**: `appShared` (the Compose UI), `app` (the iOS, desktop and WasmJs launchers), `androidApp`, `appServer`, and `web/demoSite` (a Kobweb site, the sample for the JS target), with the Xcode project in `iosApp/`. They are how the library is tested by hand on each platform. The root build excludes them by name from ABI validation, detekt, publishing and Dokka. The layout follows FS Ryan's foundation repository. See [app/README.md](app/README.md).
- **A file for one platform is named `<Name><Platform>.kt`**, such as `FSTimeBasisUptimeSourceAndroid.kt`, as FS Ryan's foundation repository does. Never `<Name>.<platform>.kt`.
- **On Android, the library gets the application context from `androidx.startup`**, not from a parameter. `FSTimeBasisAndroidStartupInitializer` (and `FSTimeBasisTrustedTimeAndroidStartupInitializer`, which depends on it) capture it, and the application registers one of them in its manifest. The library's own manifest registers nothing; the README says why. With no `Context` in their signatures, the platform's store, boot identifier and persistence are `expect` functions in common code, each named `system()`.
- **Nothing in common sources is there for one platform.** Functions that exist for Java (they take milliseconds, nanoseconds, blocking functions and listeners) live only in the `FSTimeBasis…Util.kt` files of the `jvmAndAndroidMain` source sets. Each is an extension anchored on the type it belongs to, usually a companion, and Java reaches it through the file's class (`FSTimeBasisUtil`, `FSTimeBasisKtorClientUtil`, `FSTimeBasisTrustedTimeUtil`) with that anchor as the first argument. Common code carries only JVM annotations: `@JvmName("create")` and `@JvmOverloads` on the fake constructors that Java can call, and `@file:JvmName("<Type>Factory")` on their files, so Java reads `FSTimeBasisClockFactory.create(...)`. `FSTimeBasisJavaConsumerTest` in `kmp-time-basis-ktor-server` is the check that a Java application can still write every call; extend it when public API is added.

## Steps

### Repository

- [ ] Merge `ci-test-workflows` into `main` (a fast-forward).
- [ ] Decide where the public repository lives, add the remote, and push.
- [ ] Decide whether `kmp-time-basis-plan.md` belongs in the public history. Draft 8 removed its mention of FS Ryan's internal time endpoint, but earlier drafts in the git history still have it.

### Open decisions

- [ ] Minimum Android API level. `android-minSdk` is 24, copied from sibling repositories as a provisional value (plan Q3).
- [ ] Minimum iOS version (plan Q3).
- [ ] Confirm the module names and root package `com.fsryan.util.timebasis` (plan Q1). The scaffold already uses them.

### CI

- [ ] Get `test_fast` and `test_all` green on a Forgejo runner labeled `macos` with JDK 21, the Android SDK, Xcode and Firefox, and no private repository credentials. Then tick the CI item in Phase 0 of the plan. Every Gradle command in both workflows passes locally, but neither workflow has run on a runner.
- [x] Host tests for `kmp-time-basis-android-trustedtime`; `test_all` runs them with `testAndroidHostTest`. They are in its `commonTest`, so the device run includes them.
- [x] Device tests on the `pixel2api30` managed device for every module with an Android target, with the common tests included; `test_all` runs them with `pixel2api30AndroidDeviceTest`. The runner needs the API 30 Google APIs system image, or network access to download it.
- [x] Make the TrustedTime device test pass: the source now checks the Play services version before connecting, and fails over as `Unavailable` at once instead of timing out (plan, section 7).
- [ ] Decide whether CI runs the live NTP tests (`KMP_TIME_BASIS_LIVE_TESTS=true`). They are off by default so that the build needs no network.
- [ ] Check that `test_all` still passes with the sample modules. Its `assemble` now builds `web/demoSite` (the Kobweb plugin, without the Kobweb CLI) and the WasmJs launcher in `app`; neither has been built on a runner. `:appShared:jvmTest`, the sample UI's tests, is in neither workflow; decide whether it belongs in `test_all`.

### Publishing

- [x] The POM names the public repository, `https://github.com/fsryan-org/kmp-time-basis`, as its `url` and `scm`, and its GitHub issues as `issueManagement`.
- [x] Publishing uses the vanniktech plugin (`com.vanniktech.maven.publish`), configured in `configureMavenPublishing()`: sources and javadoc jars on every artifact, the javadoc jar holding the module's Dokka HTML. `publishToMavenCentral` uploads a deployment to the Central Portal and releases it, with no step in the Portal.
- [x] Signing checked end to end (2026-12-06, locally): the deploy workflow's step, run with a throwaway key and `publishToMavenLocal`, signed all 168 published files with that key, although `~/.gradle/gradle.properties` holds `signing.*` properties of its own.
- [x] `.forgejo/workflows/deploy.yaml`: on a pushed `vX.Y.Z` tag, checks out with `fetch-depth: 0` on `macos` and runs `publishToMavenCentral`, signed. Credentials come from the runner secrets `FSRYAN_MAVEN_CENTRAL_USERNAME` and `FSRYAN_MAVEN_CENTRAL_PASSWORD` (a Central Portal user token), `FSRYAN_MAVEN_CENTRAL_GPG_KEY_B64` (the secret key ring, base64-encoded), `FSRYAN_MAVEN_CENTRAL_SIGNING_KEY_ID` and `FSRYAN_MAVEN_CENTRAL_SIGNING_PASSWORD`.
- [x] The Dokka HTML is not hosted by FS Ryan: javadoc.io serves the javadoc jars once a version is on Maven Central.
- [ ] Add the five secrets to the Forgejo repository (or the runner).
- [ ] Verify the namespace `com.fsryan.util` (or `com.fsryan`) in the Central Portal, and publish the signing key's public key to a key server Central checks, such as `keys.openpgp.org`.
- [ ] Create `fsryan-org/kmp-time-basis` on GitHub, empty, and add it as a push mirror of the Forgejo repository (Settings, Repository, Mirror settings), with a fine-grained token limited to that repository and **Contents: Read and write**, syncing on every push. The mirror force-pushes: nothing is committed on GitHub directly.
- [ ] After the first tag, check in the Central Portal that the deployment was published, and that the version appears on Maven Central.
### Verification the plan still asks for

- [x] Run the full check (2026-11-28, locally): `./gradlew checkKotlinAbi dokkaGenerateModuleHtml detekt assemble koverHtmlReport testAndroidHostTest pixel2api30AndroidDeviceTest jsBrowserTest wasmJsBrowserTest iosSimulatorArm64Test :appShared:jvmTest`. Everything passed except the TrustedTime device test against real Play services, which passes since the version check (2026-11-29).
- [ ] Sync from the JS sample site (`web/demoSite`). It has been seen to render in Firefox, but no clock was created or synced in it.

See section 7 of the plan for the full list; the sample apps ([app/README.md](app/README.md)) are the tool for each. In short: a first run of the WasmJs launcher; the browser uptime source in Chrome and Safari; a cross-origin browser request; iOS and Android on physical devices, including uptime across sleep (plan Q8); and the manual clock-change test of Phase 8.

### Playbook amendments to propose

Rules this repository follows that the FS Ryan knowledgebase does not yet state, or states in conflict. Each is a proposed amendment, made with `amend_document` or `create_playbook` once agreed.

- [ ] Platform file naming: a file in a platform source set is named `<Name><Platform>.kt` (`FSTimeBasisStorageAndroid.kt`), never `<Name>.<platform>.kt`. No playbook states it; foundation follows it.
- [ ] Sample apps on every platform are a required part of setting up a library repository, for testing by hand: a Compose app (`appShared`, `app`, `androidApp`, `iosApp/`) for Android, iOS, the desktop and WasmJs, and a Kobweb site for JS, as in foundation. *Scaffolding the Net Module Family* (Step 6) calls app modules optional.
- [ ] `explicitApi`: *Writing KDocs for a Published Library's Public API* and *Tracking a Library's Public ABI* require explicit API mode; *Scaffolding the Net Module Family* (invariant 9) forbids it. This repository does not use it.
- [x] Giving a library the Android application context through `androidx.startup`: published as document 85426 (`coding_practices` / `android_application_context`).
- [x] Preferring the Kotlin standard library over Java platform APIs, including calls such as `removeFirst()` that bind to a JDK 21 member missing on Android below API 35: published as document 85428 (`coding_practices` / `standard_library`).
- [x] Running `commonTest` on the managed device (`withDeviceTestBuilder { sourceSetTreeName = "test" }`): amended into *Scaffolding the Net Module Family* (16343), Step 2.

- [ ] Open-sourcing playbooks: a library that is published to Maven Central resolves only public repositories (no Reposilite, so no `foundation-testtools` and hand-written fakes instead), publishes with the vanniktech plugin from runner secrets, mirrors to GitHub, and leaves its documentation to javadoc.io. *Root Build Conventions* and *CI Workflows* cover only Reposilite and Bookstack.

### Before tagging

- [ ] Every published module has source for every target. An empty Kotlin/Native compilation produces no klib, and publishing it fails.
- [ ] `./gradlew build detekt dokkaGenerate` is green, with the `api/` dumps regenerated on macOS (`./gradlew updateKotlinAbi`) and committed.
- [ ] Tag `vX.Y.Z` and confirm the build prints that version for every module.
