package com.fsryan.util.timebasis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class FSTimeBasisClockResyncTest {

    private val testScope = TestScope()
    private val testUptimeSource = FSVirtualTimeUptimeSource(testScope.testScheduler)
    private val testSystemClock = FSFakeTimeBasisSystemClock()
    private val testResync = FSTimeBasisResync.test()
    private val testBootIdentifier = randomId()
    private val testStorage = FSFakeTimeBasisStorage()
    private val testFailure = FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.entries.random(), randomId())

    /** The virtual time at which a source was asked for a sample, in order, whichever source it was. */
    private val sampledAt = mutableListOf<Duration>()

    private val answeringSource = recordingSource { uptimeSource ->
        FSTimeBasisSample(randomInstant(), uptimeSource.uptime(), randomDuration(max = 500.milliseconds))
    }
    private val failingSource = recordingSource { throw testFailure }

    private fun recordingSource(answer: suspend (FSTimeBasisUptimeSource) -> FSTimeBasisSample): FSTimeBasisSource {
        return FSFakeTimeBasisSource { uptimeSource ->
            sampledAt += testScope.testScheduler.currentTime.milliseconds
            answer(uptimeSource)
        }
    }

    private fun persistence(trust: FSTimeBasisPersistenceTrust): FSTimeBasisPersistence {
        return FSTimeBasisPersistence(
            storage = testStorage,
            trust = trust,
            bootIdentifierSource = FSFakeTimeBasisBootIdentifierSource(testBootIdentifier),
        )
    }

    private fun TestScope.clock(
        source: FSTimeBasisSource,
        resync: FSTimeBasisResync? = testResync,
        persistence: FSTimeBasisPersistence? = null,
    ): FSTimeBasisClock {
        return FSTimeBasisClockImpl(
            sources = listOf(source),
            uptimeSource = testUptimeSource,
            systemClock = testSystemClock,
            persistence = persistence,
            scope = backgroundScope,
            resync = resync,
        )
    }

    @Test
    fun shouldSyncAtOnceWhenCreatedWithoutABasis() = testScope.runTest {
        clock(answeringSource)
        runCurrent()

        assertEquals(listOf(Duration.ZERO), sampledAt)
    }

    @Test
    fun shouldNeverSyncByItselfWithoutResync() = testScope.runTest {
        clock(answeringSource, resync = null)
        advanceTimeBy(1.days)
        runCurrent()

        assertEquals(emptyList(), sampledAt)
    }

    @Test
    fun shouldSyncAgainEachTimeTheIntervalPasses() = testScope.runTest {
        clock(answeringSource)
        advanceTimeBy(testResync.interval * 3)
        runCurrent()

        val interval = testResync.interval
        assertEquals(listOf(Duration.ZERO, interval, interval * 2, interval * 3), sampledAt)
    }

    @Test
    fun shouldStartTheIntervalAgainWhenSyncIsCalled() = testScope.runTest {
        val clock = clock(answeringSource)
        val calledAfter = Random.nextLong(1L, testResync.interval.inWholeSeconds).seconds
        runCurrent()

        advanceTimeBy(calledAfter)
        clock.sync()
        advanceTimeBy(testResync.interval)
        runCurrent()

        assertEquals(listOf(Duration.ZERO, calledAfter, calledAfter + testResync.interval), sampledAt)
    }

    @Test
    fun shouldRetryWithADoublingDelayUpToTheMaximumWhenSyncsFail() = testScope.runTest {
        // A hand-computed table: 30 s doubling, capped at 2 minutes, so retries at 30 s, 90 s, 210 s and 330 s.
        val resync = FSTimeBasisResync(interval = 1.hours, firstRetryDelay = 30.seconds, maxRetryDelay = 2.minutes)
        clock(failingSource, resync = resync)

        advanceTimeBy(330.seconds)
        runCurrent()

        assertEquals(listOf(0.seconds, 30.seconds, 90.seconds, 210.seconds, 330.seconds), sampledAt)
    }

    @Test
    fun shouldSyncAtTheIntervalAgainWhenARetrySucceeds() = testScope.runTest {
        var failed = false
        val failingOnce = recordingSource { uptimeSource ->
            if (!failed) {
                failed = true
                throw testFailure
            }
            FSTimeBasisSample(randomInstant(), uptimeSource.uptime(), randomDuration(max = 500.milliseconds))
        }
        clock(failingOnce)

        advanceTimeBy(testResync.firstRetryDelay + testResync.interval)
        runCurrent()

        val retry = testResync.firstRetryDelay
        assertEquals(listOf(Duration.ZERO, retry, retry + testResync.interval), sampledAt)
    }

    @Test
    fun shouldNotStartASecondSyncWhenOneIsDueWhileAnotherRuns() = testScope.runTest {
        val neverAnswers = CompletableDeferred<FSTimeBasisSample>()
        var answered = false
        val hangingAfterTheFirst = recordingSource { uptimeSource ->
            if (answered) {
                neverAnswers.await()
            }
            answered = true
            FSTimeBasisSample(randomInstant(), uptimeSource.uptime(), randomDuration(max = 500.milliseconds))
        }
        clock(hangingAfterTheFirst)

        advanceTimeBy(testResync.interval * 3)
        runCurrent()

        assertEquals(listOf(Duration.ZERO, testResync.interval), sampledAt)
    }

    @Test
    fun shouldSyncWithinAMinuteWhenTheUptimeCounterRanAheadOfTheTimers() = testScope.runTest {
        clock(answeringSource, resync = FSTimeBasisResync(interval = 1.hours))
        runCurrent()

        testUptimeSource.ranAhead = 1.hours // the device slept through the moment the sync was due
        advanceTimeBy(MAX_RESYNC_WAIT_STEP)
        runCurrent()

        assertEquals(listOf(Duration.ZERO, MAX_RESYNC_WAIT_STEP), sampledAt)
    }

    @Test
    fun shouldWaitTheRestOfTheIntervalWhenTheBasisWasRestoredOnTheSameUptime() = testScope.runTest {
        val age = Random.nextLong(1L, testResync.interval.inWholeSeconds).seconds
        val restorable = FSTimeBasis.test(uptimeAtSync = testUptimeSource.uptime() - age)
        testStorage.stored = encodePersistedBasis(restorable, testBootIdentifier)
        clock(answeringSource, persistence = persistence(FSTimeBasisPersistenceTrust.SameBootOnly))

        advanceTimeBy(testResync.interval)
        runCurrent()

        assertEquals(listOf(testResync.interval - age), sampledAt)
    }

    @Test
    fun shouldSyncAtOnceWhenTheBasisWasRestoredThroughTheWallClock() = testScope.runTest {
        val fromAnotherBoot = FSTimeBasis.test(systemTimeAtSync = testSystemClock.now - randomDuration(max = 1.hours))
        testStorage.stored = encodePersistedBasis(fromAnotherBoot, randomId())
        val clock = clock(answeringSource, persistence = persistence(FSTimeBasisPersistenceTrust.WallClockAllowed))
        val restoredOrigin = clock.basis.value?.origin

        runCurrent()

        val expected: Pair<FSTimeBasisOrigin?, List<Duration>> =
            FSTimeBasisOrigin.RestoredThroughWallClock to listOf(Duration.ZERO)
        assertEquals(expected, restoredOrigin to sampledAt.toList())
    }

    @Test
    fun shouldStartTheIntervalAgainWhenAnotherInstanceWritesABasis() = testScope.runTest {
        clock(answeringSource, persistence = persistence(FSTimeBasisPersistenceTrust.SameBootOnly))
        val writtenAfter = Random.nextLong(1L, testResync.interval.inWholeSeconds).seconds
        runCurrent()

        advanceTimeBy(writtenAfter)
        val written = FSTimeBasis.test(uptimeAtSync = testUptimeSource.uptime())
        testStorage.otherInstanceWrites.emit(encodePersistedBasis(written, testBootIdentifier))
        advanceTimeBy(testResync.interval)
        runCurrent()

        assertEquals(listOf(Duration.ZERO, writtenAfter + testResync.interval), sampledAt)
    }

    @Test
    fun shouldStopRetryingWhenAnotherInstanceWritesABasisAfterAFailure() = testScope.runTest {
        clock(failingSource, persistence = persistence(FSTimeBasisPersistenceTrust.SameBootOnly))
        runCurrent()

        val written = FSTimeBasis.test(uptimeAtSync = testUptimeSource.uptime())
        testStorage.otherInstanceWrites.emit(encodePersistedBasis(written, testBootIdentifier))
        advanceTimeBy(testResync.interval)
        runCurrent()

        assertEquals(listOf(Duration.ZERO, testResync.interval), sampledAt)
    }

    @Test
    fun shouldStopSyncingByItselfWhenDisposed() = testScope.runTest {
        val clock = clock(answeringSource)
        runCurrent()

        clock.dispose()
        advanceTimeBy(testResync.interval * 2)
        runCurrent()

        assertEquals(listOf(Duration.ZERO), sampledAt)
    }
}
