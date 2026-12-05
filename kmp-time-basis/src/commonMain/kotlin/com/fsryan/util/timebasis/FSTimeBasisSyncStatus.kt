package com.fsryan.util.timebasis

/**
 * What an [FSTimeBasisClock] is doing about synchronizing, as reported by [FSTimeBasisClock.syncStatus].
 *
 * Exactly one of [Idle], [InProgress] and [Failed]. A successful sync is not a status: it shows as a new value of
 * [FSTimeBasisClock.basis], after which the status is [Idle] again.
 */
sealed interface FSTimeBasisSyncStatus {
    /** No sync is running, and the last one, if there was one, did not fail. */
    data object Idle: FSTimeBasisSyncStatus

    /** A sync is running. A call to [FSTimeBasisClock.sync] made now does nothing. */
    data object InProgress: FSTimeBasisSyncStatus

    /**
     * The last sync ended without any source producing a time. The basis the clock had before, if any, is unchanged.
     * The status stays [Failed] until the next sync starts: a call to [FSTimeBasisClock.sync] or, for a clock with
     * an [FSTimeBasisResync], a retry.
     */
    class Failed internal constructor(failures: List<FSTimeBasisSyncFailure>): FSTimeBasisSyncStatus {
        /** The failure of each source, in the order the sources were tried. */
        val failures: List<FSTimeBasisSyncFailure> = failures.toList()

        /** Compares by [failures]. */
        override fun equals(other: Any?): Boolean = other is Failed && other.failures == failures

        /** Hashes [failures]. */
        override fun hashCode(): Int = failures.hashCode()

        /** Returns a description that lists [failures]. */
        override fun toString(): String = "Failed(failures=$failures)"
    }
}

/**
 * The failure of one [FSTimeBasisSource] during a sync.
 *
 * Instances are found in [FSTimeBasisSyncStatus.Failed.failures]; the library creates them.
 */
interface FSTimeBasisSyncFailure {
    /** The [FSTimeBasisSource.id] of the source that failed. */
    val sourceId: String

    /** The [FSTimeBasisSource.type] of the source that failed. */
    val sourceType: FSTimeBasisSourceType

    /** The category of the failure. */
    val reason: FSTimeBasisSyncFailureReason

    /** A description of the failure for logs, or `null` when the source's exception had no message. */
    val message: String?

    /** The exception the source threw. */
    val cause: Throwable
}

internal data class FSTimeBasisSyncFailureData(
    override val sourceId: String,
    override val sourceType: FSTimeBasisSourceType,
    override val reason: FSTimeBasisSyncFailureReason,
    override val message: String?,
    override val cause: Throwable,
): FSTimeBasisSyncFailure
