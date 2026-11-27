package com.fsryan.util.timebasis

import app.cash.turbine.test
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class FSTimeBasisClockTest {

    private val testUptimeSource = FSFakeTimeBasisUptimeSource()
    private val testSystemClock = FSFakeTimeBasisSystemClock()
    private val testSample = FSTimeBasisSample(
        time = randomInstant(),
        uptime = testUptimeSource.now,
        errorBound = randomDuration(max = 500.milliseconds),
    )
    private val answeringSource = FSFakeTimeBasisSource { testSample }
    private val testFailure = FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.entries.random(), randomId())
    private val failingSource = FSFakeTimeBasisSource { throw testFailure }

    private fun clock(sources: List<FSTimeBasisSource>, scope: CoroutineScope): FSTimeBasisClock {
        return FSTimeBasisClockImpl(sources, testUptimeSource, testSystemClock, persistence = null, scope = scope)
    }

    private fun expectedBasisFrom(source: FSTimeBasisSource): FSTimeBasis {
        return FSTimeBasis.test(
            syncedTime = testSample.time,
            uptimeAtSync = testSample.uptime,
            systemTimeAtSync = testSystemClock.now,
            sourceId = source.id,
            sourceType = source.type,
            errorBound = testSample.errorBound,
        )
    }

    @Test
    fun shouldHoldNoBasisWhenNoSyncHasOccurred() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)

        assertNull(clock.basis.value)
    }

    @Test
    fun shouldThrowWhenNowIsReadBeforeTheFirstSync() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)

        assertFailsWith<FSTimeBasisNotSyncedException> { clock.now() }
    }

    @Test
    fun shouldThrowWhenAnUptimeReadingIsConvertedBeforeTheFirstSync() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)

        assertFailsWith<FSTimeBasisNotSyncedException> { clock.timeAtUptime(randomUptime()) }
    }

    @Test
    fun shouldThrowWhenASystemTimeIsConvertedBeforeTheFirstSync() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)

        assertFailsWith<FSTimeBasisNotSyncedException> { clock.timeAtSystemTime(randomInstant()) }
    }

    @Test
    fun shouldEmitTheBasisWhenASyncSucceeds() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)

        clock.basis.test {
            skipItems(1) // null: never synced
            clock.sync()
            assertEquals(expectedBasisFrom(answeringSource), awaitItem())
        }
    }

    @Test
    fun shouldAnchorTheBasisAtTheUptimeReadAfterTheSourceAnswered() = runTest {
        val sourceTook = randomDuration(max = 1.hours)
        val slowSource = FSFakeTimeBasisSource { uptimeSource ->
            testUptimeSource.now += sourceTook
            FSTimeBasisSample(testSample.time, uptimeSource.uptime() - sourceTook, testSample.errorBound)
        }
        val clock = clock(listOf(slowSource), backgroundScope)
        val expected: FSTimeBasis = FSTimeBasis.test(
            syncedTime = testSample.time + sourceTook,
            uptimeAtSync = testSample.uptime + sourceTook,
            systemTimeAtSync = testSystemClock.now,
            sourceId = slowSource.id,
            sourceType = slowSource.type,
            errorBound = testSample.errorBound,
        )

        clock.basis.test {
            skipItems(1) // null: never synced
            clock.sync()
            assertEquals(expected, awaitItem())
        }
    }

    @Test
    fun shouldEmitANewBasisForEverySync() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)
        val betweenSyncs = randomDuration(max = 1.hours)

        clock.basis.test {
            skipItems(1) // null: never synced
            clock.sync()
            val first = assertNotNull(awaitItem())
            testUptimeSource.now += betweenSyncs
            clock.sync()
            assertEquals(first.uptimeAtSync + betweenSyncs, awaitItem()?.uptimeAtSync)
        }
    }

    @Test
    fun shouldProjectNowOnUptimeWhenTheSystemClockChanges() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)
        clock.sync()
        runCurrent()
        val uptimeElapsed = randomDuration()

        testUptimeSource.now += uptimeElapsed
        testSystemClock.now = randomInstant()

        assertEquals(testSample.time + uptimeElapsed, clock.now())
    }

    @Test
    fun shouldConvertAnUptimeReadingTakenBeforeTheSync() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)
        clock.sync()
        runCurrent()
        val beforeSync = randomDuration()

        assertEquals(testSample.time - beforeSync, clock.timeAtUptime(testSample.uptime - beforeSync))
    }

    @Test
    fun shouldConvertASystemTimeByTheOffsetAtTheSync() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)
        clock.sync()
        runCurrent()
        val beforeSync = randomDuration()

        assertEquals(testSample.time - beforeSync, clock.timeAtSystemTime(testSystemClock.now - beforeSync))
    }

    @Test
    fun shouldUseTheNextSourceWhenTheFirstFails() = runTest {
        val sources = listOf(failingSource, answeringSource)
        val clock = clock(sources, backgroundScope)

        clock.basis.test {
            skipItems(1) // null: never synced
            clock.sync()
            assertEquals(expectedBasisFrom(answeringSource), awaitItem())
        }
    }

    @Test
    fun shouldNotAskLaterSourcesWhenAnEarlierOneAnswers() = runTest {
        val sources = listOf(answeringSource, failingSource)
        val clock = clock(sources, backgroundScope)

        clock.sync()
        runCurrent()

        assertEquals(0, failingSource.sampleCount)
    }

    @Test
    fun shouldReportTheFailureOfEverySourceWhenAllFail() = runTest {
        val unexpected = IllegalStateException(randomId())
        val crashingSource = FSFakeTimeBasisSource { throw unexpected }
        val sources = listOf(failingSource, crashingSource)
        val clock = clock(sources, backgroundScope)
        val expected = listOf<FSTimeBasisSyncFailure>(
            FSTimeBasisSyncFailureData(
                sourceId = failingSource.id,
                sourceType = failingSource.type,
                reason = testFailure.reason,
                message = testFailure.message,
                cause = testFailure,
            ),
            FSTimeBasisSyncFailureData(
                sourceId = crashingSource.id,
                sourceType = crashingSource.type,
                reason = FSTimeBasisSyncFailureReason.Unknown,
                message = unexpected.message,
                cause = unexpected,
            ),
        )

        clock.syncStatus.test {
            skipItems(1) // Idle: nothing has run
            clock.sync()
            skipItems(1) // InProgress
            assertEquals(expected, assertIs<FSTimeBasisSyncStatus.Failed>(awaitItem()).failures)
        }
    }

    @Test
    fun shouldKeepTheBasisWhenALaterSyncFails() = runTest {
        var fail = false
        val source = FSFakeTimeBasisSource { if (fail) throw testFailure else testSample }
        val clock = clock(listOf(source), backgroundScope)
        clock.sync()
        runCurrent()

        fail = true
        clock.sync()
        runCurrent()

        assertEquals(expectedBasisFrom(source), clock.basis.value)
    }

    @Test
    fun shouldReportInProgressThenIdleWhenASyncSucceeds() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)

        clock.syncStatus.test {
            skipItems(1) // Idle: nothing has run
            clock.sync()
            val expected = listOf(FSTimeBasisSyncStatus.InProgress, FSTimeBasisSyncStatus.Idle)
            assertEquals(expected, listOf(awaitItem(), awaitItem()))
        }
    }

    @Test
    fun shouldNotStartASecondSyncWhenOneIsInFlight() = runTest {
        val release = CompletableDeferred<Unit>()
        val waitingSource = FSFakeTimeBasisSource {
            release.await()
            testSample
        }
        val clock = clock(listOf(waitingSource), backgroundScope)

        clock.sync()
        runCurrent()
        clock.sync()
        release.complete(Unit)
        runCurrent()

        assertEquals(1, waitingSource.sampleCount)
    }

    @Test
    fun shouldReturnToIdleWhenDisposedDuringASync() = runTest {
        val waitingSource = FSFakeTimeBasisSource { CompletableDeferred<FSTimeBasisSample>().await() }
        val clock = clock(listOf(waitingSource), backgroundScope)
        clock.sync()
        runCurrent()

        clock.dispose()
        runCurrent()

        assertEquals(FSTimeBasisSyncStatus.Idle, clock.syncStatus.value)
    }

    @Test
    fun shouldNotSyncWhenDisposed() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)

        clock.dispose()
        clock.sync()
        runCurrent()

        assertEquals(0, answeringSource.sampleCount)
    }

    @Test
    fun shouldKeepReportingTimeWhenDisposed() = runTest {
        val clock = clock(listOf(answeringSource), backgroundScope)
        clock.sync()
        runCurrent()

        clock.dispose()

        assertEquals(testSample.time, clock.now())
    }

    @Test
    fun shouldRejectAnEmptyListOfSources() {
        assertFailsWith<IllegalArgumentException> { FSTimeBasisClock(emptyList()) }
    }

    @Test
    fun shouldRejectTwoSourcesWithTheSameId() {
        val twin = FSFakeTimeBasisSource(id = answeringSource.id) { testSample }

        assertFailsWith<IllegalArgumentException> { FSTimeBasisClock(listOf(answeringSource, twin)) }
    }

    @Test
    fun shouldNotSeeLaterChangesToTheListOfSources() = runTest {
        val sources = mutableListOf<FSTimeBasisSource>(answeringSource)
        val clock = clock(sources, backgroundScope)

        sources[0] = failingSource
        clock.sync()
        runCurrent()

        assertEquals(expectedBasisFrom(answeringSource), clock.basis.value)
    }
}
