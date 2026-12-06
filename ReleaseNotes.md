# Release Notes

All artifacts are in the group `com.fsryan.util` and share one version.

## 0.2.0

### Breaking changes

- **The listener API is removed.** `addBasisListener`, `addSyncStatusListener`, `FSTimeBasisListener`, `FSTimeBasisSyncStatusListener` and `FSTimeBasisListenerRegistration` are gone from `kmp-time-basis` on the JVM and Android. They offered a second way to observe the clock alongside its `StateFlow`s, which made it unclear which one was intended. The clock's `basis` and `syncStatus` flows are now the only way to observe it. Kotlin callers are unaffected.

  To migrate from Java, read the current value with `getValue()`:

  ```java
  FSTimeBasis basis = clock.getBasis().getValue();                 // null until the first sync
  FSTimeBasisSyncStatus status = clock.getSyncStatus().getValue();
  ```

  To be told of every change, convert the flow with the adapter of your choice, such as `asPublisher()` from `kotlinx-coroutines-reactive` or `asFlowable()` from `kotlinx-coroutines-rx3`.

### Documentation

- `FSTimeBasisClock`'s KDoc explains how to observe the clock, including from Java.
- The README's [Using it from Java](README.md#using-it-from-java) section reflects the removal of the listeners.
- Added [CONTRIBUTING.md](CONTRIBUTING.md) and GitHub issue templates for bug reports and feature requests.

## 0.1.0

The first release.

- `kmp-time-basis`: the synced clock (`FSTimeBasisClock`), the time source interface, persistence, optional automatic re-syncing, the function-backed source, and the SNTP source (JVM, Android, iOS). Targets JVM, Android, iOS, JS (browser) and WasmJs (browser).
- `kmp-time-basis-http`: an open-ended HTTP time source on a Ktor `HttpClient` you supply.
- `kmp-time-basis-ktor-protocol`: the wire contract shared by the Ktor client and server modules.
- `kmp-time-basis-ktor-client`: an HTTP time source for the route the server module installs.
- `kmp-time-basis-ktor-server`: a Ktor `Route` extension that answers `HEAD` with a time header (JVM).
- `kmp-time-basis-android-trustedtime`: a time source backed by Google's TrustedTime API (Android).
