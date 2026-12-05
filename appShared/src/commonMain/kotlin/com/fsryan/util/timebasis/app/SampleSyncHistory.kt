package com.fsryan.util.timebasis.app

import com.fsryan.util.timebasis.FSTimeBasis
import com.fsryan.util.timebasis.FSTimeBasisOrigin
import com.fsryan.util.timebasis.FSTimeBasisResync
import com.fsryan.util.timebasis.FSTimeBasisSyncStatus
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** How many entries the sync history keeps, newest first. */
internal const val SAMPLE_SYNC_HISTORY_SIZE = 50

/** Who started what a [SampleSyncEvent] records. */
internal enum class SampleSyncTrigger(val label: String) {
    SyncPressed("Sync pressed"),
    ByItself("by itself"),
    Store("from the store"),
}

/**
 * One thing the clock did that the screen lists: a new basis, or a failed sync.
 *
 * @property atUptime the uptime reading when the screen saw it
 * @property trigger who started it
 * @property outcome what came of it, in words
 */
internal data class SampleSyncEvent(val atUptime: Duration, val trigger: SampleSyncTrigger, val outcome: String)

/** The event for a new [basis], seen at [atUptime], after Sync was pressed if [syncPressed]. */
internal fun sampleSyncEvent(basis: FSTimeBasis, atUptime: Duration, syncPressed: Boolean): SampleSyncEvent {
    return when {
        basis.origin != FSTimeBasisOrigin.Synced -> {
            SampleSyncEvent(atUptime, SampleSyncTrigger.Store, "${basis.origin.name}, synced from ${basis.sourceId}")
        }
        else -> SampleSyncEvent(
            atUptime = atUptime,
            trigger = if (syncPressed) SampleSyncTrigger.SyncPressed else SampleSyncTrigger.ByItself,
            outcome = "Synced from ${basis.sourceId}, error bound ${basis.errorBound}",
        )
    }
}

/** The event for a [failed] sync, seen at [atUptime], after Sync was pressed if [syncPressed]. */
internal fun sampleSyncEvent(
    failed: FSTimeBasisSyncStatus.Failed,
    atUptime: Duration,
    syncPressed: Boolean,
): SampleSyncEvent {
    return SampleSyncEvent(
        atUptime = atUptime,
        trigger = if (syncPressed) SampleSyncTrigger.SyncPressed else SampleSyncTrigger.ByItself,
        outcome = "Failed: " + failed.failures.joinToString { "${it.sourceId} ${it.reason}" },
    )
}

/**
 * Says when a clock with [resync] syncs next, at the uptime reading [uptime], given its [basis] and [syncStatus]. The
 * clock checks at least once a minute, so a sync that is due starts within about a minute.
 */
internal fun sampleNextSync(
    resync: FSTimeBasisResync,
    basis: FSTimeBasis?,
    syncStatus: FSTimeBasisSyncStatus,
    uptime: Duration,
): String {
    return when {
        syncStatus == FSTimeBasisSyncStatus.InProgress -> "now, in progress"
        syncStatus is FSTimeBasisSyncStatus.Failed -> {
            "retrying, ${resync.firstRetryDelay} after the first failure, doubling up to ${resync.maxRetryDelay}"
        }
        basis == null || basis.origin == FSTimeBasisOrigin.RestoredThroughWallClock -> "due now"
        else -> {
            val remaining = basis.uptimeAtSync + resync.interval - uptime
            if (remaining.isPositive()) "in ${remaining.inWholeSeconds.seconds}" else "due now"
        }
    }
}
