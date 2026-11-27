package com.fsryan.util.timebasis

import kotlin.time.Duration.Companion.nanoseconds

/**
 * JVM: reads `System.nanoTime()`. Its origin is arbitrary per process, so a reading stored by an earlier process is
 * unusable, and whether it counts during system sleep depends on the operating system.
 */
actual fun FSTimeBasisUptimeSource.Companion.system(): FSTimeBasisUptimeSource {
    return FSTimeBasisUptimeSource { System.nanoTime().nanoseconds }
}
