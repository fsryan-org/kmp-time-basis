package com.fsryan.util.timebasis

import kotlinx.cinterop.ExperimentalForeignApi
import platform.posix.CLOCK_MONOTONIC_RAW
import platform.posix.clock_gettime_nsec_np
import kotlin.time.Duration.Companion.nanoseconds

/**
 * iOS: reads `clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW)`, which counts during device sleep. A stored reading stays
 * usable until the device reboots.
 */
@OptIn(ExperimentalForeignApi::class)
actual fun FSTimeBasisUptimeSource.Companion.system(): FSTimeBasisUptimeSource {
    return FSTimeBasisUptimeSource { clock_gettime_nsec_np(CLOCK_MONOTONIC_RAW.toUInt()).toLong().nanoseconds }
}
