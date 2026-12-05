package com.fsryan.util.timebasis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class FSTimeBasisResyncTest {

    private val testResync = FSTimeBasisResync.test()

    @Test
    fun shouldKeepTheValuesItWasGivenWhenTheyAreInRange() {
        val expected = FSTimeBasisResyncData(testResync.interval, testResync.firstRetryDelay, testResync.maxRetryDelay)

        assertEquals<FSTimeBasisResync>(expected, testResync)
    }

    @Test
    fun shouldSyncHourlyAndRetryFromThirtySecondsUpToTheIntervalByDefault() {
        assertEquals<FSTimeBasisResync>(FSTimeBasisResyncData(1.hours, 30.seconds, 1.hours), FSTimeBasisResync())
    }

    @Test
    fun shouldRejectAnIntervalShorterThanAMinute() {
        assertFailsWith<IllegalArgumentException> { FSTimeBasisResync(interval = 1.minutes - 1.milliseconds) }
    }

    @Test
    fun shouldRejectAnInfiniteInterval() {
        assertFailsWith<IllegalArgumentException> { FSTimeBasisResync(interval = Duration.INFINITE) }
    }

    @Test
    fun shouldRejectAFirstRetryDelayThatIsNotPositive() {
        assertFailsWith<IllegalArgumentException> { FSTimeBasisResync(firstRetryDelay = Duration.ZERO) }
    }

    @Test
    fun shouldTreatAFirstRetryDelayAboveTheIntervalAsTheInterval() {
        val resync = FSTimeBasisResync(interval = testResync.interval, firstRetryDelay = testResync.interval * 2)

        assertEquals(testResync.interval, resync.firstRetryDelay)
    }

    @Test
    fun shouldTreatAMaxRetryDelayAboveTheIntervalAsTheInterval() {
        val resync = FSTimeBasisResync(interval = testResync.interval, maxRetryDelay = testResync.interval * 2)

        assertEquals(testResync.interval, resync.maxRetryDelay)
    }

    @Test
    fun shouldTreatAMaxRetryDelayBelowTheFirstRetryDelayAsTheFirstRetryDelay() {
        val resync = FSTimeBasisResync(
            interval = testResync.interval,
            firstRetryDelay = testResync.firstRetryDelay,
            maxRetryDelay = testResync.firstRetryDelay / 2,
        )

        assertEquals(testResync.firstRetryDelay, resync.maxRetryDelay)
    }

    @Test
    fun shouldDoubleTheRetryDelayAfterEachFailureUpToTheMaximum() {
        // A hand-computed table: 30 s doubling, capped at 2 minutes.
        val resync = FSTimeBasisResync(interval = 1.hours, firstRetryDelay = 30.seconds, maxRetryDelay = 2.minutes)
        val expected = mapOf(1 to 30.seconds, 2 to 60.seconds, 3 to 2.minutes, 4 to 2.minutes, 5 to 2.minutes)

        assertEquals(expected, expected.keys.associateWith { resync.retryDelayAfter(it) })
    }

    @Test
    fun shouldWaitTheMaximumRetryDelayAfterAnyNumberOfFailures() {
        assertEquals(testResync.maxRetryDelay, testResync.retryDelayAfter(Int.MAX_VALUE))
    }
}
