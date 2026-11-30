package com.fsryan.util.timebasis

import app.cash.turbine.test
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

/** Runs in a real browser, against its `performance` clock. */
class FSTimeBasisWebPlatformTest {

    private val testTime = randomInstant()
    private val networkSource = FSFakeTimeBasisSource {
        FSTimeBasisSample(time = testTime, uptime = it.uptime(), errorBound = randomDuration(max = 500.milliseconds))
    }

    @Test
    fun shouldReadAnUptimeThatDoesNotGoBackwards() {
        val first = FSTimeBasisUptimeSource.system().uptime()

        assertTrue(FSTimeBasisUptimeSource.system().uptime() >= first)
    }

    @Test
    fun shouldReadNothingFromTheStoreAfterAWrite() = runTest {
        val storage = FSTimeBasisStorage.system(key = randomId())

        storage.write(randomId())

        assertNull(storage.read())
    }

    @Test
    fun shouldNotRestoreABasisOnTheNextPageWhateverTheTrust() = runTest {
        val key = randomId()
        val trust = FSTimeBasisPersistenceTrust.WallClockAllowed
        val firstPage = FSTimeBasisClockImpl(
            sources = listOf(networkSource),
            uptimeSource = FSTimeBasisUptimeSource.system(),
            systemClock = Clock.System,
            persistence = FSTimeBasisPersistence.system(trust = trust, key = key),
            scope = backgroundScope,
        )
        firstPage.basis.test {
            skipItems(1) // null: never synced
            firstPage.sync()
            assertNotNull(awaitItem(), "the first page must have synced for this test to mean anything")
        }

        val nextPage = FSTimeBasisClockImpl(
            sources = listOf(networkSource),
            uptimeSource = FSTimeBasisUptimeSource.system(),
            systemClock = Clock.System,
            persistence = FSTimeBasisPersistence.system(trust = trust, key = key),
            scope = backgroundScope,
        )

        assertNull(nextPage.basis.value)
    }
}
