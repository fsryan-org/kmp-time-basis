# kmp-time-basis

A Kotlin Multiplatform library that gives an application its own trustworthy clock, independent of the device's wall clock.

The library synchronizes with a time source, then projects the current time forward using the device's uptime (a monotonic clock). After a successful sync, changes to the device's date and time settings have no effect on the time the library reports.

A **time basis** is the pair the library is built around: a synchronized time and the uptime reading taken at the moment of that sync.

> **Status:** published on Maven Central, before 1.0, so a minor version may still break the API. Some behavior has only been checked on simulators and in headless Firefox. See the [release notes](ReleaseNotes.md) for what changed in each version.

## Modules

All artifacts are in the group `com.fsryan.util`.

| Artifact | Targets | Contents |
|---|---|---|
| `kmp-time-basis` | JVM, Android, iOS, JS (browser), WasmJs (browser) | The synced clock, the time source interface, persistence, the function-backed source, and the SNTP source (JVM, Android, iOS) |
| `kmp-time-basis-http` | All five | An open-ended HTTP time source on a Ktor `HttpClient` you supply |
| `kmp-time-basis-ktor-protocol` | All five | The wire contract shared by the Ktor client and server modules |
| `kmp-time-basis-ktor-client` | All five | An HTTP time source for the route the server module installs |
| `kmp-time-basis-ktor-server` | JVM | A Ktor `Route` extension that answers `HEAD` with a time header |
| `kmp-time-basis-android-trustedtime` | Android | A time source backed by Google's TrustedTime API |

The primary module depends only on kotlinx-coroutines, plus `androidx.startup` on Android (see [Persistence](#persistence)). A browser application must add an HTTP module or inject its own function, because the primary module alone has no transport that works in a browser.

## Usage

Create one clock for the process, give it its sources in the order they should be tried, and call `sync()`:

```kotlin
val clock = FSTimeBasisClock(
    sources = listOf(
        FSTimeBasisSource.sntp(servers = listOf("time.cloudflare.com")),
        FSTimeBasisSource.timeBasisServer(id = "my-server", client = httpClient, url = "https://example.com/time-basis"),
    ),
)

clock.sync()                    // returns at once; the result arrives through the flows below
```

- `clock.basis` is a `StateFlow<FSTimeBasis?>`. It holds `null` until a sync succeeds or a persisted basis is restored, and every successful sync emits a new basis. It is not a flow of the present time.
- `clock.syncStatus` is a `StateFlow<FSTimeBasisSyncStatus>`: `Idle`, `InProgress`, or `Failed` with the reason each source failed.
- `clock.now()` is the synced time plus the uptime elapsed since the sync. `FSTimeBasisClock` is a `kotlin.time.Clock`.
- **While there is no basis, every read throws `FSTimeBasisNotSyncedException`.** The library never returns the system time as a substitute.
- A call to `sync()` while one is running does nothing. Without a `resync`, the clock syncs only when you call `sync()`; with one, it keeps itself synced (see [Re-syncing by itself](#re-syncing-by-itself)).
- The clock runs its syncs on a coroutine scope it owns. A clock that lives as long as the process needs no teardown; otherwise call `dispose()`, after which it still reports time but no longer syncs.

### Re-syncing by itself

Pass an `FSTimeBasisResync` and the clock keeps itself synced. It is off by default:

```kotlin
val clock = FSTimeBasisClock(
    sources = sources,
    resync = FSTimeBasisResync(interval = 30.minutes),   // defaults: every hour, retries from 30 s
)
```

- With no basis, the clock syncs as soon as it is created; you need not call `sync()`.
- It syncs again `interval` after the sync of its current basis, measured on the uptime counter. Every new basis starts the interval again: a periodic sync, your own call to `sync()`, or a basis another instance wrote to a shared store. A basis restored on the same uptime counter keeps the time of its original sync; one restored through the wall clock is synced again at once.
- After a failed sync, whoever started it, the clock retries after `firstRetryDelay` (30 seconds), doubling the wait each time up to `maxRetryDelay` (the interval). The basis it had stays in use, and `syncStatus` reports each failure as usual.
- A sync that is due while another is running does not start a second one, and `dispose()` ends the schedule with the rest of the clock's work.
- The interval is at least one minute, and it is a minimum rather than a deadline: the clock re-checks the uptime counter at least once a minute, so a device that slept through a due sync syncs within about a minute of waking. A browser throttles the timers of a hidden tab to about once a minute, which delays a sync by as much. Each page still syncs for itself.

Pick the interval from the drift you tolerate: a typical device clock drifts by 20 to 50 parts per million, about 70 to 180 milliseconds an hour. Every sync is a request to your sources, so keep it as long as that allows.

### Timestamping events before the first sync

1. When the event happens, store an uptime reading (`FSTimeBasisUptimeSource.system().uptime()`) and the system clock time, not a synchronized time. On Android and iOS, also store the boot identifier (`FSTimeBasisBootIdentifierSource.system()`).
2. Collect `clock.basis`. An emission means a basis now exists.
3. Convert each stored uptime reading with `basis.timeAtUptime(uptime)`.
4. If the stored uptime reading is no longer usable, fall back to `basis.timeAtSystemTime(systemTime)`. **This is a last resort**: it is wrong by the size of any change made to the wall clock between the event and the sync, and the library cannot detect such a change.

A stored uptime reading stays usable across process death on Android and iOS until the device reboots (compare boot identifiers), never across process death on the JVM, and in a browser only on the page that took it.

### Sources

| Source | Module | Targets |
|---|---|---|
| `FSTimeBasisSource.sntp(servers)` | `kmp-time-basis` | JVM, Android, iOS |
| `FSTimeBasisSource.function(id) { fetchInstantFromMyServer() }` | `kmp-time-basis` | all |
| `FSTimeBasisSource.http(id, client, request = { }, extract = { })` | `kmp-time-basis-http` | all |
| `FSTimeBasisSource.timeBasisServer(id, client, url)` | `kmp-time-basis-ktor-client` | all |
| `FSTimeBasisSource.trustedTime()` | `kmp-time-basis-android-trustedtime` | Android |

You can also implement `FSTimeBasisSource` yourself. The expected orders:

| Platform | 1st | 2nd | 3rd |
|---|---|---|---|
| Android | TrustedTime | SNTP | HTTP |
| JVM | SNTP | HTTP | |
| iOS | SNTP | HTTP | |
| Browser | HTTP | | |

The library ships no default NTP servers and no default HTTP endpoint.

**SNTP.** Every server is queried several times; the sample with the shortest round trip is kept per server, and the median of the servers is the answer, so with three or more servers one wrong server does not decide the time. Do not mix servers that smear leap seconds (Google's) with servers that do not.

**Function and HTTP.** The function returns the time as a `kotlin.time.Instant`. The library reads the uptime before and after the call and treats the returned time as the time at the midpoint. So the function should do one request and nothing else: retries or token refreshes inside it widen the error bound. A time read from a value without fractional seconds has only whole-second resolution.

As an example of the open-ended HTTP source, Cloudflare serves the time as epoch seconds with milliseconds at `/cdn-cgi/trace` on every site it fronts:

```kotlin
FSTimeBasisSource.http(
    id = "cloudflare-trace",
    client = httpClient,
    request = { url("https://cloudflare.com/cdn-cgi/trace") },
    extract = { response ->
        val seconds = response.bodyAsText().lineSequence().first { it.startsWith("ts=") }.removePrefix("ts=")
        Instant.fromEpochMilliseconds((seconds.toDouble() * 1000).toLong())
    },
)
```

Whether a browser may read that response from another origin has not been verified.

### Accuracy

Each basis carries `errorBound`, the source's own estimate at the sync: half the round trip for the function and HTTP sources, plus the server's root distance for SNTP, plus TrustedTime's error estimate for TrustedTime. Expect tens of milliseconds on a good network. The bound does not grow with the drift of the uptime counter after the sync; sync again when that matters, or let the clock [re-sync by itself](#re-syncing-by-itself). TrustedTime reports whole milliseconds.

### Persistence

Pass a `FSTimeBasisPersistence` to the clock to keep the basis across process restarts, so that the clock can report time before any network sync:

```kotlin
FSTimeBasisClock(sources, persistence = FSTimeBasisPersistence.system())
```

`system()` is declared once in common code and implemented per platform:

| Platform | Store | Boot identifier |
|---|---|---|
| Android | a file in `noBackupFilesDir`, which Auto Backup and device-to-device transfers leave out | boot count |
| iOS | a file in `Library/Application Support`, marked to be left out of iCloud and computer backups | boot session UUID |
| JVM | `java.util.prefs.Preferences`, which belongs to the operating system's user: pass your own `key`, or applications share one basis | none, so a basis is restored only with `WallClockAllowed` |
| Browser | none: nothing is kept, so every page syncs | none |

`system()` takes the trust level, the maximum age, the storage `key`, and `uptimeConsistencyTolerance` (two seconds by default; the JVM ignores it). `FSTimeBasisStorage.system()` and `FSTimeBasisBootIdentifierSource.system()` are the two parts, for when you need only one.

**Keep a stored basis out of backups.** A basis holds an uptime reading, which means nothing on another device or after a reset. On Android the boot identifier is a boot count, so a basis restored from a backup onto a device whose count happens to match would pass as being on the running counter, and the clock would be wrong by any amount. The stores of Android and iOS are left out of backups and device transfers for you, whatever your app's backup rules say. If you write your own `FSTimeBasisStorage`, keep what it stores out of them as well.

**Android needs one manifest entry.** None of these functions takes a `Context`, which is what lets common code call them. The library captures the application context through `androidx.startup`, and the application registers the initializer in its manifest:

```xml
<provider
  android:name="androidx.startup.InitializationProvider"
  android:authorities="${applicationId}.androidx-startup"
  android:exported="false"
  tools:node="merge">
  <meta-data
    android:name="com.fsryan.util.timebasis.FSTimeBasisAndroidStartupInitializer"
    android:value="androidx.startup" />
</provider>
```

An application that uses `kmp-time-basis-android-trustedtime` registers `com.fsryan.util.timebasis.android.trustedtime.FSTimeBasisTrustedTimeAndroidStartupInitializer` instead; it brings the other one with it. Without the entry, the three `system()` functions and `FSTimeBasisSource.trustedTime()` throw `IllegalStateException` on Android.

The library leaves that entry out of its own manifest on purpose. A manifest entry in a library is merged into every application that depends on it, even through another library, and then:

- the initializer runs at the start of every process of the application, whether or not that process ever uses a clock;
- the application cannot see it in its own manifest, and has to know about `tools:node="remove"` to stop it;
- an application that turns off automatic initialization and calls `AppInitializer` itself, to control the order and cost of its startup, has that choice overridden.

Start-up belongs to the application, so the application writes the entry.

To use your own store, implement `FSTimeBasisStorage` (`read`, `write`, `clear`) and call `FSTimeBasisPersistence(storage, …)`. A store whose `read` returns without suspending is restored before the clock's factory returns.

| `trust` | Behavior |
|---|---|
| `None` | Nothing is restored |
| `SameBootOnly` (default) | Restored only when the stored uptime reading is provably on the running uptime counter: a matching boot identifier on Android and iOS. Never on the JVM or in a browser |
| `WallClockAllowed` | As above; otherwise re-anchored through the wall clock, which is exactly as reliable as the wall clock |

`maxAge` discards an older basis at any trust level. `FSTimeBasis.origin` tells a restored basis from a synced one, and a sync always replaces a restored basis.

**Browsers.** Every page syncs for itself, and `FSTimeBasisPersistence.system()` keeps nothing there. A browser has no uptime counter that is known to span page loads without depending on the wall clock, so carrying a basis to another page would trust the wall clock, which is what this library exists to avoid. Each page therefore has a short window, one request long, in which reads throw; to timestamp an event in it, store an uptime reading and convert it once the page's first sync emits a basis (see [Timestamping events before the first sync](#timestamping-events-before-the-first-sync)). An application that accepts the wall clock can supply its own time through `FSTimeBasisSource.function`.

## Using it from Java

`kotlin.time.Duration` and `suspend` functions are not usable from Java. The common API is not bent to fit: the JVM and Android source sets add functions that take milliseconds, nanoseconds and blocking functions. Every one of them is an extension, anchored on the type it belongs to, so Kotlin reads `FSTimeBasisSource.sntpSource(...)` and Java passes that anchor as the first argument:

```java
FSTimeBasisClock clock = FSTimeBasisClockFactory.create(List.of(
    FSTimeBasisUtil.sntpSource(FSTimeBasisSource.Companion, List.of("time.cloudflare.com")),
    FSTimeBasisUtil.blockingFunctionSource(
        FSTimeBasisSource.Companion,
        "my-server",
        () -> Instant.Companion.fromEpochMilliseconds(fetchEpochMillisecondsFromMyServer())
    )
));

// Store this with the event.
long eventUptime = FSTimeBasisUtil.systemUptimeNanoseconds(FSTimeBasisUptimeSource.Companion);

FSTimeBasis basis = clock.getBasis().getValue();                     // null until the first sync
if (basis != null) {
    kotlin.time.Instant eventTime = FSTimeBasisUtil.timeAtUptimeNanoseconds(basis, eventUptime);
}
FSTimeBasisSyncStatus status = clock.getSyncStatus().getValue();     // FSTimeBasisSyncStatus.Failed has getFailures()
```

| Module | From Java |
|---|---|
| `kmp-time-basis` | `FSTimeBasisClockFactory.create(...)` builds the clock. `FSTimeBasisUtil` has the rest: `sntpSource`, `blockingFunctionSource`, `create` and `system` for persistence, `create(FSTimeBasisResync.Companion, intervalMilliseconds, ...)` for re-syncing, `systemUptimeNanoseconds` and the conversions |
| `kmp-time-basis-ktor-protocol` | `FSTimeBasisProtocolFactory.create(...)` |
| `kmp-time-basis-ktor-client` | `FSTimeBasisKtorClientUtil.timeBasisServerSource(FSTimeBasisSource.Companion, ...)` |
| `kmp-time-basis-ktor-server` | `FSTimeBasisRoutes.fsTimeBasisRoute(route)` (the module is JVM-only) |
| `kmp-time-basis-android-trustedtime` | `FSTimeBasisTrustedTimeUtil.trustedTimeSource(FSTimeBasisSource.Companion)` |

The functions that look like constructors in Kotlin (`FSTimeBasisClock(...)`, `FSTimeBasisProtocol(...)`) are named `create` for Java. Times are `kotlin.time.Instant`; `toEpochMilliseconds()`, `getEpochSeconds()` and `getNanosecondsOfSecond()` convert them. A store written in Java implements `FSTimeBasisBlockingStorage`. The clock's `basis` and `syncStatus` are `StateFlow`s, and the library offers no other way to observe them: Java reads the current value with `getValue()`, and to be told of every change converts the flow with the adapter of its choice, such as `asPublisher()` from `kotlinx-coroutines-reactive` or `asFlowable()` from `kotlinx-coroutines-rx3`. The open-ended source of `kmp-time-basis-http` cannot be configured from Java, because its extractor is a `suspend` function; use `blockingFunctionSource` with your own HTTP client instead.

## Server setup

Install the route with the Ktor server module:

```kotlin
routing {
    fsTimeBasisRoute()                         // HEAD /time-basis, open to everyone

    authenticate("my-auth") {
        fsTimeBasisRoute(path = "/internal/time-basis")   // or only for authenticated callers
    }
}
```

It answers `HEAD` with `204 No Content`, `Cache-Control: no-store`, and the header `X-Time-Basis` carrying the server's time in ISO-8601 with nine fractional digits. To use another header name, pass the same `FSTimeBasisProtocol("X-My-Time")` to `fsTimeBasisRoute(protocol = …)` and to `FSTimeBasisSource.timeBasisServer(protocol = …)`. When the route is inside `authenticate { }`, the `HttpClient` you give the client source carries the credentials.

The time comes from the server's system clock, so keep that clock synchronized.

### CORS for browser clients

A browser on another origin can only read a custom response header that the server exposes. With Ktor's CORS plugin:

```kotlin
install(CORS) {
    allowHost("app.example.com", schemes = listOf("https"))
    allowMethod(HttpMethod.Head)
    exposeHeader(FSTimeBasisProtocol.DEFAULT_HEADER_NAME)   // or your own header name
    // allowHeader(HttpHeaders.Authorization) and allowCredentials = true, if the route is authenticated
}
```

Without `exposeHeader`, the request succeeds but the client source fails with `InvalidResponse`, because the header is hidden from it.

## Sample apps

A sample runs on every target and shows the synced time beside the device's own, with the sources and, outside the browser, the persistence trust level chosen on screen: a Compose app for Android, iOS, the desktop and WasmJs, and a Kobweb site for JS. A sample server gives it something to sync with. They are for testing the library by hand and are not published. See [app/README.md](app/README.md) for how to run each one.

## Building

Requires JDK 21, the Android SDK, and (for the iOS targets) macOS with Xcode. The browser tests need Firefox.

```bash
./gradlew build
```

Every plugin and dependency resolves from Maven Central, Google's Maven repository, or the Gradle Plugin Portal.

A change to public API must commit the regenerated ABI dumps:

```bash
./gradlew updateKotlinAbi
```

The Android tests run on a Gradle managed device, `pixel2api30` (the API 30 Google APIs image, which the build downloads on first use). The device run includes the common tests, not only the Android ones:

```bash
./gradlew pixel2api30AndroidDeviceTest
```

The tests need no network. The integration tests against public NTP servers run only when asked:

```bash
KMP_TIME_BASIS_LIVE_TESTS=true ./gradlew :kmp-time-basis:jvmTest
SIMCTL_CHILD_KMP_TIME_BASIS_LIVE_TESTS=true ./gradlew :kmp-time-basis:iosSimulatorArm64Test
```

## Contributing

Issues and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md).

## License

[Apache License, Version 2.0](LICENSE)
