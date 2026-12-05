# Time Basis Sample App

The sample application for `kmp-time-basis`. It is not a published artifact; it exists so that the library can be tested by hand on each supported platform.

## Platforms

| Android | iOS | Js | Jvm | WasmJs |
|---------|-----|----|-----|--------|
| [x]     | [x] | [x] | [x] | [x]    |

## Modules

| Module | What it is |
|---|---|
| `appShared` | The UI every launcher shows, and what each platform brings to it: its sources, its store and its boot identifier |
| `app` | The iOS framework, and the desktop (JVM) and WasmJs launchers |
| `androidApp` | The Android launcher. AGP 9 does not allow the Android application plugin in a multiplatform module |
| `web/demoSite` | The JS sample: a Kobweb site with the same controls as the shared UI, written in Compose HTML. The Compose UI of `appShared` covers WasmJs only |
| `iosApp` | The Xcode project that wraps the framework from `app` |
| `appServer` | A Ktor server with the library's route, open to browsers on any origin |

## What it shows

Choose the sources and how far a stored basis is trusted, then **Create clock**. The app then shows, ten times a second, the synced time, the device's own time, the difference between them and the uptime, with the sync status and every field of the basis below.

- **Sync** calls `FSTimeBasisClock.sync()`.
- **Re-sync by itself** creates the clock with an `FSTimeBasisResync`, with the interval and first retry delay typed in Kotlin's duration format (`90s`, `15m`, `1h 30m`). The interval is at least `1m`; a shorter one, or text that is not a duration, shows why the clock was not created. The clock syncs at once, without **Sync**, and again each interval after its last sync.
- **Next sync** counts down to the next periodic sync, and **Since last sync** counts up from the last one. **Sync history** lists every new basis and every failed sync, newest first, at the uptime it was seen, marked *by itself* or *Sync pressed*. With an interval of `1m`, a new *by itself* entry appears every minute. Stopping the server shows the retries: *by itself* failures, the waits between them doubling from the first retry delay.
- **Create clock** again disposes the clock and makes a new one, which restores from the store. This tries what a process restart does without restarting the process. Restarting the app tries the real thing.
- **Clear stored basis** empties the store.

| Source | Platforms | Notes |
|---|---|---|
| Time basis server | All | The sample server, at the URL on screen |
| SNTP | Android, iOS, JVM | Over the NTP servers on screen |
| Android TrustedTime | Android | Needs Google Play services |
| Device clock, through a function source | All | Needs no network. It agrees with the device clock when synced, so it is the one to use for the clock-change test below |

The desktop app keeps its basis in `java.util.prefs`. The library has no boot identifier for the JVM, so the desktop app restores a stored basis after a restart only with `WallClockAllowed`. The browser apps keep nothing, so they offer neither the trust level nor **Clear stored basis**: every page syncs for itself.

## Running the server

```bash
./gradlew :appServer:installDist
appServer/build/install/appServer/bin/appServer
```

It answers `HEAD http://localhost:8090/time-basis`. Two environment variables, given on the same command line, change it:

| Variable | Default | Effect |
|---|---|---|
| `TIME_BASIS_PORT` | `8090` | The port. 8080 and 8082 are left for the browser samples |
| `TIME_BASIS_OFFSET_SECONDS` | `0` | Moves the served time off the machine's clock. With `3600`, an app that has synced shows a time one hour ahead of its device's, which proves that it is not showing the device clock |

```bash
TIME_BASIS_OFFSET_SECONDS=3600 appServer/build/install/appServer/bin/appServer
curl -I http://localhost:8090/time-basis
```

## Running the apps

| Platform | How | Server URL to use |
|---|---|---|
| Desktop (JVM) | `./gradlew :app:run` | `http://localhost:8090/time-basis` |
| JS | `kobweb run` in `web/demoSite`, then open `http://localhost:8082` (needs the [Kobweb CLI](https://github.com/varabyte/kobweb-cli)); `kobweb stop` ends it | `http://localhost:8090/time-basis` |
| WasmJs | `./gradlew :app:wasmJsBrowserDevelopmentRun` | `http://localhost:8090/time-basis` |
| Android | `./gradlew :androidApp:installDebug`, or run `androidApp` from Android Studio | Emulator: `http://10.0.2.2:8090/time-basis`. Device: the development machine's address on the network |
| iOS | Open `iosApp/iosApp.xcodeproj` in Xcode and run the `iosApp` scheme | Simulator: `http://localhost:8090/time-basis`. Device: the development machine's address on the network |

The WasmJs launcher is served on port 8080 and the JS site on 8082, so both can run at once. The Android and iOS apps allow plain HTTP, because the sample server has no certificate. To run on an iOS device, set `TEAM_ID` in `iosApp/Configuration/Config.xcconfig`.

## Things to test by hand

- **A clock change after sync.** Sync with any source, then change the device's clock. The synced time must not move; only "Synced minus device" changes.
- **Restore.** Sync, then restart the app with each trust level, and again after a reboot. "Basis origin" says how the basis came back: `RestoredOnSameUptime`, `RestoredThroughWallClock`, or no basis.
- **Sleep.** Sync, let the device sleep, and compare the synced time with a reference afterward.
- **A browser reload.** Sync, then reload the page. The new page must show no basis until it syncs: the library keeps nothing between page loads.
- **A cross-origin browser request.** The browser samples are served from ports 8080 and 8082 and the server is on 8090, so every sync from a browser is one.
- **Failure.** Stop the server and sync: the status shows each source's failure, and the basis stays as it was.

## Tests

`./gradlew :appShared:jvmTest` drives the shared UI on the desktop with a fake platform, so a broken sample is caught without opening it.
