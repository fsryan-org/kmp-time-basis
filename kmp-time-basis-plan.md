# kmp-time-basis: Project Plan

Status: draft 8, 2026-11-28; Phases 1 to 7 implemented 2026-11-27, see section 7. Periodic re-sync (F19), which draft 8 moved into Phase 1, implemented 2026-11-30. Draft 8 brings the requirements in line with the code after a review (`requirements-review.md`). License: Apache 2.0. Open source from the first commit.

Maven coordinates: group `com.fsryan.util`, base artifact `kmp-time-basis`.

A **time basis** is the pair the library is built around: a synchronized time and the uptime reading taken at the moment of that sync. Every synchronized time the library reports is computed from the current basis. The name also reflects that the time can come from any source; SNTP is one implementation, not the identity of the library.

## 1. Purpose

A Kotlin Multiplatform library that gives an application its own trustworthy clock, independent of the device's wall clock.

The library synchronizes with a time source, then projects the current time forward using the device's **uptime** (a monotonic clock). After a successful sync, changes to the device's date and time settings have no effect on the time the library reports.

### What makes it different

Uptime anchoring is the main differentiator. A review of the existing KMP options on 2026-11-27 found:

| Library | Gap |
|---|---|
| TIDAL networktime | Good NTP sample selection, but anchored to the wall clock; no JS or Wasm targets |
| Kronos-Multiplatform | Truncates to whole seconds on iOS |
| kronosync | Wall-clock anchored; accepts the first server that answers |
| trusted-time-kmp | Uptime anchored, but its HTTP `Date` header source has whole-second resolution |

None combines a real SNTP engine, millisecond fidelity, and an uptime anchor across all the targets below.

## 2. Requirements

### Functional

| ID | Requirement |
|---|---|
| F1 | Targets: JVM, Android, iOS (`iosArm64` devices and `iosSimulatorArm64`), JS (browser), WasmJs (browser) |
| F2 | Obtain network time by SNTP over UDP where the platform allows UDP |
| F3 | Degrade gracefully to an HTTP time source when UDP is unavailable or blocked. Browsers always use HTTP |
| F4 | On Android, offer a source backed by Google's TrustedTime API that fails, so that the next source is tried, when Play services is missing, out of date, or has no time signal. The caller passes the list of sources and so chooses the order; the library ships no default list. The recommended Android order is TrustedTime, then SNTP, then HTTP |
| F5 | After sync, compute "now" as synced time plus elapsed uptime. The wall clock is never read to compute the current synchronized time. In a browser this holds because no basis outlives its page (see "Browser: every page syncs") |
| F6 | Millisecond fidelity or better on every target. No truncation to whole seconds anywhere |
| F7 | The primary module accepts multiple injected time sources through one base interface, tried in order |
| F8 | While the clock has no basis (no sync has succeeded and no persisted basis was restored), any request for synchronized time throws an exception. The library never returns system time as a substitute |
| F9 | A `StateFlow` exposes the current time basis. Its value is absent until a sync succeeds or a persisted basis is restored, which gives a synchronous way to check whether a basis exists. It is not a flow of the present time |
| F9a | The `StateFlow` is the only in-memory copy of the basis that the clock reads from; persistence (F12) keeps a copy outside the process. The flow emits on every successful sync, on a restore at start, and when the clock adopts a basis that another instance wrote to a shared store, when the store reports such writes. An emission is the signal that a basis exists or has changed |
| F9b | A `TimeBasis` holds: the synchronized time, the uptime at the sync, the system clock time at the sync, the ID of the source that produced it, and that source's type |
| F10 | A synchronous API converts an uptime reading into a synchronized time. It throws if no sync has occurred |
| F10a | A synchronous API converts a system clock time into a synchronized time, as a last resort. It throws if no sync has occurred. Its documentation states that the result is wrong if the wall clock changed, and that it should be used only when no uptime reading is usable |
| F11 | The clock is also usable as a `kotlin.time.Clock` |
| F11a | `sync()` is a non-suspending function returning `Unit`. Its result arrives through the `StateFlow` |
| F12 | Some level of persistence of the time basis across process death, with the consumer able to configure how far a persisted basis is trusted. Process death includes a crash or the OS killing the app, not only an orderly exit, so the basis is written after every sync rather than at shutdown |
| F13 | A consumer can inject a `suspend` function that returns a `kotlin.time.Instant`, and the library treats it as a time source. Parsing the time out of a response is the consumer's job |
| F14 | An HTTP time source that leaves open how the time is requested and extracted |
| F15 | A Ktor server component that makes it easy to add a route answering HTTP `HEAD` with a time header |
| F16 | That route can be installed inside or outside an authenticated block of the server's routing configuration |
| F17 | An opinionated HTTP client source that speaks exactly the protocol of the server component |
| F18 | The consumer chooses the header names when configuring the server component and the matching client |
| F19 | The clock can re-sync on its own at an interval the consumer configures, in addition to `sync()`. Added in draft 8 (D33); the shape is under "Periodic re-sync" |

### The use case behind F9 to F10a

An application often needs to timestamp an event before any sync has succeeded. The intended pattern is:

1. When the event happens, the application stores the uptime reading and the system clock time for it, not a synchronized time.
2. It collects the `StateFlow`. An emission means a basis now exists.
3. It re-derives the true time of each cached event from the basis, using the uptime conversion.
4. If the process died before the sync (a crash, or the OS killing the app), the stored uptime may no longer be usable. The system clock conversion is the fallback for that case.

### Non-functional

| ID | Requirement |
|---|---|
| N1 | Built on current Kotlin and Ktor releases. This matters most for the JS and WasmJs targets |
| N2 | HTTP transport uses the Ktor HTTP client; the server component uses Ktor server |
| N3 | The primary module has no Ktor and no Play services dependency. On Android it depends on `androidx.startup` (D35) |
| N4 | Protocol logic (packet format, offset maths, sample selection) lives in common code and is unit-tested without a network |
| N5 | Coroutine-friendly: no blocking of the caller's thread, and cancellation propagates |
| N6 | Clean implementation. TIDAL's approach is a reference for the algorithm; no code is copied |
| N7 | No internal FS Ryan dependencies, in any module or in the build itself. Nothing closed-source, such as fsryan foundation, may be added. Every dependency and Gradle plugin must be open source and resolvable from public repositories |
| N8 | Every JVM and Android artifact targets JVM bytecode 21 |
| N9 | Creating a clock with persistence reads the store on the calling thread, so that a restored basis is in place when the factory returns. For the built-in Android and JVM stores that is a disk read the first time. Accepted (draft 8): the stored value is one short line, and the read stays synchronous |

### Out of scope for v1

- NTS (authenticated NTP)
- Targets beyond those in F1 (macOS, tvOS, watchOS, Linux, Windows, Node.js, the `iosX64` simulator)
- A hosted time endpoint. The library ships no default endpoint (D26)

## 3. Modules

| Artifact | Targets | Contents | Depends on |
|---|---|---|---|
| `kmp-time-basis` | All five | Base source interface, source injection, the function-backed source (F13), SNTP-over-UDP source (JVM, Android, iOS), uptime sources, boot identifiers, persistence and the platform stores, the synced clock and its APIs | Coroutines; `androidx.startup` on Android (D35) |
| `kmp-time-basis-http` | All five | Open-ended HTTP source: the caller supplies the Ktor `HttpClient`, how to build the request, and how to extract the time from the response | `kmp-time-basis`, Ktor client core |
| `kmp-time-basis-ktor-protocol` | All five | The wire contract shared by client and server: the configuration type holding the header name, and the time string format | Nothing |
| `kmp-time-basis-ktor-client` | All five | Opinionated HTTP source for the server module's route | `kmp-time-basis-http`, `kmp-time-basis-ktor-protocol` |
| `kmp-time-basis-ktor-server` | JVM to start | A `Route` extension that installs the `HEAD` time route | Ktor server core, `kmp-time-basis-ktor-protocol` |
| `kmp-time-basis-android-trustedtime` | Android | Source backed by Google's TrustedTime API | `kmp-time-basis`, Play services, `androidx.startup` |

Names other than `kmp-time-basis` are proposals.

A browser application must add an HTTP module or inject its own function, because the primary module alone has no transport that works in a browser.

## 4. Decisions

"Decided" means agreed in discussion. "Proposed" is a recommendation that still needs a yes or no. Every "Proposed" row is already implemented as written (section 7), so a "no" means changing code.

| # | Decision | Status |
|---|---|---|
| D1 | Apache 2.0, open source from the first commit | Decided |
| D2 | Uptime anchoring is the core design principle | Decided |
| D3 | Targets are JVM, Android, iOS, JS browser, WasmJs | Decided |
| D4 | SNTP over UDP first, HTTP fallback through a Ktor HTTP client | Decided |
| D5 | The caller passes the list of sources; the library has no default list. The recommended Android order is TrustedTime, then the SNTP code shared with JVM (reworded in draft 8: "defaults to" described no code) | Decided |
| D6 | Write our own implementation on current Kotlin, using TIDAL's approach as reference | Decided |
| D7 | Group ID `com.fsryan.util`, artifact `kmp-time-basis` | Decided |
| D8 | Time sources sit behind one base interface and are injected into the primary module | Decided |
| D9 | The HTTP source lives in its own module and is open-ended about how time is requested | Decided |
| D10 | A separate opinionated client module matches the server module | Decided |
| D11 | A Ktor server module adds a `HEAD` route that returns the time in a header, installable inside or outside authentication | Decided |
| D12 | Never-synced behavior is to throw an exception | Decided |
| D13 | A `StateFlow` holds the time basis, with no value before the first sync. It is the only place a `TimeBasis` is stored, and every sync emits | Decided |
| D14 | A synchronous API converts an uptime reading to synchronized time | Decided |
| D15 | A synchronous API converts a system clock time to synchronized time, documented as a last resort that is wrong whenever the wall clock has changed (reverses the draft 3 decision) | Decided |
| D15a | `TimeBasis` stores the system clock time at the sync, plus the source ID and source type | Decided |
| D15b | `sync()` is non-suspending and returns `Unit` | Decided |
| D15c | The library offers some persistence of the basis, with configurable trust | Decided in principle; design proposed below |
| D15d | No internal FS Ryan dependencies; the project builds from public repositories only | Decided |
| D16 | Withdrawn in draft 8 | — |
| D17 | Header names are chosen by the consumer in configuration | Decided |
| D18 | A consumer-injected `suspend` function returning a `kotlin.time.Instant` can act as a time source (draft 8: was an ISO-8601 string; an `Instant` keeps parsing, and its errors, with the consumer) | Decided |
| D19 | The function-backed source lives in the primary module, since it needs no HTTP. The HTTP module is then a Ktor-based way of producing that string | Proposed |
| D20 | The flow's type is `StateFlow<TimeBasis?>`, with `null` meaning "never synced" | Proposed |
| D21 | `TimeBasis` also carries the error bound of the sample it came from, and whether it was restored from persistence | Proposed |
| D21a | Because `sync()` returns nothing, failures need their own channel. A second `StateFlow` reports sync status: idle, in progress, or failed with a typed reason | Proposed |
| D21b | `sync()` launches on a coroutine scope supplied at construction. A call made while a sync is in flight does not start a second one | Proposed |
| D21c | Source ID is a string the consumer assigns to each injected source. Source type is a fixed set: SNTP, HTTP, TrustedTime, custom function | Proposed |
| D22 | The server sends one time header. The client assumes the server stamped it at the midpoint of the round trip | Proposed |
| D23 | The header-name configuration has a sensible default that the consumer can override, and the same configuration object is passed to both client and server | Proposed |
| D24 | ISO-8601 strings must carry a UTC designator or offset. The server module always writes fractional seconds | Proposed |
| D25 | The base interface for injected sources is named `TimeBasisSource`. This avoids `TimeSource`, which already exists in the standard library as `kotlin.time.TimeSource` with a different meaning | Proposed |
| D26 | The library ships no default HTTP endpoint. Cloudflare's `/cdn-cgi/trace` appears in the README as an example | Proposed |
| D27 | The server route also sets `Cache-Control: no-store`, and the docs cover the `Access-Control-Expose-Headers` setting browsers need to read a custom header cross-origin | Proposed |
| D28 | The server API is an extension on Ktor's `Route`, so placing it inside or outside `authenticate { }` is the caller's choice. The caller's `HttpClient` carries any credentials | Proposed |
| D29 | TrustedTime backing ships as a separate artifact | Proposed |
| D30 | Java NTP libraries (such as Apache Commons Net) are a reference, not a dependency | Proposed |
| D31 | Adopt TIDAL's selection logic: shortest round trip per server, then median offset across servers | Proposed |
| D32 | Add what TIDAL lacks: an origin-timestamp check on replies, typed errors, and cancellation that propagates | Proposed |
| D33 | Reversed in draft 8: periodic re-sync is part of v1, in Phase 1 (F19). Shape decided 2026-11-30, under "Periodic re-sync" | Decided |
| D33a | Persistence goes through a small storage interface the consumer implements or picks, so the primary module gains no storage dependency | Proposed |
| D33b | Trust in a persisted basis is one of three configured levels, described under "Persistence and trust" | Proposed |
| D33c | Reversed in draft 8: in a browser every page syncs for itself, and no basis is carried across page loads (see "Browser: every page syncs") | Decided |
| D33d | Withdrawn in draft 8 with D33c. It specified sharing through `performance.timeOrigin + performance.now()`, `localStorage`, cross-tab propagation and a wall-clock consistency check; that code was removed in draft 8 | — |
| D34 | Root package `com.fsryan.util.timebasis` | Proposed |
| D35 | On Android the library captures the application context through `androidx.startup`, and the application registers the initializer in its own manifest. No API takes a `Context`: a `Service` or an `Activity` is also a `Context`, callers would pass the wrong one, and only the application context lives as long as the process | Decided |

### Sync record and conversions

Each successful sync produces a new time basis: the synchronized time, the uptime reading and the system clock reading, all taken at the same moment, plus the source ID and type. It replaces the previous basis in the `StateFlow`.

A `StateFlow` delivers its current value to every new collector and may skip intermediate values for a slow collector. Both behaviors suit a "latest basis" state. Two syncs never produce equal values, because the uptime reading differs, so every sync is published.

| API | Computation | Affected by wall-clock changes |
|---|---|---|
| Current synced time | synced time + (uptime now − uptime at sync) | No |
| Uptime reading → synced time | synced time + (given uptime − uptime at sync) | No |
| System clock time → synced time (last resort) | given time + (synced time − system time at sync) | **Yes** |

The system clock conversion is correct only if the wall clock did not change between the moment the given time was captured and the sync. The library cannot detect such a change. The system clock time stored on `TimeBasis` carries the same warning: it is a snapshot of a clock that can change at any time.

### When a stored uptime reading stays usable

An uptime reading only means something relative to the same uptime counter. Whether a reading stored before process death can still be converted depends on the platform:

| Platform | Survives process death | Survives reboot | How to tell |
|---|---|---|---|
| Android | Yes | No | Boot count |
| iOS | Yes | No | Boot session identifier |
| JVM | No; `System.nanoTime()` has an arbitrary origin per process | No | Not applicable |
| Browser | Across pages of one browser session: expected yes, using `performance.timeOrigin + performance.now()`; to verify. Across a browser restart: no | No | Consistency check against the wall clock |

So on JVM the system clock conversion is the only option after process death. On Android and iOS it is needed only after a reboot. In a browser it should be needed only after the browser itself restarts. The library should expose a boot identifier where one exists, so an application can store it with each cached event and know which conversion to use.

### Persistence and trust

A persisted basis lets the library report synchronized time immediately after a restart, before any network sync. How it can be restored also depends on the platform:

- **Same boot, uptime still valid (Android, iOS):** the persisted basis is as good as when it was taken, apart from clock drift since the sync.
- **Otherwise:** the only way to re-anchor is through the wall clock, by comparing the current system time with the system time stored on the basis. That is exactly as reliable as the wall clock.

Proposed trust levels, chosen in configuration:

| Level | Behavior |
|---|---|
| None | Nothing is restored. The basis is absent until a network sync succeeds |
| Same boot only | Restore only when the stored uptime is provably on the same counter as the current one: a matching boot identifier on Android and iOS. On JVM this never restores. Browsers do not persist (see "Browser: every page syncs") |
| Wall clock allowed | As above; otherwise re-anchor through the wall clock |

Further proposed controls:

- A maximum age, after which a persisted basis is discarded whatever the level.
- A restored basis is marked as restored, so the application can tell it from a fresh sync.
- A network sync always replaces a restored basis.

### Browser: every page syncs

Decided in draft 8, reversing D33c and D33d: in a browser, no basis is carried from one page load to the next. Each page syncs for itself.

**Why.** A browser has no uptime counter that is known to span page loads. `performance.now()` restarts at zero on every page, and the earlier design added `performance.timeOrigin` to make readings comparable across pages. If a browser sets `timeOrigin` from the wall clock when a page loads, a page opened after the user moved the clock has its counter moved by the same amount. The consistency check that validated a stored basis cannot see that, because both of its measurements contain the move: the basis would be restored as fully trusted and `now()` would be wrong by the size of the move. Restoring a basis across page loads therefore trusts the wall clock, which defeats the purpose of the library.

**Consequence.** Every page load starts without a basis and has a short window, one fast request long, in which the clock cannot report the time and every read throws (F8). An application that must timestamp an event in that window uses the pattern of "The use case behind F9 to F10a": it stores an uptime reading for the event and converts it once the page's first sync emits a basis. Within one page that conversion does not involve the wall clock.

**In the code** (done in draft 8): on JS and WasmJs, `FSTimeBasisStorage.system()` returns a store that keeps nothing and `FSTimeBasisPersistence.system()` restores nothing, whatever its arguments. The `localStorage` store and the `BroadcastChannel` propagation are gone. The common declarations are unchanged, so common code still calls them on every platform, and no public signature changed. The browser uptime source is `performance.now()` alone. An application that wants a basis carried between pages anyway, and accepts the wall clock that implies, can inject a function source (F13). The consistency check stays in common code: Android and iOS use it when the device reports no boot identifier.

Within one page a single basis is used by every clock of that page that shares the same instance; sharing between tabs is out of scope with the rest.

### Periodic re-sync

Decided 2026-11-30 (F19, D33). The consumer passes an `FSTimeBasisResync` to the clock's factory, after `persistence`; `null`, the default, means the clock syncs only when `sync()` is called. `FSTimeBasisResync(interval = 1.hours, firstRetryDelay = 30.seconds, maxRetryDelay = interval)` throws for an interval under one minute or a non-positive first retry delay, and clamps the first retry delay to the interval and the maximum retry delay between the two.

| Topic | Behavior |
|---|---|
| Start | With no basis, the clock syncs as soon as it is created |
| When the next sync is due | `interval` after the sync of the current basis, on the clock's uptime source. A basis restored on the same uptime keeps its original sync time; one restored through the wall clock is due at once |
| Manual `sync()` | Unchanged. Any new basis starts the interval again: a periodic sync, a manual one, or a basis adopted from a shared store, so instances sharing a store do not both sync |
| Coalescing | A periodic sync goes through `sync()`; one that is due while a sync runs does nothing, and the due time is worked out again when that sync ends |
| Failures | After a failed sync, manual or periodic, retry after `firstRetryDelay`, doubling up to `maxRetryDelay`. A success, or an adopted basis, ends the retries. The basis stays in use, and `syncStatus` reports each failure |
| Sleep | The wait is re-checked against the uptime counter at least once a minute, because a timer can stop while the device sleeps and uptime keeps counting. The interval is a minimum, not a deadline |
| `dispose()` | Ends the schedule for good |
| Browsers | No special code. Each page syncs at load and then at the interval; hidden tabs throttle timers to about once a minute |

From Java: `FSTimeBasisUtil.create(FSTimeBasisResync.Companion, intervalMilliseconds, ...)`.

### Function-backed source

The consumer supplies `suspend () -> Instant`. For each sample the library:

1. Reads uptime.
2. Calls the function.
3. Reads uptime again.
4. Treats the returned instant as the time at the midpoint of the two uptime readings. Half the elapsed time is the error bound.

Several samples are taken and the one with the shortest elapsed time is kept.

Guidance to document for consumers:

- The function should do one request and nothing else. Retries, token refreshes or other work inside it widen the error bound.
- A time read from a string without fractional seconds only has whole-second resolution. The library cannot tell a truncated value from one that is exactly on the second.

### Uptime source per platform

| Platform | Clock | Note |
|---|---|---|
| Android | `SystemClock.elapsedRealtimeNanos()` | Keeps counting during device sleep |
| JVM | `System.nanoTime()` | Behavior across system sleep depends on the OS; to document |
| iOS | `clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW)` | Expected to keep counting during sleep; to verify on a device |
| Browser (JS, WasmJs) | `performance.timeOrigin + performance.now()` | Only readings from the same page are comparable (see "Browser: every page syncs"). Browsers may coarsen the resolution, and behavior across sleep varies; to verify |

### Typical source order

The application chooses the order by injection. These are the expected setups:

| Platform | 1st | 2nd | 3rd |
|---|---|---|---|
| Android | TrustedTime | SNTP over UDP | HTTP |
| JVM | SNTP over UDP | HTTP | |
| iOS | SNTP over UDP | HTTP | |
| Browser | HTTP | | |

### SNTP response validation

A reply is rejected when any of these holds:

- Mode is not "server"
- Leap indicator says the server clock is unsynchronized
- Stratum is 0 (kiss-of-death) or 16 and above
- The originate timestamp does not match the transmit timestamp we sent
- The transmit timestamp is zero
- Root delay or root dispersion exceeds the configured limit

Timestamps are parsed with era handling, so the 2036 rollover of the 32-bit seconds field is covered.

## 5. Tasks

### Phase 0: Project setup

- [x] Create the repository with the Apache 2.0 `LICENSE` and a README stub
- [x] Gradle KMP build with a version catalog, on current Kotlin and Ktor
- [x] Create the six modules from section 3 with their targets; confirm each compiles empty
- [x] Restrict Gradle repositories to public ones (Maven Central, Google, Gradle Plugin Portal), for both dependencies and plugins
- [ ] CI that builds and tests all targets (iOS needs a macOS runner), on a clean machine with no private repository credentials. The Forgejo workflows `test_fast` and `test_all` exist but have not run on a runner; `test_fast` runs only the tests `koverHtmlReport` runs, and the Android host and managed-device, browser and iOS simulator tests run only in `test_all`, on `main`
- [x] Sample app for every target, plus a sample Ktor server, for testing by hand (`app/README.md`)

### Phase 1: `kmp-time-basis` common core

- [x] Base source interface and a fake for tests
- [x] Uptime source interface and a fake for tests
- [x] Function-backed source: sampling, midpoint and error bound
- [x] NTP packet encode and decode, including era-aware timestamps
- [x] Response validation rules from section 4
- [x] Offset and round-trip maths from the four timestamps
- [x] Sample selection: shortest round trip per server, median across servers
- [x] Sync orchestration over the injected, ordered source list, with typed failures
- [x] `TimeBasis` type holding synced time, uptime, system clock time, source ID and source type
- [x] Not-synced exception, thrown by every read before the first sync
- [x] `StateFlow<TimeBasis?>`, `null` until the first sync, as the single store of the basis
- [x] Non-suspending `sync()` returning `Unit`, launched on a scope the clock owns and ends with `dispose()`, with in-flight calls coalesced
- [x] Sync status reporting for failures
- [x] Synchronous conversion from an uptime reading
- [x] Synchronous last-resort conversion from a system clock time, with its warning in the API documentation
- [x] `kotlin.time.Clock` implementation
- [x] Boot identifier abstraction, with a fake for tests
- [x] Storage interface, and restore logic for the three trust levels and maximum age
- [x] Unit tests for all of the above, with no network
- [x] Periodic re-sync at a configured interval (F19, D33), with its tests on the host, in browsers, on the iOS simulator and on the managed device

### Phase 2: SNTP over UDP on JVM and Android

- [x] Shared UDP source using `DatagramSocket`, off the caller's thread, with timeouts
- [x] IPv4 and IPv6 resolution (no test exercises IPv6)
- [x] Uptime sources for JVM and Android
- [x] Android boot identifier and a default storage implementation
- [x] JVM default storage on `java.util.prefs.Preferences` (untested)
- [x] Integration test against public NTP servers (opt-in: runs only with `KMP_TIME_BASIS_LIVE_TESTS=true`, which no CI workflow sets)

### Phase 3: `kmp-time-basis-http`

- [x] HTTP source taking a caller-supplied `HttpClient`
- [x] Hooks for building the request and for extracting the time from the response
- [x] Tests with Ktor's mock engine

### Phase 4: Ktor protocol, server and client

- [x] `kmp-time-basis-ktor-protocol`: configuration type with the header name, and the ISO-8601 format
- [x] `kmp-time-basis-ktor-server`: `Route` extension installing the `HEAD` route with a configurable path and header name
- [x] `Cache-Control: no-store` on the response
- [x] Server tests: route outside authentication, and inside `authenticate { }`
- [x] `kmp-time-basis-ktor-client`: source configured from the same configuration object
- [x] End-to-end test: client module against server module, with default and custom header names
- [x] Document the CORS configuration a browser client needs

### Phase 5: Browser targets

- [x] Remove browser persistence, per "Browser: every page syncs" and Q11
- [ ] Verify across Chrome, Firefox and Safari that the uptime source is unaffected by wall-clock changes within one page, including across device sleep
- [x] JS and WasmJs uptime source on `performance.now()` (was `performance.timeOrigin + performance.now()` until draft 8)
- [x] `localStorage`-backed storage, tolerant of storage being unavailable (removed in draft 8)
- [x] Consistency check for restoring a stored basis, with a configurable tolerance
- [x] Cross-tab propagation of a new basis (superseded by "Browser: every page syncs")
- [x] Browser tests: second page reuses the basis with no network call; basis discarded after a simulated wall-clock change (superseded likewise)
- [ ] Browser tests of the HTTP source, including a cross-origin request

### Phase 6: iOS

- [x] Decide the UDP implementation: Ktor `ktor-network`, Network.framework, or POSIX sockets
- [x] UDP source, non-blocking and cancellable
- [x] Uptime source
- [x] Boot session identifier and a default storage implementation
- [ ] Simulator tests, plus one run on a physical device

### Phase 7: `kmp-time-basis-android-trustedtime`

- [x] Confirm the current TrustedTime API against Google's documentation
- [x] Source that fails over when Play services is absent, outdated, or has no signal
- [x] Tests for each fail-over case, on the host and on the `pixel2api30` managed device, plus one against the device's real Play services

### Phase 8: Release

- [x] README: usage, source ordering, accuracy expectations, server setup, Cloudflare trace example. Keep it in step with this plan until release
- [ ] Manual test: change the device clock after sync and confirm the reported time does not move
- [ ] Publish to Maven Central

## 6. Open questions and items to verify

"Answered by code" means section 7 records what the implementation chose; it still needs confirming.

| # | Item | Needed for | Status |
|---|---|---|---|
| Q1 | Confirm the proposed module names and the root package | Phase 0 | Answered by code |
| Q2 | Confirm the type names `TimeBasis` and `TimeBasisSource` | Phase 1 | Answered by code: `FSTimeBasis`, `FSTimeBasisSource` |
| Q3 | Minimum Android API level and iOS version | Phase 0 | Open. Android: `minSdk` 24, provisional. iOS: the library sets none; the sample app uses 15.3 |
| Q4 | Should the server module target JVM only, or also Ktor server's native targets? | Phase 0 | Answered by code: JVM only |
| Q5 | How should sync failures be reported, given `sync()` returns `Unit`: a status `StateFlow` (D21a), or something else? | Phase 1 | Answered by code: `syncStatus` |
| Q5a | Confirm the three trust levels and the maximum-age control for persistence | Phase 1 | Answered by code |
| Q5b | Should the library ship default storage implementations per platform, or only the interface? | Phase 1 | Answered by code: a default store on every platform |
| Q5c | How to obtain a boot session identifier on iOS from Kotlin/Native. Unverified | Phase 6 | Answered by code; unverified on a device |
| Q5d | Is `performance.timeOrigin + performance.now()` a shared, wall-clock-independent timeline across same-origin pages? | D33d, Phase 5 | Moot: D33c reversed, every page syncs |
| Q5e | Tolerance for the browser consistency check, and whether it is configurable | Phase 5 | Moot with D33c reversed; the code has it configurable, 2 seconds by default |
| Q6 | Should the `Clock.now()` path throw the same exception as the other APIs, given that `kotlin.time.Clock` callers rarely expect a throw? | Phase 1 | Answered by code: it throws |
| Q7 | Does Ktor's `ktor-network` currently support UDP on the iOS targets? Unverified | Phase 6 | Moot: POSIX sockets chosen |
| Q8 | Behavior of each uptime source across device sleep, confirmed on real hardware | D2 | Open |
| Q9 | Does Cloudflare's `/cdn-cgi/trace` allow cross-origin reads from a browser? Unverified; only affects the README example | D26 | Open |
| Q10 | TIDAL networktime's license. Unverified; only relevant if any code were ever copied | D6 | Open |
| Q11 | Browser persistence code: remove it, or keep it as an explicit opt-in whose restores are reported as `RestoredThroughWallClock`? A later, wall-clock-free option to shorten the unsynced window is for a new page to ask a page of the origin that is still open for its current time over a `BroadcastChannel`, treated as a request and reply | Phase 5 | Answered: removed. The open-page hand-off is not planned |

## 7. Implementation notes (2026-11-27)

Phases 1 to 7 are implemented. A ticked task in section 5 has code and passing tests; what a tick does not cover is listed here.

### Proposed decisions the code adopts

Every "Proposed" row of section 4 was implemented as proposed, so each still needs a yes or no: D19 to D34. Choices the proposals left open:

| Topic | What the code does |
|---|---|
| Names (Q1, Q2) | `FSTimeBasisClock`, `FSTimeBasis`, `FSTimeBasisSource`, `FSTimeBasisSample`, `FSTimeBasisUptimeSource`, `FSTimeBasisBootIdentifierSource`, `FSTimeBasisStorage`, `FSTimeBasisPersistence`, `FSTimeBasisSyncStatus`, `FSTimeBasisProtocol`; one package per module under `com.fsryan.util.timebasis`, with no `internal` sub-package |
| Sync failures (Q5, D21a) | `syncStatus: StateFlow<FSTimeBasisSyncStatus>`: `Idle`, `InProgress`, `Failed(failures)`, one `FSTimeBasisSyncFailure` per source with a `FSTimeBasisSyncFailureReason` (`Timeout`, `Network`, `InvalidResponse`, `Unavailable`, `Unknown`) |
| `Clock.now()` (Q6) | Throws `FSTimeBasisNotSyncedException` like every other read |
| Trust levels (Q5a, D33b) | `FSTimeBasisPersistenceTrust.None`, `SameBootOnly` (the default), `WallClockAllowed`, plus `maxAge` |
| Default storage (Q5b) | A file in `noBackupFilesDir` on Android, a file in `Library/Application Support` marked with `NSURLIsExcludedFromBackupKey` on iOS, `java.util.prefs.Preferences` (the operating system user's node) on the JVM, nothing in browsers. On the JVM only a wall-clock restore is possible. Android and iOS used `SharedPreferences` and `NSUserDefaults` until 2026-12-02; both are backed up by default, and a basis restored from a backup onto another device can match its boot count on Android and be restored as same-uptime. A store an application supplies must be kept out of backups as well (the `FSTimeBasisStorage` KDoc says so) |
| D21 | `FSTimeBasis.errorBound`, and `FSTimeBasis.origin`: `Synced`, `RestoredOnSameUptime`, `RestoredThroughWallClock` |
| iOS boot identifier (Q5c) | `sysctl kern.bootsessionuuid`. Returns a value on the simulator; not run on a device |
| iOS UDP (Q7) | POSIX sockets on `Dispatchers.IO`, so the primary module keeps its coroutines-only dependency. `ktor-network` was not evaluated |
| Browser tolerance (Q5e) | Configurable, 2 seconds by default |
| SNTP request timestamp | A random nonce instead of the client time, checked against the reply's originate timestamp, so the wall clock is never read or disclosed |
| SNTP error bound | Half the round trip plus the server's root distance (half its root delay plus its root dispersion) |
| Default NTP servers | None, in line with D26 |
| Server response | `204 No Content`; default path `/time-basis`; default header `X-Time-Basis` |
| Server targets (Q4) | JVM only |

### Where the code departs from this plan

- **D21b, the supplied scope.** The FS Ryan playbook "Coroutine Scope Ownership and Cancellation Safety" forbids a `CoroutineScope` parameter on a public factory. The clock therefore owns its scope and exposes `dispose()`; the task wording "launched on the supplied scope" in Phase 1 no longer describes the code. Tests inject a scope through the internal constructor.
- **Names.** Every type follows the FS Ryan `FS<Feature>…` rule, so the names in sections 2 to 6 appear in code with an `FSTimeBasis` prefix: `TimeBasis` is `FSTimeBasis`, `TimeBasisSource` is `FSTimeBasisSource`, and the clock is `FSTimeBasisClock`.

### Java consumers

Not a requirement of this plan, added on request. `kotlin.time.Duration` members are name-mangled on the JVM, and `suspend` functions and flows cannot be used from Java. No function or contract in common sources exists for Java's sake; common code carries only JVM annotations. Everything else Java needs is in the `jvmAndAndroidMain` source sets (and the JVM-only server module):

- the fake constructors Java can call (`FSTimeBasisClock`, `FSTimeBasisProtocol`) carry `@JvmName("create")` and `@JvmOverloads`, so Java reads `FSTimeBasisClockFactory.create(...)`;
- functions for Java are extensions anchored on the type they belong to (`FSTimeBasisSource.Companion.sntpSource(...)`, `FSTimeBasisPersistence.Companion.create(...)`, `clock.addBasisListener(...)`). Anchoring comes first and Java's convenience second, so Java passes the anchor as the first argument: `FSTimeBasisUtil.sntpSource(FSTimeBasisSource.Companion, servers)`;
- Java sees them on `FSTimeBasisUtil`, `FSTimeBasisKtorClientUtil` and `FSTimeBasisTrustedTimeUtil`: the files carry `@file:JvmName`, and there are no objects;
- a Java test in `kmp-time-basis-ktor-server` uses all of it.

The open-ended source of `kmp-time-basis-http` stays Kotlin-only.

### Not done, or not verified

- The browser uptime source was exercised in headless Firefox only.
- **Fixed in draft 8: TrustedTime on out-of-date Play services took the full timeout.** On the emulator's Play services (version 201817019), `TrustedTime.createClient()` never completed: Play services waits for the user to update it. The source failed over with `Timeout` after its 10-second default instead of with `Unavailable`, so every sync on such a device waited that long before the next source. The source now checks the installed version first and fails over as `Unavailable` at once (about 20 ms on the emulator). The minimum, 240600000, is private to the TrustedTime client of `play-services-time` 16.0.1, so the source copies it; the version catalog says to check it when that library is updated. Found by the device test.
- **Fixed in draft 8: a crash on out-of-date Play services.** Play services 18.5 calls `androidx.core`'s `PendingIntentCompat` in that case but declares `androidx.core` 1.2.0, which lacks it, so an application that pulled in no newer `androidx.core` crashed instead of failing over. The TrustedTime module now declares `androidx.core` 1.10.1, the first line with the class. It needs compileSdk 33, below the 34 that `androidx.startup` 1.2.0 already needs, so it raises no consumer's compileSdk. The version check above keeps the source from reaching that call; the dependency stays for any other path that does. Found by the device test.
- Browser test of the HTTP source with a cross-origin request (Phase 5). The HTTP sources are tested in the browser against Ktor's mock engine only.
- Android: every KMP module with an Android target has the `pixel2api30` managed device of the module-shape playbook (*Scaffolding the Net Module Family*, Step 2), in the `test` source set tree, so the common tests run on it as well as the Android ones; `test_all` runs `pixel2api30AndroidDeviceTest`. The uptime source, boot count, file store, platform persistence and the SNTP transport are tested there. Only on the emulator, not on a physical device.
- iOS: simulator tests pass, including a live SNTP exchange by IP address. Host name resolution could not be exercised, because Gradle runs simulator tests standalone, without a resolver. Nothing has run on a physical device (Phase 6), and Q8 (uptime across sleep) is open on every platform.
- The TrustedTime API (Phase 7) was confirmed against the classes of `play-services-time` 16.0.1, not against Google's documentation pages.
- The sample apps: the desktop app was driven against the sample server, and the iOS app was launched in a simulator. The Android app and the two browser apps build, but were not run: this machine has no Android emulator, and no browser that could be driven. No app has run on a physical device.
- Phase 0 CI on a runner (the workflows exist), and Phase 8 apart from the README.
