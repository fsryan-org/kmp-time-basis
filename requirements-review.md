# Requirements review: `kmp-time-basis-plan.md` against the code

Reviewed 2026-11-28 on branch `ci-test-workflows` at `7786880`. Plan revision: draft 7. Nothing was built or run for this
review; it compares the plan with the source, the build files, the tests, the README and `pre-release-steps.md`.

Each finding says what to change: the plan (**Plan**), the code (**Code**), or a decision that is still needed (**Decide**).

## Resolutions (2026-11-28)

| Finding | Resolution | Done in |
|---|---|---|
| 1.1 browser `timeOrigin` | Decided: every page syncs; no basis is carried across page loads. D33c reversed, D33d withdrawn, "Browser: every page syncs" replaces the sharing section, Q5d moot. Removed (Q11): the browser `system()` store keeps nothing and the browser persistence restores nothing; signatures unchanged. Uptime is `performance.now()` alone | plan draft 8, code, README, samples |
| 1.2 blocking store reads | Acceptable, but avoid if easy. Warming `SharedPreferences` in the initializer was rejected: the *androidx.startup* playbook (85426) says the initializer only stores a reference and must not warm a cache. Decided: keep the synchronous read; the file stays small | plan draft 8 (N9) |
| Playbook gap: managed device | *Scaffolding the Net Module Family* Step 2 and *CI Workflows* Step 2 require a `pixel2api30` managed device and `pixel2api30AndroidDeviceTest` in `test_all`. Added to the four KMP modules and TrustedTime, in the `test` tree so common tests run on the device; `test_all` runs it. Found two TrustedTime defects: a crash on out-of-date Play services (fixed by declaring `androidx.core` 1.10.1) and a 10 s timeout instead of `Unavailable` (fixed by checking the Play services version before connecting) | build files, CI, plan §7 |
| 2.1 F13 | `Instant` is the requirement. F13, D18 and the Phase 1 task reworded; `FSTimeBasisSourceType.Function` KDoc fixed | plan draft 8, code |
| 2.2 F4 | The caller passes the list; no default. F4 and D5 reworded | plan draft 8 |
| 2.3 `androidx.startup` | Intentional. D35 added; N3 and the module table updated; README line fixed | plan draft 8, README |
| 2.4 F8/F9/F9a | Reworded for restores and adopted bases; F12 now names crashes and OS kills | plan draft 8, README |
| 3 stale statements | All updated; open questions now have a status column | plan draft 8 |
| 4 iOS targets, JVM 21 | Correct as is. Recorded in F1 and N8 | plan draft 8 |
| 4 FS Ryan endpoint | Removed from the plan (D16 withdrawn, out-of-scope line reworded); `pre-release-steps.md` notes the old drafts in git history | plan draft 8 |
| 4 other small gaps | Recorded on the Phase 0 and Phase 2 tasks and in the SNTP rule list | plan draft 8 |

## 1. Risks the plan understates

### 1.1 The browser consistency check may accept a basis that is wrong after a wall-clock change — Decide, Plan

`FSTimeBasisPersistenceWebTest` states that `performance.timeOrigin` "is the wall clock time at navigation", and
`shouldReadAnUptimeNearTheWallClockWhenThePageJustLoaded` checks exactly that. If it is true, a page opened after the user
moves the wall clock by Δ has its uptime origin moved by Δ too. Both elapsed times in the check (`uptimeElapsed` and
`systemTimeElapsed` in `FSTimeBasisPersistedBasis.kt`) then contain Δ, they agree, the basis is restored as
`RestoredOnSameUptime`, and `now()` is wrong by Δ. Nothing marks it as suspect.

The plan (section 4, "Validity check") says a disagreement catches a wall-clock change, and frames Q5d as "is the
timeline shared?", whose bad outcome is a discarded basis. The worse outcome, a silently wrong basis, is not mentioned.
`shouldDiscardTheStoredBasisWhenTheWallClockChanged` moves only the fake system clock, not `timeOrigin`, so it tests the
favorable case only.

- Add this failure mode to Q5d and to the browser section, and make the Chrome/Firefox/Safari check include "change the
  OS clock, then open a new page".
- If browsers do derive `timeOrigin` from the wall clock, the browser same-uptime restore cannot be told apart from a
  wall-clock restore, and it should be reported as `RestoredThroughWallClock` (or need `WallClockAllowed`).
- F5 ("the wall clock is never read") holds within one page only; in a browser the uptime counter itself starts from the
  wall clock. Say so in F5 or in the uptime table.

### 1.2 The default Android and JVM stores block the thread that creates the clock — Decide, Code or Plan

N5 says nothing blocks the caller's thread. The clock calls `storage.read()` undispatched on the creating thread
(`FSTimeBasisClock.kt:165`), so that a restore is visible when the factory returns. The library's own Android store
calls `getSharedPreferences(...).getString(...)`, which blocks until the file is loaded from disk; on the main thread
that is a StrictMode disk-read violation. The JVM store (`java.util.prefs`) does disk I/O too. `FSTimeBasisStorage`'s
KDoc tells implementers not to block for long, but the built-in stores do.

Either accept it and say so in N5 and the README ("creating a clock with `FSTimeBasisPersistence.system()` reads from
disk"), or move the built-in reads to `Dispatchers.IO` and give up "restored before the factory returns" for them.

## 2. Requirements the code does not meet as written

### 2.1 F13 / D18: the function source takes an `Instant`, not an ISO-8601 string — Plan

F13 and D18 say the injected function returns an ISO-8601 string. The code
(`FSTimeBasisSource.Companion.function`) takes `suspend () -> Instant`, and so do section 4 "Function-backed source" and
the README. The plan contradicts itself. The core module has no ISO-8601 parsing at all, yet the Phase 1 task
"Function-backed source: sampling, ISO-8601 parsing, midpoint and error bound" is ticked; parsing exists only in
`FSTimeBasisProtocol.parse`.

- Reword F13/D18 to `suspend () -> Instant` (the consumer parses), and fix the Phase 1 task wording.
- **Code:** the KDoc of `FSTimeBasisSourceType.Function` still says "returns the time as an ISO-8601 string".

### 2.2 F4: TrustedTime is not used "by default" — Plan

The library has no default source list. TrustedTime comes first only if the application puts it first. That matches
D8 and "Typical source order", but not F4's wording. Reword F4 to "the recommended Android order is…", or add a default
Android source list, which the plan does not otherwise call for.

### 2.3 Module table and N3: the primary module depends on `androidx.startup` on Android — Plan, README

Section 3 says `kmp-time-basis` depends on "Coroutines only", and the README says "depends only on kotlinx-coroutines".
`kmp-time-basis/build.gradle.kts` has `androidMain` `api(libs.androidx.startup.runtime)`, and so does the TrustedTime
module. N3 (no Ktor, no Play services) still holds. Update the table and the README, and record the
`androidx.startup` decision (it is in `pre-release-steps.md` but not in the plan's decisions).

### 2.4 F8, F9, F9a predate persistence — Plan, README

- F8 "before the first successful sync, any request … throws" and F9 "absent until the first sync": with persistence, a
  restored basis makes reads succeed before any sync. The condition is "while no basis exists". The README's "holds
  `null` until the first sync" and "before the first sync, every read throws" have the same gap.
- F9a "the `StateFlow` is the only place a `TimeBasis` is stored": the store also holds one. It means "the only
  in-memory copy the clock reads from".
- F9a "every sync causes an emission": a basis adopted from another tab also emits, with no sync by this clock. That is
  the intended propagation, but the requirement should say emissions come from syncs and from restores.

## 3. Stale statements in section 7 and the task list

| Where | Plan says | Code / repo |
|---|---|---|
| §7 "Default storage (Q5b)" | "None on the JVM" | `FSTimeBasisStorageJvm.kt` uses `java.util.prefs.Preferences`; README documents it |
| §7 "Not done" | "Phase 0 CI on a runner" | `.forgejo/workflows/test_fast.yaml` and `test_all.yaml` exist; neither has run on a runner, so the Phase 0 box is rightly unticked. Say the workflows exist |
| §7 "Not done" | "all of Phase 8" | The README already has usage, source ordering, accuracy, server setup, CORS and the Cloudflare trace example. The README task is mostly done; publishing and the manual clock-change test are not |
| §7 "Proposed decisions the code adopts" | D19 to D34 still "Proposed" | All implemented; each still needs a yes/no (unchanged), but the section 4 table could say "Proposed (implemented)" so it stops reading as unbuilt |
| Phase 1 task | "launched on the supplied scope" | The clock owns its scope (already noted under "departs from this plan"); fix the task text itself |
| Q3 | open | `android-minSdk = 24` (provisional, per `pre-release-steps.md`). The library sets no iOS deployment target; the sample app's is 15.3 |
| Q1, Q2, Q4, Q5, Q5a, Q5b, Q5e, Q6, Q7 | listed as open | Answered by the code (§7 table). Mark them "answered by code, pending confirmation" |

## 4. Smaller gaps worth recording

- **F1, iOS targets.** Only `iosArm64` and `iosSimulatorArm64`; no `iosX64` (Intel simulators). State it in F1/D3.
- **JVM 21.** Every module targets JVM bytecode 21. The plan sets no Java level for consumers; add it as a requirement or
  decision, since it rules out Java 17 servers and applications.
- **SNTP validation.** The code also rejects a reply with a zero transmit timestamp. Add it to the section 4 list.
- **Phase 2, "Integration test against public NTP servers".** It exists but runs only with
  `KMP_TIME_BASIS_LIVE_TESTS=true`, and no CI workflow sets it. The tick should say so.
- **Phase 2, "IPv4 and IPv6 resolution".** Implemented (`InetAddress.getAllByName`, `getaddrinfo` with `AF_UNSPEC`), but
  no test touches IPv6.
- **JVM persistence.** The `Preferences` store and the JVM `FSTimeBasisPersistence.system()` (which drops
  `uptimeConsistencyTolerance`) have no tests.
- **CI split.** `test_fast` (branches, PRs) runs only what `koverHtmlReport` runs; the Android host, browser and iOS
  simulator tests run only in `test_all`, on `main`. Worth stating, or adding to `test_fast`.
- **Out of scope "A public time endpoint".** Section 4 still names "FS Ryan's own endpoint" (D16), and
  `pre-release-steps.md` asks whether the plan belongs in public history. Unchanged; listed so it is not forgotten.

## 5. Verified as matching

F2, F3 (no SNTP source on browser targets; fallback by order), F5 (outside the browser caveat in 1.1), F6 (nanosecond
`Instant`s; TrustedTime is whole milliseconds), F7, F9b plus D21 (`errorBound`, `origin`), F10, F10a with its warning,
F11, F11a, F12 with the three trust levels and `maxAge`, F14, F15 to F18, N2, N4, N6 (not checked against TIDAL source),
N7 (public repositories only, enforced in `settings.gradle.kts`), D19 to D34 as described in §7, the SNTP rules and era
handling, sync coalescing, typed failures, and the Java entry points.
