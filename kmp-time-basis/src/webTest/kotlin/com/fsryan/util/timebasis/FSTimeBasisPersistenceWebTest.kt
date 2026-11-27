package com.fsryan.util.timebasis

import app.cash.turbine.test
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds

/**
 * Runs in a real browser, against its `localStorage`, `BroadcastChannel` and `performance` clock. Two clocks built over
 * the same key stand in for two pages of one origin.
 */
class FSTimeBasisPersistenceWebTest {

    // A key of its own per test, so that tests do not see each other's basis.
    private val testKey = randomId()
    private val testTime = randomInstant()
    private val networkSource = FSFakeTimeBasisSource {
        FSTimeBasisSample(time = testTime, uptime = it.uptime(), errorBound = randomDuration(max = 500.milliseconds))
    }

    /** A clock as one page of the origin would build it. */
    private fun page(scope: CoroutineScope, source: FSTimeBasisSource = networkSource): FSTimeBasisClock {
        val persistence = FSTimeBasisPersistence.system(key = testKey)
        return FSTimeBasisClockImpl(listOf(source), FSTimeBasisUptimeSource.system(), Clock.System, persistence, scope)
    }

    @Test
    fun shouldReadAnUptimeNearTheWallClockWhenThePageJustLoaded() {
        // timeOrigin is the wall clock time at navigation, so the sum tracks the wall clock on a fresh page.
        val uptimeMilliseconds = FSTimeBasisUptimeSource.system().uptime().inWholeMilliseconds
        val difference = uptimeMilliseconds - Clock.System.now().toEpochMilliseconds()

        assertEquals(0.0, difference.toDouble(), absoluteTolerance = 60_000.0)
    }

    @Test
    fun shouldReuseTheBasisOnASecondPageWithoutAskingTheNetwork() = runTest {
        val firstPage = page(backgroundScope)
        firstPage.basis.test {
            skipItems(1) // null: never synced
            firstPage.sync()
            awaitItem()
        }

        val secondPage = page(backgroundScope)

        val restored = secondPage.basis.value
        assertEquals(
            expected = listOf(firstPage.basis.value?.syncedTime, FSTimeBasisOrigin.RestoredOnSameUptime, 1),
            actual = listOf(restored?.syncedTime, restored?.origin, networkSource.sampleCount),
        )
    }

    @Test
    fun shouldDiscardTheStoredBasisWhenTheWallClockChanged() = runTest {
        val firstPage = page(backgroundScope)
        firstPage.basis.test {
            skipItems(1) // null: never synced
            firstPage.sync()
            awaitItem()
        }

        // The second page sees a wall clock that the user moved by an hour since the sync.
        val movedClock = FSFakeTimeBasisSystemClock(Clock.System.now() + 1.hours)
        val secondPage = FSTimeBasisClockImpl(
            sources = listOf(networkSource),
            uptimeSource = FSTimeBasisUptimeSource.system(),
            systemClock = movedClock,
            persistence = FSTimeBasisPersistence.system(key = testKey),
            scope = backgroundScope,
        )

        assertNull(secondPage.basis.value)
    }

    @Test
    fun shouldPassANewBasisToAnotherOpenPage() = runTest {
        val listeningPage = page(backgroundScope)
        val otherSource = FSFakeTimeBasisSource { FSTimeBasisSample(testTime, it.uptime(), 1.milliseconds) }
        val syncingPage = page(backgroundScope, otherSource)

        listeningPage.basis.test {
            skipItems(1) // null: never synced
            syncingPage.sync()
            assertEquals(FSTimeBasisOrigin.RestoredOnSameUptime, awaitItem()?.origin)
        }
        assertEquals(0, networkSource.sampleCount)
    }

    @Test
    fun shouldReadBackWhatWasWrittenToLocalStorage() = runTest {
        val storage = FSTimeBasisStorage.system(key = testKey)
        val value = randomId()

        storage.write(value)

        assertEquals(value, storage.read())
    }

    @Test
    fun shouldReadNothingFromLocalStorageAfterClearing() = runTest {
        val storage = FSTimeBasisStorage.system(key = testKey)
        storage.write(randomId())

        storage.clear()

        assertTrue(storage.read() == null)
    }
}
