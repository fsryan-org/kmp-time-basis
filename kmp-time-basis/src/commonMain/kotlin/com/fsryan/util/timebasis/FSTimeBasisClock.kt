@file:JvmName("FSTimeBasisClockFactory")

package com.fsryan.util.timebasis

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.jvm.JvmName
import kotlin.jvm.JvmOverloads
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * A clock that synchronizes with a time source and then projects the time forward on the device's uptime, so that
 * changes to the device's date and time settings do not affect the time it reports.
 *
 * Create one with the [FSTimeBasisClock] function and share it for the life of the process. All members are safe to
 * call from any thread. Do not implement this interface outside this library; members may be added in minor releases.
 *
 * Until the clock has an [FSTimeBasis], [now], [timeAtUptime] and [timeAtSystemTime] throw
 * [FSTimeBasisNotSyncedException]. The clock never reports the system time in place of a synchronized time.
 *
 * An application that must timestamp an event before the first sync stores a reading of its [FSTimeBasisUptimeSource]
 * and the system clock time for the event, collects [basis], and converts the stored uptime reading with [timeAtUptime]
 * once a basis is emitted. If the device rebooted in between, so that the stored reading is no longer usable (see
 * [FSTimeBasisBootIdentifierSource]), [timeAtSystemTime] is the fallback.
 *
 * [basis] and [syncStatus] are the only ways to observe the clock; it offers no listeners. Both are [StateFlow]s, so a
 * caller that cannot collect a flow, such as Java, reads the current value with `getValue()`, and to be told of every
 * change converts the flow with the adapter of its choice, such as `asPublisher()` from `kotlinx-coroutines-reactive`
 * or `asFlowable()` from `kotlinx-coroutines-rx3`.
 *
 * It is also a [kotlin.time.Clock], with the difference that [now] can throw.
 */
interface FSTimeBasisClock: Clock {
    /**
     * The current time basis, or `null` when no sync has succeeded and no persisted basis was restored.
     *
     * This is the only place the basis is kept. Every successful sync emits a new value, and that emission is the
     * signal that synchronization has occurred. It is not a flow of the present time: it emits only when the basis
     * changes.
     */
    val basis: StateFlow<FSTimeBasis?>

    /** Whether a sync is running, and why the last one failed if it did. */
    val syncStatus: StateFlow<FSTimeBasisSyncStatus>

    /**
     * Starts a sync and returns at once.
     *
     * The sources are tried in the order they were given, and the first one to produce a time ends the sync. The result
     * arrives through [basis] on success and through [syncStatus] on failure. A call made while a sync is running does
     * nothing, and so does a call made after [dispose].
     *
     * A clock created with an [FSTimeBasisResync] also calls this by itself, and a call made here starts its interval
     * again once it produces a basis.
     */
    fun sync()

    /**
     * Returns the current synchronized time: the synchronized time of the basis plus the uptime elapsed since.
     *
     * @return the current synchronized time
     * @throws FSTimeBasisNotSyncedException if [basis] holds `null`
     */
    override fun now(): Instant

    /**
     * Converts a reading of the clock's [FSTimeBasisUptimeSource] to a synchronized time, using the current basis.
     *
     * Changes to the system clock do not affect the result.
     *
     * @param uptime a reading of the clock's [FSTimeBasisUptimeSource], taken before or after the sync, during the
     * current boot
     * @return the synchronized time at the moment [uptime] was read
     * @throws FSTimeBasisNotSyncedException if [basis] holds `null`
     */
    fun timeAtUptime(uptime: Duration): Instant

    /**
     * Converts a system clock time to a synchronized time, using the current basis. This is a last resort.
     *
     * The result is correct only if the system clock did not change between the moment [systemTime] was read and the
     * sync. If it did, the result is wrong by the size of the change, and the library cannot detect it. Use it only
     * when no uptime reading is usable, such as for an event recorded before the device rebooted; otherwise use
     * [timeAtUptime].
     *
     * @param systemTime a time read from the system clock
     * @return [systemTime] moved by the difference between the synchronized time and the system clock time at the sync
     * @throws FSTimeBasisNotSyncedException if [basis] holds `null`
     */
    fun timeAtSystemTime(systemTime: Instant): Instant

    /**
     * Stops the clock's background work for good: a running sync is canceled, no later sync starts, periodic syncs end,
     * and the clock stops listening to its store.
     *
     * The clock keeps its basis, so [now] and the conversions keep working. Call it only when the clock will not be
     * used to sync again; a clock that lives as long as the process never needs it.
     */
    fun dispose()
}

/**
 * Creates an [FSTimeBasisClock].
 *
 * Without [resync], the clock does not sync by itself: call [FSTimeBasisClock.sync]. With it, the clock keeps itself
 * synced from the moment it is created, as [FSTimeBasisResync] describes, and [FSTimeBasisClock.sync] remains available
 * for a sync now. When [persistence] is given and allows it, a persisted basis is restored before this function
 * returns, provided the store answers without suspending. The clock runs its syncs on a coroutine scope of its own;
 * [FSTimeBasisClock.dispose] ends it.
 *
 * From Java this is `FSTimeBasisClockFactory.create(...)`.
 *
 * @param sources the time sources, in the order they are tried; copied, so later changes to the list have no effect
 * @param persistence where the basis is kept between process restarts and how far a persisted basis is trusted, or
 * `null` to keep nothing
 * @param resync how often the clock syncs by itself and how it retries a failed sync, or `null` for no syncs other
 * than the calls to [FSTimeBasisClock.sync]
 * @param uptimeSource the uptime counter the clock projects time with
 * @param systemClock the system clock, read only to record [FSTimeBasis.systemTimeAtSync] and to restore a persisted
 * basis, never to compute the current synchronized time
 * @return a clock without a basis, or with the restored one
 * @throws IllegalArgumentException if [sources] is empty, or two sources have the same [FSTimeBasisSource.id]
 * @sample com.fsryan.util.timebasis.samples.fsTimeBasisClockSample
 */
@JvmName("create")
@JvmOverloads
fun FSTimeBasisClock(
    sources: List<FSTimeBasisSource>,
    persistence: FSTimeBasisPersistence? = null,
    resync: FSTimeBasisResync? = null,
    uptimeSource: FSTimeBasisUptimeSource = FSTimeBasisUptimeSource.system(),
    systemClock: Clock = Clock.System,
): FSTimeBasisClock {
    return FSTimeBasisClockImpl(
        sources = sources,
        uptimeSource = uptimeSource,
        systemClock = systemClock,
        persistence = persistence,
        resync = resync,
    )
}

/** `internal` rather than `private` only so that this module's tests can construct it with a test scope. */
internal class FSTimeBasisClockImpl internal constructor(
    sources: List<FSTimeBasisSource>,
    private val uptimeSource: FSTimeBasisUptimeSource,
    private val systemClock: Clock,
    persistence: FSTimeBasisPersistence?,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    resync: FSTimeBasisResync? = null,
): FSTimeBasisClock {
    private val sources: List<FSTimeBasisSource> = sources.toList()
    private val store: FSTimeBasisStore? = persistence?.let { FSTimeBasisStore(it, uptimeSource, systemClock) }
    private val mutableBasis = MutableStateFlow<FSTimeBasis?>(null)
    private val mutableSyncStatus = MutableStateFlow<FSTimeBasisSyncStatus>(FSTimeBasisSyncStatus.Idle)

    /**
     * The syncs that failed in a row since the last basis, as their count and the uptime reading when the last one
     * ended, or `null` when the last sync did not fail.
     */
    private val failureStreak = MutableStateFlow<Pair<Int, Duration>?>(null)

    override val basis: StateFlow<FSTimeBasis?> = mutableBasis.asStateFlow()
    override val syncStatus: StateFlow<FSTimeBasisSyncStatus> = mutableSyncStatus.asStateFlow()

    init {
        require(sources.isNotEmpty()) { "An FSTimeBasisClock needs at least one FSTimeBasisSource" }
        val ids = sources.map { it.id }
        require(ids.toSet().size == ids.size) { "Every FSTimeBasisSource of one clock needs its own id, but got $ids" }
        val adopt: (FSTimeBasis) -> Unit = { restored ->
            var replaced = false
            mutableBasis.update { current ->
                replaced = shouldReplace(current, restored)
                if (replaced) restored else current
            }
            // Some instance synced successfully, so the failures before it no longer call for a retry.
            if (replaced) {
                failureStreak.value = null
            }
        }
        if (store != null) {
            // Undispatched, so that a store that answers without suspending is restored before the factory returns.
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                store.restore()?.let(adopt)
                store.restorableUpdates.collect { adopt(it) }
            }
        }
        if (resync != null) {
            scope.launch { keepSynced(resync) }
        }
    }

    override fun sync() {
        do {
            val status = mutableSyncStatus.value
            if (status is FSTimeBasisSyncStatus.InProgress) {
                return
            }
        } while (!mutableSyncStatus.compareAndSet(status, FSTimeBasisSyncStatus.InProgress))

        val job = scope.launch {
            val status = syncWithFirstAnsweringSource()
            failureStreak.update { streak ->
                if (status is FSTimeBasisSyncStatus.Failed) {
                    val failuresBefore = streak?.let { (failures, _) -> failures } ?: 0
                    failuresBefore + 1 to uptimeSource.uptime()
                } else {
                    null
                }
            }
            mutableSyncStatus.value = status
        }
        // A disposed clock never runs, or never finishes, the block above.
        job.invokeOnCompletion { cause ->
            if (cause != null) {
                mutableSyncStatus.compareAndSet(FSTimeBasisSyncStatus.InProgress, FSTimeBasisSyncStatus.Idle)
            }
        }
    }

    override fun now(): Instant = requireBasis().timeAtUptime(uptimeSource.uptime())

    override fun timeAtUptime(uptime: Duration): Instant = requireBasis().timeAtUptime(uptime)

    override fun timeAtSystemTime(systemTime: Instant): Instant = requireBasis().timeAtSystemTime(systemTime)

    override fun dispose() {
        scope.cancel()
    }

    /**
     * Syncs whenever the next sync is due, for as long as the scope lives. Any change of the basis, the status or the
     * failures works out the due time again, so a manual sync, an adopted basis and a running sync are all accounted
     * for.
     */
    private suspend fun keepSynced(resync: FSTimeBasisResync) {
        combine(mutableBasis, mutableSyncStatus, failureStreak, ::Triple).collectLatest { (basis, status, streak) ->
            if (status is FSTimeBasisSyncStatus.InProgress) {
                return@collectLatest
            }
            val due = when {
                streak != null -> {
                    val (failures, lastFailureAtUptime) = streak
                    lastFailureAtUptime + resync.retryDelayAfter(failures)
                }
                basis == null || basis.origin == FSTimeBasisOrigin.RestoredThroughWallClock -> null
                else -> basis.uptimeAtSync + resync.interval
            }
            waitUntilUptime(due)
            sync()
        }
    }

    /**
     * Returns once the uptime counter reaches [due], at once when it is `null`. The wait is re-checked against the
     * counter at least every [MAX_RESYNC_WAIT_STEP], because a timer can stop while a device sleeps while the uptime
     * counter keeps going.
     */
    private suspend fun waitUntilUptime(due: Duration?) {
        if (due == null) {
            return
        }
        while (true) {
            val remaining = due - uptimeSource.uptime()
            if (!remaining.isPositive()) {
                return
            }
            delay(remaining.coerceAtMost(MAX_RESYNC_WAIT_STEP))
        }
    }

    private fun requireBasis(): FSTimeBasis = mutableBasis.value ?: throw FSTimeBasisNotSyncedException()

    private suspend fun syncWithFirstAnsweringSource(): FSTimeBasisSyncStatus {
        val failures = ArrayList<FSTimeBasisSyncFailure>(sources.size)
        for (source in sources) {
            val sample = sampleOrRecordFailure(source, failures) ?: continue
            val synced = basisAnchoredNow(sample, source)
            mutableBasis.value = synced
            store?.save(synced)
            return FSTimeBasisSyncStatus.Idle
        }
        return FSTimeBasisSyncStatus.Failed(failures)
    }

    private suspend fun sampleOrRecordFailure(
        source: FSTimeBasisSource,
        failures: MutableList<FSTimeBasisSyncFailure>,
    ): FSTimeBasisSample? {
        try {
            return source.sample(uptimeSource)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FSTimeBasisSourceException) {
            failures += failureOf(source, e.reason, e)
        } catch (e: Throwable) {
            failures += failureOf(source, FSTimeBasisSyncFailureReason.Unknown, e)
        }
        return null
    }

    private fun failureOf(
        source: FSTimeBasisSource,
        reason: FSTimeBasisSyncFailureReason,
        cause: Throwable,
    ): FSTimeBasisSyncFailure {
        return FSTimeBasisSyncFailureData(
            sourceId = source.id,
            sourceType = source.type,
            reason = reason,
            message = cause.message,
            cause = cause,
        )
    }

    /** Moves [sample] to an uptime reading and a system clock reading taken together, now. */
    private fun basisAnchoredNow(sample: FSTimeBasisSample, source: FSTimeBasisSource): FSTimeBasis {
        val uptimeNow = uptimeSource.uptime()
        val systemTimeNow = systemClock.now()
        return FSTimeBasisData(
            syncedTime = sample.time + (uptimeNow - sample.uptime),
            uptimeAtSync = uptimeNow,
            systemTimeAtSync = systemTimeNow,
            sourceId = source.id,
            sourceType = source.type,
            errorBound = sample.errorBound,
            origin = FSTimeBasisOrigin.Synced,
        )
    }
}

/** The longest a periodic sync waits before it checks the uptime counter again. */
internal val MAX_RESYNC_WAIT_STEP: Duration = 1.minutes
