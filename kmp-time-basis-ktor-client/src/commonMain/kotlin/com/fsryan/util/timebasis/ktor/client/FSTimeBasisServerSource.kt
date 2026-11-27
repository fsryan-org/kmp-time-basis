package com.fsryan.util.timebasis.ktor.client

import com.fsryan.util.timebasis.FSTimeBasisSyncFailureReason
import com.fsryan.util.timebasis.FSTimeBasis
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.FSTimeBasisSourceException
import com.fsryan.util.timebasis.FSTimeBasisSourceType
import com.fsryan.util.timebasis.http.http
import com.fsryan.util.timebasis.ktor.protocol.FSTimeBasisProtocol
import io.ktor.client.HttpClient
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpMethod
import io.ktor.http.isSuccess
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Creates an [FSTimeBasisSource] for the route that the Ktor server artifact of this library installs.
 *
 * It sends `HEAD` to [url] and reads the time from the response header that [protocol] names. The time is taken to be
 * the time at the midpoint of the round trip, half the round trip is the error bound, and of [samples] requests the one
 * with the shortest round trip is kept.
 *
 * In a browser on another origin than the server, the server must allow the origin and the `HEAD` method, and name the
 * header in `Access-Control-Expose-Headers`; otherwise the header is not readable and the source fails with
 * [FSTimeBasisSyncFailureReason.InvalidResponse].
 *
 * @param id the name of this source, copied to [FSTimeBasis.sourceId]
 * @param client the client that makes the requests. The source never closes it. When the route is inside an
 * authenticated block of the server, the client carries the credentials.
 * @param url the full URL of the route, such as `https://example.com/time-basis`
 * @param protocol the header name the server was configured with; pass the same value on both sides
 * @param samples how many requests are made per sync; a value below 1 is treated as 1
 * @param timeout how long one request may take before the sample fails with [FSTimeBasisSyncFailureReason.Timeout]
 * @return a source of type [FSTimeBasisSourceType.Http]; its [FSTimeBasisSource.sample] throws
 * [FSTimeBasisSourceException] with [FSTimeBasisSyncFailureReason.Network] when the request fails,
 * [FSTimeBasisSyncFailureReason.Unavailable] when the server answers with an unsuccessful status, such as 401, and
 * [FSTimeBasisSyncFailureReason.InvalidResponse] when the header is missing or is not a time
 */
fun FSTimeBasisSource.Companion.timeBasisServer(
    id: String,
    client: HttpClient,
    url: String,
    protocol: FSTimeBasisProtocol = FSTimeBasisProtocol(),
    samples: Int = 3,
    timeout: Duration = 10.seconds,
): FSTimeBasisSource {
    return http(
        id = id,
        client = client,
        samples = samples,
        timeout = timeout,
        request = {
            method = HttpMethod.Head
            url(url)
        },
        extract = { response -> timeHeaderOf(response, protocol, url) },
    )
}

private fun timeHeaderOf(response: HttpResponse, protocol: FSTimeBasisProtocol, url: String): Instant {
    if (!response.status.isSuccess()) {
        throw FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.Unavailable, "$url answered ${response.status}")
    }
    val header = response.headers[protocol.headerName]
    if (header == null) {
        val message = "$url answered without the header ${protocol.headerName}; cross-origin, it must be exposed"
        throw FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.InvalidResponse, message)
    }
    return try {
        protocol.parse(header)
    } catch (e: IllegalArgumentException) {
        val message = "$url answered with '$header' in the header ${protocol.headerName}, which is not a time"
        throw FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.InvalidResponse, message, e)
    }
}
