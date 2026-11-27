package com.fsryan.util.timebasis

import app.cash.turbine.test
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class FSTimeBasisClockPersistenceTest {

    private val testBootIdentifier = randomId()
    private val testUptimeSource = FSFakeTimeBasisUptimeSource()
    private val testSystemClock = FSFakeTimeBasisSystemClock()
    private val testStorage = FSFakeTimeBasisStorage()
    private val testBootIdentifierSource = FSFakeTimeBasisBootIdentifierSource(testBootIdentifier)
    private val testPersistence = FSTimeBasisPersistence(
        storage = testStorage,
        trust = FSTimeBasisPersistenceTrust.SameBootOnly,
        bootIdentifierSource = testBootIdentifierSource,
    )
    private val testSample = FSTimeBasisSample(
        time = randomInstant(),
        uptime = testUptimeSource.now,
        errorBound = randomDuration(max = 500.milliseconds),
    )
    private val answeringSource = FSFakeTimeBasisSource { testSample }

    // A basis persisted earlier in this boot: its uptime reading is before the current one.
    private val earlierBasis = FSTimeBasis.test(uptimeAtSync = testUptimeSource.now - randomDuration(max = 1.hours))

    private fun clock(persistence: FSTimeBasisPersistence?, scope: CoroutineScope): FSTimeBasisClock {
        return FSTimeBasisClockImpl(listOf(answeringSource), testUptimeSource, testSystemClock, persistence, scope)
    }

    @Test
    fun shouldWriteTheBasisWithTheBootIdentifierWhenASyncSucceeds() = runTest {
        val clock = clock(testPersistence, backgroundScope)

        clock.sync()
        runCurrent()

        val synced = requireNotNull(clock.basis.value) { "the sync did not produce a basis" }
        assertEquals(encodePersistedBasis(synced, testBootIdentifier), testStorage.stored)
    }

    @Test
    fun shouldRestoreThePersistedBasisBeforeTheFactoryReturnsWhenTheBootIdentifierMatches() = runTest {
        testStorage.stored = encodePersistedBasis(earlierBasis, testBootIdentifier)

        val clock = clock(testPersistence, backgroundScope)

        assertEquals(earlierBasis.copy(origin = FSTimeBasisOrigin.RestoredOnSameUptime), clock.basis.value)
    }

    @Test
    fun shouldNotRestoreWhenTheDeviceRebooted() = runTest {
        testStorage.stored = encodePersistedBasis(earlierBasis, randomId())

        val clock = clock(testPersistence, backgroundScope)

        assertNull(clock.basis.value)
    }

    @Test
    fun shouldNotRestoreWhenTrustIsNone() = runTest {
        testStorage.stored = encodePersistedBasis(earlierBasis, testBootIdentifier)
        val persistence = FSTimeBasisPersistence(
            storage = testStorage,
            trust = FSTimeBasisPersistenceTrust.None,
            bootIdentifierSource = testBootIdentifierSource,
        )

        val clock = clock(persistence, backgroundScope)

        assertNull(clock.basis.value)
    }

    @Test
    fun shouldNotRestoreWhenWhatIsStoredIsNotABasis() = runTest {
        testStorage.stored = randomId()

        val clock = clock(testPersistence, backgroundScope)

        assertNull(clock.basis.value)
    }

    @Test
    fun shouldReplaceARestoredBasisWhenASyncSucceeds() = runTest {
        testStorage.stored = encodePersistedBasis(earlierBasis, testBootIdentifier)
        val clock = clock(testPersistence, backgroundScope)

        clock.basis.test {
            skipItems(1) // the restored basis
            clock.sync()
            assertEquals(FSTimeBasisOrigin.Synced, awaitItem()?.origin)
        }
    }

    @Test
    fun shouldAdoptABasisAnotherInstanceWrote() = runTest {
        val clock = clock(testPersistence, backgroundScope)

        clock.basis.test {
            skipItems(1) // null: never synced
            testStorage.otherInstanceWrites.emit(encodePersistedBasis(earlierBasis, testBootIdentifier))
            assertEquals(earlierBasis.copy(origin = FSTimeBasisOrigin.RestoredOnSameUptime), awaitItem())
        }
    }

    @Test
    fun shouldKeepItsOwnLaterSyncWhenAnotherInstanceWroteAnEarlierOne() = runTest {
        val clock = clock(testPersistence, backgroundScope)
        clock.sync()
        runCurrent()
        val synced = clock.basis.value

        testStorage.otherInstanceWrites.emit(encodePersistedBasis(earlierBasis, testBootIdentifier))
        runCurrent()

        assertEquals(synced, clock.basis.value)
    }

    @Test
    fun shouldStopListeningToTheStoreWhenDisposed() = runTest {
        val clock = clock(testPersistence, backgroundScope)

        clock.dispose()
        runCurrent()

        assertEquals(0, testStorage.otherInstanceWrites.subscriptionCount.value)
    }

    @Test
    fun shouldStillSyncWhenTheStoreThrows() = runTest {
        val throwingStorage = object: FSTimeBasisStorage {
            override suspend fun read(): String? = error("storage is blocked")
            override suspend fun write(value: String) = error("storage is blocked")
            override suspend fun clear() = error("storage is blocked")
            override val updates: Flow<String>
                get() = error("storage is blocked")
        }
        val clock = clock(FSTimeBasisPersistence(throwingStorage), backgroundScope)

        clock.basis.test {
            skipItems(1) // null: nothing restored
            clock.sync()
            assertEquals(FSTimeBasisOrigin.Synced, awaitItem()?.origin)
        }
    }
}
