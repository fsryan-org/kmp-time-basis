package com.fsryan.util.timebasis

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class FSTimeBasisFunctionSourceTest {

    private val testTime = randomInstant()
    private val uptimeAtStart = randomUptime()
    private val testUptimeSource = FSFakeTimeBasisUptimeSource(uptimeAtStart)

    /** A fetch that takes each of [elapsed] in turn on the uptime counter, and returns [testTime]. */
    private fun fetchTaking(elapsed: List<Duration>): suspend () -> Instant {
        val remaining = elapsed.toMutableList()
        return {
            testUptimeSource.now += remaining.removeFirst()
            testTime
        }
    }

    @Test
    fun shouldPlaceTheTimeAtTheMidpointOfTheCallWithHalfTheElapsedTimeAsTheErrorBound() = runTest {
        val elapsed = randomDuration(max = 1.minutes)
        val source = FSTimeBasisSource.function(id = randomId(), samples = 1, fetch = fetchTaking(listOf(elapsed)))

        val sample = source.sample(testUptimeSource)

        assertEquals(FSTimeBasisSample(testTime, uptimeAtStart + elapsed / 2, elapsed / 2), sample)
    }

    @Test
    fun shouldKeepTheSampleWithTheShortestElapsedTime() = runTest {
        val shortest = randomDuration(max = 1.seconds)
        val source = FSTimeBasisSource.function(
            id = randomId(),
            samples = 3,
            fetch = fetchTaking(listOf(shortest + 2.seconds, shortest, shortest + 1.seconds)),
        )

        val sample = source.sample(testUptimeSource)

        val uptimeAtShortestMidpoint = uptimeAtStart + shortest + 2.seconds + shortest / 2
        assertEquals(FSTimeBasisSample(testTime, uptimeAtShortestMidpoint, shortest / 2), sample)
    }

    @Test
    fun shouldCallTheFunctionOnceWhenFewerThanOneSampleIsAskedFor() = runTest {
        var calls = 0
        val source = FSTimeBasisSource.function(id = randomId(), samples = 0) {
            calls++
            testTime
        }

        source.sample(testUptimeSource)

        assertEquals(1, calls)
    }

    @Test
    fun shouldUseTheSamplesTakenSoFarWhenALaterCallFails() = runTest {
        var calls = 0
        val source = FSTimeBasisSource.function(id = randomId(), samples = 3) {
            if (++calls > 1) error("the second call fails") else testTime
        }

        val sample = source.sample(testUptimeSource)

        assertEquals(FSTimeBasisSample(testTime, uptimeAtStart, Duration.ZERO), sample)
    }

    @Test
    fun shouldFailWithTimeoutWhenTheFunctionDoesNotReturnInTime() = runTest {
        val timeout = randomDuration(max = 1.minutes)
        val source = FSTimeBasisSource.function(id = randomId(), timeout = timeout) { awaitCancellation() }

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(FSTimeBasisSyncFailureReason.Timeout, failure.reason)
    }

    @Test
    fun shouldFailWithUnknownWhenTheFunctionThrows() = runTest {
        val source = FSTimeBasisSource.function(id = randomId()) { error("the function fails") }

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(FSTimeBasisSyncFailureReason.Unknown, failure.reason)
    }

    @Test
    fun shouldKeepTheReasonWhenTheFunctionThrowsASourceException() = runTest {
        val thrown = FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.entries.random(), randomId())
        val source = FSTimeBasisSource.function(id = randomId()) { throw thrown }

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(thrown, failure)
    }

    @Test
    fun shouldCarryTheTypeItWasGiven() {
        val type = FSTimeBasisSourceType.entries.random()

        val source = FSTimeBasisSource.function(id = randomId(), type = type) { testTime }

        assertEquals(type, source.type)
    }
}
