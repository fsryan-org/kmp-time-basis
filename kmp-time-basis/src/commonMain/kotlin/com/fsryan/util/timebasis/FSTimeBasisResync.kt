package com.fsryan.util.timebasis

import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * How often an [FSTimeBasisClock] syncs by itself, and how it retries after a sync fails.
 *
 * Create one with the [FSTimeBasisResync] function and pass it to the [FSTimeBasisClock] function. A clock given one
 * keeps itself synced from the moment it is created:
 *
 * - With no basis, it syncs at once.
 * - With a basis, it syncs again [interval] after that basis was synced, as measured on the clock's
 * [FSTimeBasisUptimeSource]. Every new basis starts the interval again, whether it came from a periodic sync, a call to
 * [FSTimeBasisClock.sync], or another instance writing to a shared store. A basis restored on the same uptime counter
 * keeps the time of its original sync; a basis restored through the wall clock is synced again at once.
 * - After a sync fails, whoever started it, it retries after [firstRetryDelay], doubling the wait after each further
 * failure up to [maxRetryDelay]. The basis it had stays in use meanwhile, and the first success ends the retries.
 *
 * The interval is a minimum, not a deadline. The clock checks the uptime counter at least once a minute, so a device
 * that slept through the moment a sync was due syncs within about a minute of waking. A browser throttles the timers of
 * a hidden tab to about once a minute, which delays a sync by as much. A sync that is due while another one is running
 * does not start a second one.
 *
 * Values are immutable, and two values with the same properties are equal. Do not implement this interface outside
 * this library; members may be added in minor releases.
 */
interface FSTimeBasisResync {
    /** How long after the sync of the current basis the next sync is due. At least one minute. */
    val interval: Duration

    /** How long the clock waits after a failed sync before it retries. Positive, and at most [interval]. */
    val firstRetryDelay: Duration

    /**
     * The longest the clock waits between retries, however many syncs have failed in a row. From [firstRetryDelay] to
     * [interval].
     */
    val maxRetryDelay: Duration

    /** Anchors extension factories, such as the one for Java callers. */
    companion object
}

/**
 * Creates an [FSTimeBasisResync] for the `resync` parameter of the [FSTimeBasisClock] function.
 *
 * Pick the interval from the drift the application tolerates: a typical device clock drifts by 20 to 50 parts per
 * million, about 70 to 180 milliseconds an hour, which is about the error bound of a good sync. Every sync is a request
 * to every source that is tried, so keep the interval as long as that allows.
 *
 * @param interval how long after the sync of the current basis the next sync is due; at least one minute
 * @param firstRetryDelay how long to wait after a failed sync before retrying; a value above [interval] is treated as
 * [interval]
 * @param maxRetryDelay the cap for the doubling wait between retries; a value below [firstRetryDelay] is treated as
 * [firstRetryDelay], and one above [interval] as [interval]
 * @return the configuration
 * @throws IllegalArgumentException if [interval] is shorter than one minute or infinite, or if [firstRetryDelay] is
 * not positive
 * @sample com.fsryan.util.timebasis.samples.fsTimeBasisResyncSample
 */
fun FSTimeBasisResync(
    interval: Duration = DEFAULT_RESYNC_INTERVAL,
    firstRetryDelay: Duration = DEFAULT_RESYNC_FIRST_RETRY_DELAY,
    maxRetryDelay: Duration = interval,
): FSTimeBasisResync {
    require(interval >= MIN_RESYNC_INTERVAL && interval.isFinite()) {
        "The resync interval must be at least $MIN_RESYNC_INTERVAL and finite, but was $interval"
    }
    require(firstRetryDelay.isPositive()) { "The first retry delay must be positive, but was $firstRetryDelay" }
    val first = firstRetryDelay.coerceAtMost(interval)
    return FSTimeBasisResyncData(
        interval = interval,
        firstRetryDelay = first,
        maxRetryDelay = maxRetryDelay.coerceIn(first, interval),
    )
}

/** The interval of an [FSTimeBasisResync] when none is given. */
internal val DEFAULT_RESYNC_INTERVAL: Duration = 1.hours

/** The first retry delay of an [FSTimeBasisResync] when none is given. */
internal val DEFAULT_RESYNC_FIRST_RETRY_DELAY: Duration = 30.seconds

/** The shortest interval [FSTimeBasisResync] accepts, which keeps a clock from flooding its sources. */
internal val MIN_RESYNC_INTERVAL: Duration = 1.minutes

/**
 * Returns how long to wait before retrying after [failures] syncs in a row failed: [FSTimeBasisResync.firstRetryDelay]
 * after the first, doubled after each further one, and never more than [FSTimeBasisResync.maxRetryDelay].
 */
internal fun FSTimeBasisResync.retryDelayAfter(failures: Int): Duration {
    var delay = firstRetryDelay
    repeat(failures - 1) {
        if (delay >= maxRetryDelay) {
            return maxRetryDelay
        }
        delay *= 2
    }
    return delay.coerceAtMost(maxRetryDelay)
}

internal data class FSTimeBasisResyncData(
    override val interval: Duration,
    override val firstRetryDelay: Duration,
    override val maxRetryDelay: Duration,
): FSTimeBasisResync
