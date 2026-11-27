package com.fsryan.util.timebasis.http

import com.fsryan.util.timebasis.FSTimeBasisSyncFailureReason
import com.fsryan.util.timebasis.FSTimeBasis
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.FSTimeBasisSourceException
import com.fsryan.util.timebasis.FSTimeBasisSourceType
import com.fsryan.util.timebasis.function
import io.ktor.client.HttpClient
import io.ktor.client.network.sockets.ConnectTimeoutException
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.request
import io.ktor.client.statement.HttpResponse
import kotlinx.coroutines.CancellationException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Creates an [FSTimeBasisSource] that gets the time with an HTTP request, leaving open how the time is requested and
 * where in the response it is.
 *
 * It is the [function][FSTimeBasisSource.Companion.function] source with the function made of [request] and [extract],
 * so it samples the same way: the time [extract] returns is taken to be the time at the midpoint of the request and the
 * response, half the elapsed time is the error bound, and of [samples] samples the one with the shortest elapsed time
 * is kept. The elapsed time includes whatever [extract] does, so [extract] should only read the response.
 *
 * For the route that the Ktor server artifact of this library installs, use the Ktor client artifact instead, which is
 * this source already configured.
 *
 * @param id the name of this source, copied to [FSTimeBasis.sourceId]
 * @param client the client that makes the requests. The source never closes it. It carries whatever the endpoint needs:
 * credentials, default headers, an engine.
 * @param samples how many requests are made per sync; a value below 1 is treated as 1
 * @param timeout how long one request and its [extract] may take before the sample fails with
 * [FSTimeBasisSyncFailureReason.Timeout]
 * @param request builds the request: at least its URL, and its method when that is not `GET`
 * @param extract returns the time from the response. It decides what an unsuccessful status means: the client is used
 * as it is configured, and by default does not fail on one. An exception it throws fails the sample: a
 * [FSTimeBasisSourceException] with its own reason, any other, such as the one `Instant.parse` throws for text that is
 * not a time, with [FSTimeBasisSyncFailureReason.InvalidResponse].
 * @return a source of type [FSTimeBasisSourceType.Http]; its [FSTimeBasisSource.sample] throws
 * [FSTimeBasisSourceException] with [FSTimeBasisSyncFailureReason.Network] when the request fails
 */
fun FSTimeBasisSource.Companion.http(
    id: String,
    client: HttpClient,
    samples: Int = 3,
    timeout: Duration = 10.seconds,
    request: HttpRequestBuilder.() -> Unit,
    extract: suspend (HttpResponse) -> Instant,
): FSTimeBasisSource {
    return function(id = id, type = FSTimeBasisSourceType.Http, samples = samples, timeout = timeout) {
        val response = requestOrFail(id, client, request)
        extractOrFail(id, response, extract)
    }
}

private suspend fun requestOrFail(
    id: String,
    client: HttpClient,
    request: HttpRequestBuilder.() -> Unit,
): HttpResponse {
    try {
        return client.request { request() }
    } catch (e: CancellationException) {
        throw e
    } catch (e: FSTimeBasisSourceException) {
        throw e
    } catch (e: Throwable) {
        throw FSTimeBasisSourceException(
            reasonOfRequestFailure(e),
            "The request of source '$id' failed: ${e.message}",
            e,
        )
    }
}

private fun reasonOfRequestFailure(failure: Throwable): FSTimeBasisSyncFailureReason = when (failure) {
    is HttpRequestTimeoutException,
    is ConnectTimeoutException,
    is SocketTimeoutException -> FSTimeBasisSyncFailureReason.Timeout
    else -> FSTimeBasisSyncFailureReason.Network
}

private suspend fun extractOrFail(
    id: String,
    response: HttpResponse,
    extract: suspend (HttpResponse) -> Instant,
): Instant {
    try {
        return extract(response)
    } catch (e: CancellationException) {
        throw e
    } catch (e: FSTimeBasisSourceException) {
        throw e
    } catch (e: Throwable) {
        val message = "Source '$id' could not extract a time from the response (${response.status}): ${e.message}"
        throw FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.InvalidResponse, message, e)
    }
}
