# kmp-time-basis

A Kotlin Multiplatform library that gives an application its own trustworthy clock, independent of the device's wall clock.

The library synchronizes with a time source, then projects the current time forward using the device's uptime (a monotonic clock). After a successful sync, changes to the device's date and time settings have no effect on the time the library reports.

> **Status:** project setup. The modules exist and build, but contain no code yet. See [the plan](kmp-time-basis-plan.md).

## Modules

All artifacts are in the group `com.fsryan.util`.

| Artifact | Targets | Contents |
|---|---|---|
| `kmp-time-basis` | JVM, Android, iOS, JS (browser), WasmJs (browser) | The synced clock, the time source interface, and the SNTP and function-backed sources |
| `kmp-time-basis-http` | All five | An open-ended HTTP time source on a Ktor `HttpClient` you supply |
| `kmp-time-basis-ktor-protocol` | All five | The wire contract shared by the Ktor client and server modules |
| `kmp-time-basis-ktor-client` | All five | An HTTP time source for the route the server module installs |
| `kmp-time-basis-ktor-server` | JVM | A Ktor `Route` extension that answers `HEAD` with a time header |
| `kmp-time-basis-android-trustedtime` | Android | A time source backed by Google's TrustedTime API |

## Building

Requires JDK 21, the Android SDK, and (for the iOS targets) macOS with Xcode.

```bash
./gradlew build
```

Every plugin and dependency resolves from Maven Central, Google's Maven repository, or the Gradle Plugin Portal.

A change to public API must commit the regenerated ABI dumps:

```bash
./gradlew updateKotlinAbi
```

## License

[Apache License, Version 2.0](LICENSE)
