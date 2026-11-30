package com.fsryan.util.timebasis.android.trustedtime

import android.content.Context
import com.fsryan.util.timebasis.FSTimeBasisSyncFailureReason
import com.fsryan.util.timebasis.FSTimeBasis
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.FSTimeBasisSourceException
import com.fsryan.util.timebasis.FSTimeBasisSourceType
import com.fsryan.util.timebasis.FSTimeBasisSample
import com.fsryan.util.timebasis.FSTimeBasisUptimeSource
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailabilityLight
import com.google.android.gms.tasks.Task
import com.google.android.gms.time.TrustedTime
import com.google.android.gms.time.TrustedTimeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Creates an [FSTimeBasisSource] backed by Google's TrustedTime API, which Google Play services keeps synchronized for
 * all applications on the device, so a sync through it needs no network request of its own.
 *
 * Put it first in the list of sources, followed by an SNTP source and an HTTP source. It fails, so that the next source
 * is tried, when Google Play services is missing, disabled or older than its client library needs, which it finds out
 * without waiting, or has no time signal yet, as shortly after boot without a network.
 *
 * The API reports the time in whole milliseconds.
 *
 * It uses the application context that [FSTimeBasisTrustedTimeAndroidStartupInitializer] captures.
 *
 * @param id the name of this source, copied to [FSTimeBasis.sourceId]
 * @param timeout how long connecting to Google Play services may take before the sample fails with
 * [FSTimeBasisSyncFailureReason.Timeout]
 * @return a source of type [FSTimeBasisSourceType.TrustedTime]; its [FSTimeBasisSource.sample] throws
 * [FSTimeBasisSourceException] with [FSTimeBasisSyncFailureReason.Unavailable] in the cases above
 * @throws IllegalStateException if the application has not registered [FSTimeBasisTrustedTimeAndroidStartupInitializer]
 */
fun FSTimeBasisSource.Companion.trustedTime(
    id: String = "trusted-time",
    timeout: Duration = 10.seconds,
): FSTimeBasisSource {
    val gateway = FSTimeBasisPlayServicesTrustedTimeGateway(requireApplicationContext())
    return FSTimeBasisTrustedTimeSourceImpl(id = id, timeout = timeout, gateway = gateway)
}

/** Connects to the TrustedTime service. Tests replace it; production has one, over Google Play services. */
internal fun interface FSTimeBasisTrustedTimeGateway {
    /**
     * Returns a reader of the service's time; throws, without waiting on Google Play services, when it is missing,
     * disabled or older than the client library needs.
     */
    suspend fun connect(): FSTimeBasisTrustedTimeReader
}

/** Reads the current time from a connected TrustedTime client, without suspending. */
internal fun interface FSTimeBasisTrustedTimeReader {
    /** Returns the current time, or `null` when the service has no time signal. */
    fun read(): FSTimeBasisTrustedTimeReading?
}

/** The service's time in milliseconds since the epoch, and its own estimate of its error, when it gives one. */
internal class FSTimeBasisTrustedTimeReading(val epochMilliseconds: Long, val errorMilliseconds: Long?)

internal class FSTimeBasisTrustedTimeSourceImpl(
    override val id: String,
    private val timeout: Duration,
    private val gateway: FSTimeBasisTrustedTimeGateway,
): FSTimeBasisSource {
    /** The connected client, kept once connecting has succeeded: connecting is the slow part. */
    @Volatile
    private var connectedReader: FSTimeBasisTrustedTimeReader? = null

    override val type: FSTimeBasisSourceType
        get() = FSTimeBasisSourceType.TrustedTime

    override suspend fun sample(uptimeSource: FSTimeBasisUptimeSource): FSTimeBasisSample {
        val reader = connectedReader ?: connect().also { connectedReader = it }
        val uptimeBefore = uptimeSource.uptime()
        val reading = try {
            reader.read()
        } catch (e: Exception) {
            throw unavailable("TrustedTime could not be read: ${e.message}", e)
        }
        val uptimeAfter = uptimeSource.uptime()
        if (reading == null) {
            throw unavailable("TrustedTime has no time signal yet", cause = null)
        }
        val halfElapsed = (uptimeAfter - uptimeBefore).coerceAtLeast(Duration.ZERO) / 2
        return FSTimeBasisSample(
            time = Instant.fromEpochMilliseconds(reading.epochMilliseconds),
            uptime = uptimeBefore + halfElapsed,
            errorBound = halfElapsed + (reading.errorMilliseconds ?: 0L).coerceAtLeast(0L).milliseconds,
        )
    }

    private suspend fun connect(): FSTimeBasisTrustedTimeReader {
        val reader = try {
            withTimeoutOrNull(timeout) { gateway.connect() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw unavailable("Google Play services has no usable TrustedTime API: ${e.message}", e)
        }
        if (reader == null) {
            val message = "Connecting to TrustedTime took longer than $timeout"
            throw FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.Timeout, message)
        }
        return reader
    }

    private fun unavailable(message: String, cause: Throwable?): FSTimeBasisSourceException {
        return FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.Unavailable, message, cause)
    }
}

/**
 * The oldest Google Play services that the TrustedTime client of `play-services-time` 16.0.1 accepts. The client
 * library keeps it private (it logs "Requires 240600000"), so it is copied here: check it when that library is updated.
 */
private const val MINIMUM_PLAY_SERVICES_VERSION = 240_600_000

private class FSTimeBasisPlayServicesTrustedTimeGateway(private val context: Context): FSTimeBasisTrustedTimeGateway {
    override suspend fun connect(): FSTimeBasisTrustedTimeReader {
        // Asking an older Google Play services for a client never completes: Play services waits for the user to
        // update it. So that case is ruled out first, from the installed version alone.
        val availability = GoogleApiAvailabilityLight.getInstance()
        val minimumVersion = maxOf(
            MINIMUM_PLAY_SERVICES_VERSION,
            GoogleApiAvailabilityLight.GOOGLE_PLAY_SERVICES_VERSION_CODE,
        )
        val status = availability.isGooglePlayServicesAvailable(context, minimumVersion)
        check(status == ConnectionResult.SUCCESS) { availability.getErrorString(status) }
        val client = TrustedTime.createClient(context).await()
        return FSTimeBasisTrustedTimeReader { readingOf(client) }
    }

    private fun readingOf(client: TrustedTimeClient): FSTimeBasisTrustedTimeReading? {
        val computed = client.latestTimeSignal?.computeCurrentInstant()
        if (computed != null) {
            return FSTimeBasisTrustedTimeReading(computed.instantMillis, computed.estimatedErrorMillis)
        }
        val epochMilliseconds = client.computeCurrentUnixEpochMillis() ?: return null
        return FSTimeBasisTrustedTimeReading(epochMilliseconds, errorMilliseconds = null)
    }
}

private suspend fun <T> Task<T>.await(): T {
    return suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { continuation.resume(it) }
        addOnFailureListener { continuation.resumeWithException(it) }
        addOnCanceledListener { continuation.cancel() }
    }
}
