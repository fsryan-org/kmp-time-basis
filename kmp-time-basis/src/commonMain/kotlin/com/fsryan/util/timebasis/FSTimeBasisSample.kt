package com.fsryan.util.timebasis

import kotlin.time.Duration
import kotlin.time.Instant

/**
 * One reading from an [FSTimeBasisSource]: a time, and the uptime reading at which that time was true.
 *
 * Create one with the [FSTimeBasisSample] function. Only an implementation of [FSTimeBasisSource] needs to; the
 * built-in sources create their own.
 */
interface FSTimeBasisSample {
    /** The time the source reported, as it was at [uptime]. */
    val time: Instant

    /**
     * The uptime reading at which [time] was true, taken from the [FSTimeBasisUptimeSource] passed to
     * [FSTimeBasisSource.sample].
     */
    val uptime: Duration

    /** How far [time] may be from the true time, in either direction; never negative. */
    val errorBound: Duration
}

/**
 * Creates an [FSTimeBasisSample].
 *
 * @param time the time the source reported, as it was at [uptime]
 * @param uptime the uptime reading at which [time] was true, taken from the [FSTimeBasisUptimeSource] passed to
 * [FSTimeBasisSource.sample]
 * @param errorBound how far [time] may be from the true time, in either direction; for a request and reply this is
 * normally half the round trip
 * @return a sample holding the three values
 * @throws IllegalArgumentException if [errorBound] is negative
 */
fun FSTimeBasisSample(time: Instant, uptime: Duration, errorBound: Duration): FSTimeBasisSample {
    require(!errorBound.isNegative()) { "errorBound must not be negative, but was $errorBound" }
    return FSTimeBasisSampleData(time = time, uptime = uptime, errorBound = errorBound)
}

private data class FSTimeBasisSampleData(
    override val time: Instant,
    override val uptime: Duration,
    override val errorBound: Duration,
): FSTimeBasisSample
