package com.fsryan.util.timebasis

import kotlin.time.Duration
import kotlin.time.Instant

/**
 * A synchronized time together with the uptime reading taken at the moment of that sync.
 *
 * Every synchronized time an [FSTimeBasisClock] reports is computed from its current basis. A basis is obtained from
 * [FSTimeBasisClock.basis]; the library creates it, and consumers do not. Values are immutable, and two bases with the
 * same properties are equal.
 */
interface FSTimeBasis {
    /** The synchronized time at the moment of the sync. */
    val syncedTime: Instant

    /** The reading of the clock's [FSTimeBasisUptimeSource] at the moment of the sync. */
    val uptimeAtSync: Duration

    /**
     * The system clock time at the moment of the sync.
     *
     * This is a snapshot of a clock that the user or the network can change at any time. It is kept only for
     * [timeAtSystemTime] and for restoring a persisted basis.
     */
    val systemTimeAtSync: Instant

    /** The [FSTimeBasisSource.id] of the source that produced this basis. */
    val sourceId: String

    /** The [FSTimeBasisSource.type] of the source that produced this basis. */
    val sourceType: FSTimeBasisSourceType

    /**
     * How far [syncedTime] may be from the true time, in either direction, as the source estimated it at the sync. It
     * does not grow to account for drift of the uptime counter since then.
     */
    val errorBound: Duration

    /** Whether this basis came from a sync by this clock, or was restored from persistence. */
    val origin: FSTimeBasisOrigin

    /**
     * Converts a reading of the clock's [FSTimeBasisUptimeSource] to a synchronized time.
     *
     * Changes to the system clock do not affect the result.
     *
     * @param uptime a reading of the same uptime counter as [uptimeAtSync], taken before or after the sync
     * @return the synchronized time at the moment [uptime] was read
     */
    fun timeAtUptime(uptime: Duration): Instant

    /**
     * Converts a system clock time to a synchronized time. This is a last resort.
     *
     * The result is correct only if the system clock did not change between the moment [systemTime] was read and the
     * sync. If it did, the result is wrong by the size of the change, and the library cannot detect it. Use it only
     * when no uptime reading is usable, such as for an event recorded before the device rebooted; otherwise use
     * [timeAtUptime].
     *
     * @param systemTime a time read from the system clock
     * @return [systemTime] moved by the difference between [syncedTime] and [systemTimeAtSync]
     */
    fun timeAtSystemTime(systemTime: Instant): Instant

    /** Anchors extension factories; the library itself adds none. */
    companion object
}

/** Where an [FSTimeBasis] came from. */
enum class FSTimeBasisOrigin {
    /** A sync by this clock produced the basis. */
    Synced,

    /**
     * The basis was produced by an earlier sync, by this process or another, and was restored because its uptime
     * reading is on the running uptime counter. It is as good as when it was taken.
     */
    RestoredOnSameUptime,

    /**
     * The basis was restored from persistence through the system clock, because its uptime reading was no longer
     * usable. It is exactly as reliable as the system clock was when the basis was restored.
     */
    RestoredThroughWallClock,
}

internal data class FSTimeBasisData(
    override val syncedTime: Instant,
    override val uptimeAtSync: Duration,
    override val systemTimeAtSync: Instant,
    override val sourceId: String,
    override val sourceType: FSTimeBasisSourceType,
    override val errorBound: Duration,
    override val origin: FSTimeBasisOrigin,
): FSTimeBasis {
    override fun timeAtUptime(uptime: Duration): Instant = syncedTime + (uptime - uptimeAtSync)

    override fun timeAtSystemTime(systemTime: Instant): Instant = systemTime + (syncedTime - systemTimeAtSync)
}
