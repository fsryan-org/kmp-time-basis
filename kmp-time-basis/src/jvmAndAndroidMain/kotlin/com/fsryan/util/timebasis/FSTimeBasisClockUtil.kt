@file:JvmName("FSTimeBasisUtil")
@file:JvmMultifileClass

package com.fsryan.util.timebasis

import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant

/**
 * Reads the uptime counter of the platform in nanoseconds, for callers that cannot use a `Duration`, such as Java. From
 * Java this is `FSTimeBasisUtil.systemUptimeNanoseconds(FSTimeBasisUptimeSource.Companion)`; Kotlin callers use
 * `FSTimeBasisUptimeSource.system().uptime()`.
 *
 * @receiver the companion of [FSTimeBasisUptimeSource], which anchors this function
 * @return the reading in nanoseconds; store it with an event and convert it with [timeAtUptimeNanoseconds]
 */
fun FSTimeBasisUptimeSource.Companion.systemUptimeNanoseconds(): Long = system().uptime().inWholeNanoseconds

/**
 * Converts an uptime reading in nanoseconds to a synchronized time, using the clock's current basis. This is
 * [FSTimeBasisClock.timeAtUptime] for callers that cannot use `kotlin.time.Duration`, such as Java.
 *
 * @receiver the clock whose basis to use
 * @param uptimeNanoseconds a reading
 * [systemUptimeNanoseconds][FSTimeBasisUptimeSource.Companion.systemUptimeNanoseconds] returned during the current boot
 * @return the synchronized time at the moment the reading was taken
 * @throws FSTimeBasisNotSyncedException if the clock has no basis
 */
fun FSTimeBasisClock.timeAtUptimeNanoseconds(uptimeNanoseconds: Long): Instant {
    return timeAtUptime(uptimeNanoseconds.nanoseconds)
}

/**
 * Converts an uptime reading in nanoseconds to a synchronized time. This is [FSTimeBasis.timeAtUptime] for callers that
 * cannot use `kotlin.time.Duration`, such as Java.
 *
 * @receiver the basis to use
 * @param uptimeNanoseconds a reading
 * [systemUptimeNanoseconds][FSTimeBasisUptimeSource.Companion.systemUptimeNanoseconds] returned during the boot of the
 * basis
 * @return the synchronized time at the moment the reading was taken
 */
fun FSTimeBasis.timeAtUptimeNanoseconds(uptimeNanoseconds: Long): Instant {
    return timeAtUptime(uptimeNanoseconds.nanoseconds)
}

/**
 * Returns [FSTimeBasis.uptimeAtSync] in nanoseconds, for callers that cannot use `kotlin.time.Duration`, such as Java.
 *
 * @receiver the basis to read
 * @return the uptime reading at the sync, comparable with
 * [systemUptimeNanoseconds][FSTimeBasisUptimeSource.Companion.systemUptimeNanoseconds]
 */
fun FSTimeBasis.uptimeAtSyncNanoseconds(): Long = uptimeAtSync.inWholeNanoseconds

/**
 * Returns [FSTimeBasis.errorBound] in nanoseconds, for callers that cannot use `kotlin.time.Duration`, such as Java.
 *
 * @receiver the basis to read
 * @return how far the synchronized time of the basis may be from the true time, in either direction
 */
fun FSTimeBasis.errorBoundNanoseconds(): Long = errorBound.inWholeNanoseconds
