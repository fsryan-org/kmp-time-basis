@file:JvmName("FSTimeBasisUtil")
@file:JvmMultifileClass

package com.fsryan.util.timebasis

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant

/**
 * Reads the uptime counter of the platform in nanoseconds, for callers that cannot use a `Duration`, such as Java. From
 * Java this is `FSTimeBasisUtil.systemUptimeNanoseconds(FSTimeBasisUptimeSource.Companion)`; Kotlin callers use
 * `FSTimeBasisUptimeSource.system().uptime()`.
 *
 * @receiver the companion of [FSTimeBasisUptimeSource], which anchors this function
 * @return the reading in nanoseconds; store it with an event and convert it with [timeAtUptimeNanoseconds]
 */
fun FSTimeBasisUptimeSource.Companion.systemUptimeNanoseconds(): Long = system().uptime().inWholeNanoseconds

/**
 * Converts an uptime reading in nanoseconds to a synchronized time, using the clock's current basis. This is
 * [FSTimeBasisClock.timeAtUptime] for callers that cannot use `kotlin.time.Duration`, such as Java.
 *
 * @receiver the clock whose basis to use
 * @param uptimeNanoseconds a reading
 * [systemUptimeNanoseconds][FSTimeBasisUptimeSource.Companion.systemUptimeNanoseconds] returned during the current boot
 * @return the synchronized time at the moment the reading was taken
 * @throws FSTimeBasisNotSyncedException if the clock has no basis
 */
fun FSTimeBasisClock.timeAtUptimeNanoseconds(uptimeNanoseconds: Long): Instant {
    return timeAtUptime(uptimeNanoseconds.nanoseconds)
}

/**
 * Converts an uptime reading in nanoseconds to a synchronized time. This is [FSTimeBasis.timeAtUptime] for callers that
 * cannot use `kotlin.time.Duration`, such as Java.
 *
 * @receiver the basis to use
 * @param uptimeNanoseconds a reading
 * [systemUptimeNanoseconds][FSTimeBasisUptimeSource.Companion.systemUptimeNanoseconds] returned during the boot of the
 * basis
 * @return the synchronized time at the moment the reading was taken
 */
fun FSTimeBasis.timeAtUptimeNanoseconds(uptimeNanoseconds: Long): Instant {
    return timeAtUptime(uptimeNanoseconds.nanoseconds)
}

/**
 * Returns [FSTimeBasis.uptimeAtSync] in nanoseconds, for callers that cannot use `kotlin.time.Duration`, such as Java.
 *
 * @receiver the basis to read
 * @return the uptime reading at the sync, comparable with
 * [systemUptimeNanoseconds][FSTimeBasisUptimeSource.Companion.systemUptimeNanoseconds]
 */
fun FSTimeBasis.uptimeAtSyncNanoseconds(): Long = uptimeAtSync.inWholeNanoseconds

/**
 * Returns [FSTimeBasis.errorBound] in nanoseconds, for callers that cannot use `kotlin.time.Duration`, such as Java.
 *
 * @receiver the basis to read
 * @return how far the synchronized time of the basis may be from the true time, in either direction
 */
fun FSTimeBasis.errorBoundNanoseconds(): Long = errorBound.inWholeNanoseconds

/**
 * Calls [listener] with the clock's current basis, if there is one, and then with every new basis, until the returned
 * registration is removed. This is [FSTimeBasisClock.basis] for callers that cannot collect a flow, such as Java.
 *
 * Remove the registration when done: disposing the clock does not end it.
 *
 * @receiver the clock to observe
 * @param listener called on a background thread, never on the caller's
 * @return the registration
 */
fun FSTimeBasisClock.addBasisListener(listener: FSTimeBasisListener): FSTimeBasisListenerRegistration {
    return listenTo(basis.filterNotNull(), listener::onBasisChanged)
}

/**
 * Calls [listener] with the clock's current sync status and then with every change of it, until the returned
 * registration is removed. This is [FSTimeBasisClock.syncStatus] for callers that cannot collect a flow, such as Java.
 *
 * Remove the registration when done: disposing the clock does not end it.
 *
 * @receiver the clock to observe
 * @param listener called on a background thread, never on the caller's
 * @return the registration
 */
fun FSTimeBasisClock.addSyncStatusListener(listener: FSTimeBasisSyncStatusListener): FSTimeBasisListenerRegistration {
    return listenTo(syncStatus, listener::onSyncStatusChanged)
}

/** Each registration gets a scope of its own, which its removal cancels, so that nothing outlives it. */
private fun <T> listenTo(flow: Flow<T>, onValue: (T) -> Unit): FSTimeBasisListenerRegistration {
    val scope = CoroutineScope(Dispatchers.Default)
    scope.launch {
        flow.collect { onValue(it) }
    }
    return FSTimeBasisListenerRegistration { scope.cancel() }
}

/** Receives every [FSTimeBasis] of an [FSTimeBasisClock]; see [addBasisListener]. */
fun interface FSTimeBasisListener {
    /**
     * Called when the clock has a new basis: after a sync succeeded, or a persisted basis was restored.
     *
     * @param basis the new basis
     */
    fun onBasisChanged(basis: FSTimeBasis)
}

/** Receives every [FSTimeBasisSyncStatus] of an [FSTimeBasisClock]; see [addSyncStatusListener]. */
fun interface FSTimeBasisSyncStatusListener {
    /**
     * Called when the sync status changed.
     *
     * @param status the new status
     */
    fun onSyncStatusChanged(status: FSTimeBasisSyncStatus)
}

/** A listener's registration; see [addBasisListener] and [addSyncStatusListener]. */
fun interface FSTimeBasisListenerRegistration {
    /** Stops the calls to the listener. Calling it again does nothing. */
    fun remove()
}
