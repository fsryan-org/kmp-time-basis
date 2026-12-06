# Contributing to kmp-time-basis

Thank you for helping. Bug reports, fixes, tests, documentation and new time sources are all welcome. Contributions are encouraged--even if that contribution is just to complain about an issue that you're facing.

## Reporting issues

Issues live in [GitHub issues](https://github.com/fsryan-org/kmp-time-basis/issues). Search the open and closed ones first; if one already covers your problem, add what is new to it rather than opening another. It is possible that you are reporting an issue that has been fixed in a more recent release than you are using. Therefore, you should also check that the issue you see has not been fixed in the most up-to-date release.

Choose a template when you click **New issue**:

- **Bug report**: the library reports a wrong time, fails to sync, crashes, or does something other than what the README says.
- **Feature request**: a new time source, platform, option, or change to the public API.
- **Blank issue**: a question or anything else.

A good bug report has:

- **The version, modules and targets.** Behaviors may differ by platform: the uptime counter, the boot identifier, the persistent store, and which sources exist. Say where it happens, and where it does not if you know.
- **The environment**: OS version, device or simulator, browser, JDK, Kotlin version.
- **How the clock is created**: its sources in order, persistence and trust level, and resync settings.
- **What you expected and what happened**, with the full stack trace of any exception and the failures from `syncStatus` when a sync fails.
- **The smallest reproduction you can make.** A failing test is best; the hand-written fakes for the source, uptime and boot identifier make most time problems reproducible without a network. Otherwise, a short snippet or the steps in a [sample app](app/README.md).
- **For a wrong time**, the size of the error, the `errorBound` and `origin` of the basis in use, and whether the device's clock was changed, the device slept or rebooted, or the app was restored from a backup.

Leave out credentials, tokens and private server URLs.

Report a security vulnerability privately, through the repository's **Security** tab (**Report a vulnerability**), not in a public issue.

## Before you start a change

- **Open an issue before a large change**, such as a new module, a new public type, or a change to existing public API, so that we can agree on the approach before you spend time on it. Small fixes and documentation changes can go straight to a pull request.
- Contributions are accepted under the project's [Apache License, Version 2.0](LICENSE).

## Workflow

1. Fork [fsryan-org/kmp-time-basis](https://github.com/fsryan-org/kmp-time-basis) on GitHub and clone your fork.
2. Create a branch from `main` for your change.
3. Make the change, with tests, and run the checks below.
4. Push the branch to your fork and open a pull request against `main`.
5. Describe what the change does and why, link the issue it addresses, and say which targets you tested on, especially for platform-specific code you could not run yourself.

Keep a pull request to one change. Pull requests are not checked automatically, so the checks below are yours to run before you open one; a reviewer will run them again.

## Setting up

You need JDK 21 and the Android SDK. The iOS targets need macOS with Xcode, and the browser tests need Firefox. Every plugin and dependency resolves from Maven Central, Google's Maven repository or the Gradle Plugin Portal; do not add any other repository.

```bash
./gradlew build
```

The [sample apps](app/README.md) run on every target and are the way to try a change by hand.

## Checks to run before opening a pull request

```bash
./gradlew checkKotlinAbi            # public API matches the committed dumps
./gradlew dokkaGenerateModuleHtml   # documentation builds
./gradlew detekt                    # static analysis, including undocumented public API
./gradlew assemble koverHtmlReport testAndroidHostTest jsBrowserTest wasmJsBrowserTest
```

Then, when you can:

```bash
./gradlew pixel2api30AndroidDeviceTest   # Android device tests on a Gradle managed device (downloads an emulator image on first use)
./gradlew iosSimulatorArm64Test          # iOS tests; needs macOS and Xcode
```

If you cannot run one of these, say so in the pull request.

The tests need no network. The integration tests against public NTP servers run only when asked:

```bash
KMP_TIME_BASIS_LIVE_TESTS=true ./gradlew :kmp-time-basis:jvmTest
SIMCTL_CHILD_KMP_TIME_BASIS_LIVE_TESTS=true ./gradlew :kmp-time-basis:iosSimulatorArm64Test
```

### Public API changes

Each published module has its public API recorded in `api/`. If you change public API, regenerate the dumps (on macOS, so that the iOS targets are included) and commit them with the change:

```bash
./gradlew updateKotlinAbi
```

Reviewers read the diff of the dumps to confirm that every removed or edited line was intended.

Every public declaration needs KDoc; detekt and Dokka fail the build without it. If you add public API that Java callers need, also add its Java-friendly form (see below) and extend `FSTimeBasisJavaConsumerTest` in `kmp-time-basis-ktor-server`, which checks that a Java application can make every call.

## How the code is written

Follow the style of the code around your change. The conventions that are easy to miss:

- **Names.** Public types are named `FSTimeBasis…`. Each module has one package; use `internal` visibility rather than an `internal` sub-package.
- **Platform files.** A file in a platform source set is named `<Name><Platform>.kt`, such as `FSTimeBasisUptimeSourceAndroid.kt`, never `<Name>.<platform>.kt`.
- **Source sets.** Besides the usual ones, the primary module has `udpMain` (JVM, Android and iOS) for the SNTP source, and `jvmAndAndroidMain` for what those two platforms share. Nothing in common sources exists for only one platform.
- **No `object` declarations**, apart from members of a sealed interface. Built-ins without parameters are functions that return a new instance, such as `FSTimeBasisUptimeSource.system()`.
- **No explicit API mode and no redundant `public` modifier.**
- **Java support lives outside common code.** Functions for Java callers (taking milliseconds, nanoseconds or blocking functions) go only in the `FSTimeBasis…Util.kt` files of the `jvmAndAndroidMain` source sets, each as an extension on the type it belongs to, usually its companion. Common code carries only JVM annotations such as `@JvmName("create")`, `@JvmOverloads` and `@file:JvmName("<Type>Factory")`.
- **One usage pattern per task.** A convenience layered over an existing pattern is welcome, such as `FSTimeBasisClock.timeAtUptime` over `FSTimeBasis.timeAtUptime`, or a Java-friendly variant in milliseconds. A second pattern for the same task is not: for example, listeners with registration handles alongside a `Flow` make it unclear which way to observe is intended.
- **No `Context` parameters on Android.** The library gets the application context through `androidx.startup`; see the README for why its manifest registers nothing.
- **Prefer the Kotlin standard library** over Java platform APIs, including members such as `removeFirst()` that bind to a JDK 21 method missing on older Android versions.
- **Never fall back to the system clock.** A read with no basis throws; that is the point of the library.
- **Tests use hand-written fakes, not a mocking library.** Test objects come from `Companion.test(...)` factories in `Test<Type>.kt` files; reuse them, and add one when you need a new fake. Put tests that hold on every platform in `commonTest`, which also runs on the Android device.

The detekt rules that are switched off or loosened are listed, with the reason for each, in [config/detekt/detekt.yml](config/detekt/detekt.yml). Do not loosen a rule to make a change pass; fix the code, or explain in the pull request why the rule is wrong.

## Documentation

If a change alters behavior that the [README](README.md) describes, update the README in the same pull request. Changes to the sample apps belong with the library change they demonstrate.
