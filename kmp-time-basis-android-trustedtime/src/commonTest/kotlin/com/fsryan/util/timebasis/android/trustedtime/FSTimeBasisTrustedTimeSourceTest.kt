package com.fsryan.util.timebasis.android.trustedtime

import com.fsryan.util.timebasis.FSTimeBasisSyncFailureReason
import com.fsryan.util.timebasis.FSTimeBasisSourceException
import com.fsryan.util.timebasis.FSTimeBasisSourceType
import com.fsryan.util.timebasis.FSTimeBasisSample
import com.fsryan.util.timebasis.FSTimeBasisUptimeSource
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class FSTimeBasisTrustedTimeSourceTest {

    private val testId = "source-${Random.nextLong()}"
    private val testEpochMilliseconds = Random.nextLong(1_000_000_000_000L, 2_000_000_000_000L)
    private val testErrorMilliseconds = Random.nextLong(0L, 1_000L)
    private val uptimeAtStart = Random.nextLong(0L, 1_000_000_000_000L).nanoseconds
    private val testUptimeSource = object: FSTimeBasisUptimeSource {
        var now: Duration = uptimeAtStart

        override fun uptime(): Duration = now
    }

    private fun source(gateway: FSTimeBasisTrustedTimeGateway): FSTimeBasisTrustedTimeSourceImpl {
        return FSTimeBasisTrustedTimeSourceImpl(id = testId, timeout = 10.seconds, gateway = gateway)
    }

    private fun reasonForFailing(gateway: FSTimeBasisTrustedTimeGateway): FSTimeBasisSyncFailureReason {
        var reason: FSTimeBasisSyncFailureReason? = null
        runTest {
            reason = assertFailsWith<FSTimeBasisSourceException> { source(gateway).sample(testUptimeSource) }.reason
        }
        return requireNotNull(reason) { "the source did not fail" }
    }

    @Test
    fun shouldBeOfTypeTrustedTimeWithTheIdItWasGiven() {
        val source = source { error("not connected in this test") }

        assertEquals(listOf(testId, FSTimeBasisSourceType.TrustedTime), listOf(source.id, source.type))
    }

    @Test
    fun shouldReportTheServicesTimeWithItsErrorEstimateWhenThereIsASignal() = runTest {
        val readTook = Random.nextLong(2L, 1_000_000L).nanoseconds
        val source = source {
            FSTimeBasisTrustedTimeReader {
                testUptimeSource.now += readTook
                FSTimeBasisTrustedTimeReading(testEpochMilliseconds, testErrorMilliseconds)
            }
        }

        val sample = source.sample(testUptimeSource)

        val expected = FSTimeBasisSample(
            time = Instant.fromEpochMilliseconds(testEpochMilliseconds),
            uptime = uptimeAtStart + readTook / 2,
            errorBound = readTook / 2 + testErrorMilliseconds.milliseconds,
        )
        assertEquals(expected, sample)
    }

    @Test
    fun shouldReportTheServicesTimeWhenItGivesNoErrorEstimate() = runTest {
        val source = source {
            FSTimeBasisTrustedTimeReader { FSTimeBasisTrustedTimeReading(testEpochMilliseconds, null) }
        }

        val sample = source.sample(testUptimeSource)

        val expectedTime = Instant.fromEpochMilliseconds(testEpochMilliseconds)
        assertEquals(FSTimeBasisSample(expectedTime, uptimeAtStart, Duration.ZERO), sample)
    }

    @Test
    fun shouldConnectOnceWhenSampledRepeatedly() = runTest {
        var connections = 0
        val source = source {
            connections++
            FSTimeBasisTrustedTimeReader { FSTimeBasisTrustedTimeReading(testEpochMilliseconds, testErrorMilliseconds) }
        }

        repeat(Random.nextInt(2, 6)) { source.sample(testUptimeSource) }

        assertEquals(1, connections)
    }

    @Test
    fun shouldFailOverWithUnavailableWhenPlayServicesIsAbsent() {
        // Without Google Play services, creating the client fails with an exception from its API layer.
        val reason = reasonForFailing { throw IllegalStateException("Google Play services is missing") }

        assertEquals(FSTimeBasisSyncFailureReason.Unavailable, reason)
    }

    @Test
    fun shouldFailOverWithUnavailableWhenPlayServicesIsOutdated() {
        // An outdated Google Play services lacks the module, which surfaces as a failed Task.
        val reason = reasonForFailing { throw UnsupportedOperationException("API: TrustedTime.API is not available") }

        assertEquals(FSTimeBasisSyncFailureReason.Unavailable, reason)
    }

    @Test
    fun shouldFailOverWithUnavailableWhenThereIsNoTimeSignal() {
        val reason = reasonForFailing { FSTimeBasisTrustedTimeReader { null } }

        assertEquals(FSTimeBasisSyncFailureReason.Unavailable, reason)
    }

    @Test
    fun shouldFailOverWithUnavailableWhenReadingTheSignalThrows() {
        val reason = reasonForFailing { FSTimeBasisTrustedTimeReader { error("the client was disposed") } }

        assertEquals(FSTimeBasisSyncFailureReason.Unavailable, reason)
    }

    @Test
    fun shouldFailOverWithTimeoutWhenConnectingNeverCompletes() {
        val reason = reasonForFailing { awaitCancellation() }

        assertEquals(FSTimeBasisSyncFailureReason.Timeout, reason)
    }

    @Test
    fun shouldConnectAgainWhenAnEarlierConnectionFailed() = runTest {
        var playServicesIsReady = false
        val source = source {
            check(playServicesIsReady) { "Google Play services is updating" }
            FSTimeBasisTrustedTimeReader { FSTimeBasisTrustedTimeReading(testEpochMilliseconds, testErrorMilliseconds) }
        }
        assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        playServicesIsReady = true

        assertEquals(Instant.fromEpochMilliseconds(testEpochMilliseconds), source.sample(testUptimeSource).time)
    }
}
