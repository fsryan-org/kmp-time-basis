package com.fsryan.util.timebasis

import kotlin.time.Duration

/**
 * A monotonic counter of elapsed time that changes to the device's date and time settings do not affect.
 *
 * An [FSTimeBasisClock] reads it once at each sync and again whenever it is asked for the time. Consumers may implement
 * this interface, usually only in tests; it has one function to implement, so a lambda will do.
 * [FSTimeBasisUptimeSource.Companion.system] is the counter of the platform.
 */
fun interface FSTimeBasisUptimeSource {
    /**
     * Reads the counter.
     *
     * A reading only means something relative to another reading of the same counter. Whether a reading stored before
     * the process died is still on the same counter depends on the platform; see
     * [FSTimeBasisUptimeSource.Companion.system].
     *
     * @return the time elapsed since the counter's origin; the origin is arbitrary and the value may be negative
     */
    fun uptime(): Duration

    /** Anchors [system][FSTimeBasisUptimeSource.Companion.system]. */
    companion object
}

/**
 * Creates the uptime counter of the platform.
 *
 * The implementation depends on the platform:
 * - Android: `SystemClock.elapsedRealtimeNanos()`. Counts during device sleep. A stored reading stays usable until the
 * device reboots.
 * - JVM: `System.nanoTime()`. Whether it counts during system sleep depends on the operating system. Its origin is
 * arbitrary per process, so a stored reading is unusable after the process ends.
 * - iOS: `clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW)`. Counts during device sleep. A stored reading stays usable until
 * the device reboots.
 * - Browser (JS and WasmJs): `performance.timeOrigin + performance.now()`, so that readings taken on different pages of
 * one browser session are comparable. Browsers may coarsen its resolution.
 *
 * @return a source that reads the platform's counter
 */
expect fun FSTimeBasisUptimeSource.Companion.system(): FSTimeBasisUptimeSource
