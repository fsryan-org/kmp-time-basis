package com.fsryan.util.timebasis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class FSTimeBasisPersistedBasisTest {

    private val testBootIdentifier = randomId()
    private val testBasis = FSTimeBasis.test()

    // How long ago the basis was synced, on both clocks, unless a test moves one of them.
    private val testElapsed = randomDuration(max = 10.days)
    private val uptimeNow = testBasis.uptimeAtSync + testElapsed
    private val systemTimeNow = testBasis.systemTimeAtSync + testElapsed
    private val testStorage = FSFakeTimeBasisStorage()

    private val restoredOnSameUptime = testBasis.copy(origin = FSTimeBasisOrigin.RestoredOnSameUptime)
    private val restoredThroughWallClock = testBasis.copy(
        syncedTime = testBasis.syncedTime + testElapsed,
        uptimeAtSync = uptimeNow,
        systemTimeAtSync = systemTimeNow,
        origin = FSTimeBasisOrigin.RestoredThroughWallClock,
    )

    @Test
    fun shouldDecodeWhatItEncodedWhenThereIsABootIdentifier() {
        val encoded = encodePersistedBasis(testBasis, testBootIdentifier)

        assertEquals(FSTimeBasisPersistedBasis(testBasis, testBootIdentifier), decodePersistedBasis(encoded))
    }

    @Test
    fun shouldDecodeWhatItEncodedWhenThereIsNoBootIdentifier() {
        val encoded = encodePersistedBasis(testBasis, null)

        assertEquals(FSTimeBasisPersistedBasis(testBasis, null), decodePersistedBasis(encoded))
    }

    @Test
    fun shouldDecodeNothingWhenTheFormatVersionIsUnknown() {
        val encoded = encodePersistedBasis(testBasis, testBootIdentifier).replaceFirst("1|", "2|")

        assertNull(decodePersistedBasis(encoded))
    }

    @Test
    fun shouldDecodeNothingWhenANumberIsMalformed() {
        val seconds = testBasis.syncedTime.epochSeconds.toString()
        val encoded = encodePersistedBasis(testBasis, testBootIdentifier).replaceFirst(seconds, "x$seconds")

        assertNull(decodePersistedBasis(encoded))
    }

    @Test
    fun shouldRestoreUnchangedWhenTheBootIdentifierMatches() {
        val persistence = FSTimeBasisPersistence(testStorage, FSTimeBasisPersistenceTrust.SameBootOnly)

        val restored = restoreBasis(
            persisted = FSTimeBasisPersistedBasis(testBasis, testBootIdentifier),
            uptimeNow = uptimeNow,
            // The wall clock is irrelevant when the boot identifier proves the counter.
            systemTimeNow = randomInstant(),
            bootIdentifierNow = testBootIdentifier,
            persistence = persistence,
        )

        assertEquals(restoredOnSameUptime, restored)
    }

    @Test
    fun shouldRestoreNothingWhenTrustIsNone() {
        val persistence = FSTimeBasisPersistence(testStorage, FSTimeBasisPersistenceTrust.None)

        val restored = restoreBasis(
            persisted = FSTimeBasisPersistedBasis(testBasis, testBootIdentifier),
            uptimeNow = uptimeNow,
            systemTimeNow = systemTimeNow,
            bootIdentifierNow = testBootIdentifier,
            persistence = persistence,
        )

        assertNull(restored)
    }

    @Test
    fun shouldRestoreNothingWhenTheBootIdentifierDiffersAndOnlyTheSameBootIsTrusted() {
        val persistence = FSTimeBasisPersistence(testStorage, FSTimeBasisPersistenceTrust.SameBootOnly)

        val restored = restoreBasis(
            persisted = FSTimeBasisPersistedBasis(testBasis, testBootIdentifier),
            uptimeNow = uptimeNow,
            systemTimeNow = systemTimeNow,
            bootIdentifierNow = randomId(),
            persistence = persistence,
        )

        assertNull(restored)
    }

    @Test
    fun shouldReanchorThroughTheWallClockWhenTheBootIdentifierDiffersAndTheWallClockIsAllowed() {
        val persistence = FSTimeBasisPersistence(testStorage, FSTimeBasisPersistenceTrust.WallClockAllowed)

        val restored = restoreBasis(
            persisted = FSTimeBasisPersistedBasis(testBasis, testBootIdentifier),
            uptimeNow = uptimeNow,
            systemTimeNow = systemTimeNow,
            bootIdentifierNow = randomId(),
            persistence = persistence,
        )

        assertEquals(restoredThroughWallClock, restored)
    }

    @Test
    fun shouldRestoreNothingWhenThereIsNoBootIdentifierAndNoConsistencyTolerance() {
        val persistence = FSTimeBasisPersistence(testStorage, FSTimeBasisPersistenceTrust.SameBootOnly)

        val restored = restoreBasis(
            persisted = FSTimeBasisPersistedBasis(testBasis, null),
            uptimeNow = uptimeNow,
            systemTimeNow = systemTimeNow,
            bootIdentifierNow = null,
            persistence = persistence,
        )

        assertNull(restored)
    }

    @Test
    fun shouldRestoreUnchangedWhenUptimeAndWallClockAgreeWithinTheTolerance() {
        val tolerance = randomDuration(max = 5.seconds)
        val persistence = FSTimeBasisPersistence(testStorage, uptimeConsistencyTolerance = tolerance)

        val restored = restoreBasis(
            persisted = FSTimeBasisPersistedBasis(testBasis, null),
            uptimeNow = uptimeNow,
            systemTimeNow = systemTimeNow + tolerance,
            bootIdentifierNow = null,
            persistence = persistence,
        )

        assertEquals(restoredOnSameUptime, restored)
    }

    @Test
    fun shouldRestoreNothingWhenUptimeAndWallClockDisagreeBeyondTheTolerance() {
        val tolerance = randomDuration(max = 5.seconds)
        val persistence = FSTimeBasisPersistence(testStorage, uptimeConsistencyTolerance = tolerance)

        val restored = restoreBasis(
            persisted = FSTimeBasisPersistedBasis(testBasis, null),
            uptimeNow = uptimeNow,
            systemTimeNow = systemTimeNow + tolerance + 1.milliseconds,
            bootIdentifierNow = null,
            persistence = persistence,
        )

        assertNull(restored)
    }

    @Test
    fun shouldRestoreNothingWhenTheStoredUptimeIsAheadOfTheRunningCounter() {
        val persistence = FSTimeBasisPersistence(testStorage, FSTimeBasisPersistenceTrust.SameBootOnly)

        val restored = restoreBasis(
            persisted = FSTimeBasisPersistedBasis(testBasis, testBootIdentifier),
            uptimeNow = testBasis.uptimeAtSync - 1.milliseconds,
            systemTimeNow = systemTimeNow,
            bootIdentifierNow = testBootIdentifier,
            persistence = persistence,
        )

        assertNull(restored)
    }

    @Test
    fun shouldRestoreNothingOnTheSameUptimeWhenTheBasisIsOlderThanTheMaximumAge() {
        val persistence = FSTimeBasisPersistence(testStorage, maxAge = testElapsed - 1.milliseconds)

        val restored = restoreBasis(
            persisted = FSTimeBasisPersistedBasis(testBasis, testBootIdentifier),
            uptimeNow = uptimeNow,
            systemTimeNow = systemTimeNow,
            bootIdentifierNow = testBootIdentifier,
            persistence = persistence,
        )

        assertNull(restored)
    }

    @Test
    fun shouldRestoreNothingThroughTheWallClockWhenTheBasisIsOlderThanTheMaximumAge() {
        val maxAge = testElapsed - 1.milliseconds
        val persistence = FSTimeBasisPersistence(testStorage, FSTimeBasisPersistenceTrust.WallClockAllowed, maxAge)

        val restored = restoreBasis(
            persisted = FSTimeBasisPersistedBasis(testBasis, testBootIdentifier),
            uptimeNow = uptimeNow,
            systemTimeNow = systemTimeNow,
            bootIdentifierNow = randomId(),
            persistence = persistence,
        )

        assertNull(restored)
    }

    @Test
    fun shouldRestoreNothingThroughTheWallClockWhenTheWallClockIsBeforeTheSync() {
        val persistence = FSTimeBasisPersistence(testStorage, FSTimeBasisPersistenceTrust.WallClockAllowed)

        val restored = restoreBasis(
            persisted = FSTimeBasisPersistedBasis(testBasis, testBootIdentifier),
            uptimeNow = uptimeNow,
            systemTimeNow = testBasis.systemTimeAtSync - 1.hours,
            bootIdentifierNow = randomId(),
            persistence = persistence,
        )

        assertNull(restored)
    }

    @Test
    fun shouldTreatANegativeMaximumAgeAsZero() {
        val persistence = FSTimeBasisPersistence(testStorage, maxAge = -randomDuration())

        assertEquals(Duration.ZERO, persistence.maxAge)
    }
}
