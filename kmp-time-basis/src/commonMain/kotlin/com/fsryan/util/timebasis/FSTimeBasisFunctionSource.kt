package com.fsryan.util.timebasis

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Creates an [FSTimeBasisSource] backed by a function that returns the time.
 *
 * For each sample the source reads the uptime, calls [fetch], reads the uptime again, and treats the returned time as
 * the time at the midpoint of the two readings. Half the elapsed time is the sample's error bound. It takes [samples]
 * samples and keeps the one with the shortest elapsed time. When a call fails after another succeeded, the samples
 * taken so far are used.
 *
 * [fetch] should do one request and nothing else: a retry, a token refresh or any other work inside it widens the error
 * bound. The source is only as fine as the time [fetch] returns: a time read from a value without fractional seconds
 * has whole-second resolution, and the library cannot tell a truncated value from one that is exactly on the second.
 *
 * @param id the name of this source, copied to [FSTimeBasis.sourceId]
 * @param type what kind of source [fetch] is; pass [FSTimeBasisSourceType.Http] when it makes an HTTP request
 * @param samples how many times [fetch] is called per sync; a value below 1 is treated as 1
 * @param timeout how long one call to [fetch] may take before the sample fails with
 * [FSTimeBasisSyncFailureReason.Timeout]
 * @param fetch returns the current time. An exception it throws fails the sample: an [FSTimeBasisSourceException] with
 * its own reason, any other with [FSTimeBasisSyncFailureReason.Unknown]. When it reads the time from text it cannot
 * parse, it should throw an [FSTimeBasisSourceException] with [FSTimeBasisSyncFailureReason.InvalidResponse].
 * @return the source; its [FSTimeBasisSource.sample] throws [FSTimeBasisSourceException] when no call to [fetch]
 * returns a time
 */
fun FSTimeBasisSource.Companion.function(
    id: String,
    type: FSTimeBasisSourceType = FSTimeBasisSourceType.Function,
    samples: Int = 3,
    timeout: Duration = 10.seconds,
    fetch: suspend () -> Instant,
): FSTimeBasisSource {
    return FSTimeBasisFunctionSourceImpl(
        id = id,
        type = type,
        samples = samples.coerceAtLeast(1),
        timeout = timeout,
        fetch = fetch,
    )
}

private class FSTimeBasisFunctionSourceImpl(
    override val id: String,
    override val type: FSTimeBasisSourceType,
    private val samples: Int,
    private val timeout: Duration,
    private val fetch: suspend () -> Instant,
): FSTimeBasisSource {
    override suspend fun sample(uptimeSource: FSTimeBasisUptimeSource): FSTimeBasisSample {
        var best = sampleOnce(uptimeSource)
        repeat(samples - 1) {
            val next = sampleOnceOrNull(uptimeSource) ?: return best
            best = if (next.errorBound < best.errorBound) next else best
        }
        return best
    }

    private suspend fun sampleOnceOrNull(uptimeSource: FSTimeBasisUptimeSource): FSTimeBasisSample? {
        return try {
            sampleOnce(uptimeSource)
        } catch (e: CancellationException) {
            throw e
        } catch (_: FSTimeBasisSourceException) {
            null
        }
    }

    private suspend fun sampleOnce(uptimeSource: FSTimeBasisUptimeSource): FSTimeBasisSample {
        val uptimeBefore = uptimeSource.uptime()
        val time = fetchWithinTimeout()
        val uptimeAfter = uptimeSource.uptime()
        val halfElapsed = (uptimeAfter - uptimeBefore).coerceAtLeast(Duration.ZERO) / 2
        return FSTimeBasisSample(time = time, uptime = uptimeBefore + halfElapsed, errorBound = halfElapsed)
    }

    private suspend fun fetchWithinTimeout(): Instant {
        val fetched = try {
            withTimeoutOrNull(timeout) { fetch() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: FSTimeBasisSourceException) {
            throw e
        } catch (e: Throwable) {
            val message = "Source '$id' failed: ${e.message}"
            throw FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.Unknown, message, e)
        }
        if (fetched == null) {
            throw FSTimeBasisSourceException(
                FSTimeBasisSyncFailureReason.Timeout,
                "Source '$id' timed out after $timeout",
            )
        }
        return fetched
    }
}
