package com.fsryan.util.timebasis

import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant

/** A basis as it is stored: with the boot identifier of the boot it was taken in, when the platform has one. */
internal data class FSTimeBasisPersistedBasis(val basis: FSTimeBasisData, val bootIdentifier: String?)

private const val FORMAT_VERSION = "1"
private const val SEPARATOR = '|'
private const val FIELD_COUNT = 10
private const val FIELD_VERSION = 0
private const val FIELD_SYNCED_SECONDS = 1
private const val FIELD_SYNCED_NANOSECONDS = 2
private const val FIELD_UPTIME_NANOSECONDS = 3
private const val FIELD_SYSTEM_SECONDS = 4
private const val FIELD_SYSTEM_NANOSECONDS = 5
private const val FIELD_ERROR_BOUND_NANOSECONDS = 6
private const val FIELD_SOURCE_TYPE = 7
private const val FIELD_BOOT_IDENTIFIER = 8
private const val FIELD_SOURCE_ID = 9
private const val ABSENT = "-"
private const val PRESENT_PREFIX = '+'

/**
 * Encodes [basis] as one line of `|`-separated fields. This is a wire contract with every earlier version of the
 * library that may have written the store: change it only by adding a new [FORMAT_VERSION].
 */
internal fun encodePersistedBasis(basis: FSTimeBasis, bootIdentifier: String?): String {
    val encodedBootIdentifier = if (bootIdentifier == null) ABSENT else PRESENT_PREFIX + escape(bootIdentifier)
    return listOf(
        FORMAT_VERSION,
        basis.syncedTime.epochSeconds.toString(),
        basis.syncedTime.nanosecondsOfSecond.toString(),
        basis.uptimeAtSync.inWholeNanoseconds.toString(),
        basis.systemTimeAtSync.epochSeconds.toString(),
        basis.systemTimeAtSync.nanosecondsOfSecond.toString(),
        basis.errorBound.inWholeNanoseconds.toString(),
        basis.sourceType.name,
        encodedBootIdentifier,
        escape(basis.sourceId),
    ).joinToString(separator = SEPARATOR.toString())
}

/** Decodes what [encodePersistedBasis] wrote, or returns `null` when [encoded] is anything else. */
internal fun decodePersistedBasis(encoded: String): FSTimeBasisPersistedBasis? {
    val fields = encoded.split(SEPARATOR)
    if (fields.size != FIELD_COUNT || fields[FIELD_VERSION] != FORMAT_VERSION) {
        return null
    }
    val syncedTime = instantOrNull(fields[FIELD_SYNCED_SECONDS], fields[FIELD_SYNCED_NANOSECONDS]) ?: return null
    val uptimeAtSync = fields[FIELD_UPTIME_NANOSECONDS].toLongOrNull() ?: return null
    val systemTimeAtSync = instantOrNull(fields[FIELD_SYSTEM_SECONDS], fields[FIELD_SYSTEM_NANOSECONDS]) ?: return null
    val errorBound = fields[FIELD_ERROR_BOUND_NANOSECONDS].toLongOrNull() ?: return null
    val sourceType = FSTimeBasisSourceType.entries.firstOrNull { it.name == fields[FIELD_SOURCE_TYPE] } ?: return null
    val encodedBootIdentifier = fields[FIELD_BOOT_IDENTIFIER]
    val bootIdentifierIsMalformed = encodedBootIdentifier != ABSENT && !encodedBootIdentifier.startsWith(PRESENT_PREFIX)
    if (bootIdentifierIsMalformed || errorBound < 0) {
        return null
    }
    val basis = FSTimeBasisData(
        syncedTime = syncedTime,
        uptimeAtSync = uptimeAtSync.nanoseconds,
        systemTimeAtSync = systemTimeAtSync,
        sourceId = unescape(fields[FIELD_SOURCE_ID]),
        sourceType = sourceType,
        errorBound = errorBound.nanoseconds,
        origin = FSTimeBasisOrigin.Synced,
    )
    val bootIdentifier = if (encodedBootIdentifier == ABSENT) null else unescape(encodedBootIdentifier.substring(1))
    return FSTimeBasisPersistedBasis(basis = basis, bootIdentifier = bootIdentifier)
}

private fun instantOrNull(seconds: String, nanoseconds: String): Instant? {
    val epochSeconds = seconds.toLongOrNull() ?: return null
    val nanosecondAdjustment = nanoseconds.toIntOrNull() ?: return null
    return Instant.fromEpochSeconds(epochSeconds, nanosecondAdjustment)
}

private fun escape(value: String): String = value.replace("%", "%25").replace("|", "%7C")

private fun unescape(value: String): String = value.replace("%7C", "|").replace("%25", "%")

/**
 * Decides whether [persisted] may be restored now, and returns the basis to use: unchanged apart from its origin when
 * its uptime reading is provably on the running counter, re-anchored through the system clock when that is allowed, and
 * `null` when it must be discarded.
 */
internal fun restoreBasis(
    persisted: FSTimeBasisPersistedBasis,
    uptimeNow: Duration,
    systemTimeNow: Instant,
    bootIdentifierNow: String?,
    persistence: FSTimeBasisPersistence,
): FSTimeBasisData? {
    if (persistence.trust == FSTimeBasisPersistenceTrust.None) {
        return null
    }
    val basis = persisted.basis
    val uptimeElapsed = uptimeNow - basis.uptimeAtSync
    val systemTimeElapsed = systemTimeNow - basis.systemTimeAtSync
    val isOnRunningUptimeCounter = isOnRunningUptimeCounter(
        uptimeElapsed = uptimeElapsed,
        systemTimeElapsed = systemTimeElapsed,
        bootIdentifierAtSync = persisted.bootIdentifier,
        bootIdentifierNow = bootIdentifierNow,
        uptimeConsistencyTolerance = persistence.uptimeConsistencyTolerance,
    )
    if (isOnRunningUptimeCounter) {
        val restored = basis.copy(origin = FSTimeBasisOrigin.RestoredOnSameUptime)
        return if (uptimeElapsed > persistence.maxAge) null else restored
    }
    val wallClockAgeIsUsable = !systemTimeElapsed.isNegative() && systemTimeElapsed <= persistence.maxAge
    if (persistence.trust != FSTimeBasisPersistenceTrust.WallClockAllowed || !wallClockAgeIsUsable) {
        return null
    }
    return basis.copy(
        syncedTime = basis.syncedTime + systemTimeElapsed,
        uptimeAtSync = uptimeNow,
        systemTimeAtSync = systemTimeNow,
        origin = FSTimeBasisOrigin.RestoredThroughWallClock,
    )
}

private fun isOnRunningUptimeCounter(
    uptimeElapsed: Duration,
    systemTimeElapsed: Duration,
    bootIdentifierAtSync: String?,
    bootIdentifierNow: String?,
    uptimeConsistencyTolerance: Duration?,
): Boolean {
    if (uptimeElapsed.isNegative()) {
        return false
    }
    if (bootIdentifierAtSync != null || bootIdentifierNow != null) {
        return bootIdentifierAtSync == bootIdentifierNow
    }
    val tolerance = uptimeConsistencyTolerance ?: return false
    return (uptimeElapsed - systemTimeElapsed).absoluteValue <= tolerance
}

/**
 * Whether [candidate], a basis restored from the store, should take the place of [current]. A basis on the running
 * uptime counter beats one restored through the system clock, and among two on the counter the later sync wins.
 */
internal fun shouldReplace(current: FSTimeBasis?, candidate: FSTimeBasis): Boolean {
    if (current == null) {
        return true
    }
    val candidateIsWallClock = candidate.origin == FSTimeBasisOrigin.RestoredThroughWallClock
    val currentIsWallClock = current.origin == FSTimeBasisOrigin.RestoredThroughWallClock
    if (candidateIsWallClock || currentIsWallClock) {
        return currentIsWallClock && !candidateIsWallClock
    }
    return candidate.uptimeAtSync > current.uptimeAtSync
}
