# Steps Before the First Release

What still has to happen to the build, CI and repository before `kmp-time-basis` can be published. The library work itself (Phases 1 to 7) and the release checklist (Phase 8) are in [the plan](kmp-time-basis-plan.md); this file covers what the plan does not spell out.

## Build decisions a newcomer needs to know

The build follows the FS Ryan library playbooks, minus everything internal. The differences are deliberate:

- **No kmphelper plugin.** Each module's `build.gradle.kts` spells out its targets directly. There are no per-host target gates, so a build needs JDK 21, the Android SDK and (for iOS) macOS with Xcode.
- **No fs-versioning plugin.** `determineDefaultVersion()` in the root `build.gradle.kts` derives the version from `git describe` on `v*` tags: `1.2.3` on the tagged commit, `1.2.3-build.N` after it, `0.0.1` with no tag. `-Pcom.fsryan.versionOverride=v1.2.3` overrides it.
- **No Reposilite, no Bookstack.** Repositories are Maven Central, Google and the Gradle Plugin Portal only. Dokka produces HTML only.
- **The root project is named `kmp-time-basis-root`.** The typesafe project accessors cannot generate two `kmpTimeBasis` accessors when the root and the primary module share a name.
- **The JS target is browser-only**, so there is no `jsNodeTest` task.

## Steps

### Repository

- [ ] Merge `ci-test-workflows` into `main` (a fast-forward).
- [ ] Decide where the public repository lives, add the remote, and push.
- [ ] Decide whether `kmp-time-basis-plan.md` belongs in the public history. It mentions FS Ryan's internal time endpoint.

### Open decisions

- [ ] Minimum Android API level. `android-minSdk` is 24, copied from sibling repositories as a provisional value (plan Q3).
- [ ] Minimum iOS version (plan Q3).
- [ ] Confirm the module names and root package `com.fsryan.util.timebasis` (plan Q1). The scaffold already uses them.

### CI

- [ ] Get `test_fast` and `test_all` green on a Forgejo runner labelled `macos` with JDK 21, the Android SDK, Xcode and Firefox, and no private repository credentials. Then tick the CI item in Phase 0 of the plan. Every Gradle command in both workflows passes locally, but neither workflow has run on a runner.
- [ ] Add Android tests to CI once a module has them. No module configures host tests or a managed device yet; `test_all` runs `assemble` so the Android main source sets at least compile.
- [ ] Add host tests to `kmp-time-basis-android-trustedtime` (Phase 7). Until then the module prints an "unused source set `commonTest`" warning.

### Publishing

- [ ] Add the public repository's `url`, `issueManagement` and `scm` to `MavenPom.configure` in the root `build.gradle.kts`. Maven Central rejects a POM without `url` and `scm`.
- [ ] Add the Maven Central publish repository to `configureMavenPublishing()`. There is no publish repository today; only `publishToMavenLocal` works.
- [ ] Check that signing works end to end: `-Pcom.fsryan.signArtifacts=true` plus the three `signing.*` properties signs every publication.
- [ ] Write the deploy workflow, `.forgejo/workflows/deploy.yaml`: on a pushed `v*` tag, check out with `fetch-depth: 0` and publish signed artifacts. It was deferred on purpose until the publish repository exists. The runner supplies the signing and Maven Central credentials; none go in the workflow file.
- [ ] Decide where the generated Dokka HTML is hosted, if anywhere, and add that to the deploy workflow.

### Before tagging

- [ ] Every published module has source for every target. An empty Kotlin/Native compilation produces no klib, and publishing it fails.
- [ ] `./gradlew build detekt dokkaGenerate` is green, with the `api/` dumps regenerated on macOS (`./gradlew updateKotlinAbi`) and committed.
- [ ] Tag `vX.Y.Z` and confirm the build prints that version for every module.
