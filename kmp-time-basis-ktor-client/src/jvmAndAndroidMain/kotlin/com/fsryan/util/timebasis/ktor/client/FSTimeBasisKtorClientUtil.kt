@file:JvmName("FSTimeBasisKtorClientUtil")

package com.fsryan.util.timebasis.ktor.client

import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.ktor.protocol.FSTimeBasisProtocol
import io.ktor.client.HttpClient
import kotlin.time.Duration.Companion.milliseconds

private const val DEFAULT_SAMPLES = 3
private const val DEFAULT_TIMEOUT_MILLISECONDS = 10_000L

/**
 * Creates a source for the route that the Ktor server artifact of this library installs, with the timeout in
 * milliseconds, for callers that cannot pass a `Duration`, such as Java. From Java this is
 * `FSTimeBasisKtorClientUtil.timeBasisServerSource(FSTimeBasisSource.Companion, ...)`; Kotlin callers use
 * [timeBasisServer], whose rules apply here too.
 *
 * @receiver the companion of `FSTimeBasisSource`, which anchors this function
 * @param id the name of this source
 * @param client the client that makes the requests; the source never closes it
 * @param url the full URL of the route, such as `https://example.com/time-basis`
 * @param protocol the header name the server was configured with
 * @param samples how many requests are made per sync; a value below 1 is treated as 1
 * @param timeoutMilliseconds how long one request may take, in milliseconds
 * @return the source
 */
@JvmOverloads
fun FSTimeBasisSource.Companion.timeBasisServerSource(
    id: String,
    client: HttpClient,
    url: String,
    protocol: FSTimeBasisProtocol = FSTimeBasisProtocol(),
    samples: Int = DEFAULT_SAMPLES,
    timeoutMilliseconds: Long = DEFAULT_TIMEOUT_MILLISECONDS,
): FSTimeBasisSource {
    return timeBasisServer(id, client, url, protocol, samples, timeoutMilliseconds.milliseconds)
}
