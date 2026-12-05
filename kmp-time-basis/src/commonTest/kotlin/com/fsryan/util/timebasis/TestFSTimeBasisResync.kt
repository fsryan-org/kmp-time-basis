package com.fsryan.util.timebasis

import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Creates a random [FSTimeBasisResync] in whole seconds, so that virtual time hits its due times exactly: an interval
 * from one minute to one day, a first retry delay from one second up to the interval, and a maximum retry delay between
 * the two.
 */
internal fun FSTimeBasisResync.Companion.test(
    interval: Duration = Random.nextLong(60L, 86_400L).seconds,
    firstRetryDelay: Duration = Random.nextLong(1L, interval.inWholeSeconds + 1).seconds,
    maxRetryDelay: Duration = Random.nextLong(firstRetryDelay.inWholeSeconds, interval.inWholeSeconds + 1).seconds,
): FSTimeBasisResync {
    return FSTimeBasisResync(interval = interval, firstRetryDelay = firstRetryDelay, maxRetryDelay = maxRetryDelay)
}
