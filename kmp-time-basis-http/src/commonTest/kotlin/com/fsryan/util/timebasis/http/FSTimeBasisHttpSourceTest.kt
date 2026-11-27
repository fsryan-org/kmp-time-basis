package com.fsryan.util.timebasis.http

import com.fsryan.util.timebasis.FSTimeBasisSyncFailureReason
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.FSTimeBasisSourceException
import com.fsryan.util.timebasis.FSTimeBasisSourceType
import com.fsryan.util.timebasis.FSTimeBasisSample
import com.fsryan.util.timebasis.FSTimeBasisUptimeSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandler
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.request.header
import io.ktor.client.request.url
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant

class FSTimeBasisHttpSourceTest {

    private val testId = "source-${Random.nextLong()}"
    private val testUrl = "https://${Random.nextLong()}.example/time"
    // Between 2001 and 2033, with nanosecond precision.
    private val testTime = Instant.fromEpochSeconds(
        epochSeconds = Random.nextLong(1_000_000_000L, 2_000_000_000L),
        nanosecondAdjustment = Random.nextInt(0, 1_000_000_000),
    )
    private val uptimeAtStart = Random.nextLong(0L, 1_000_000_000_000L).nanoseconds
    private val testUptimeSource = object: FSTimeBasisUptimeSource {
        var now: Duration = uptimeAtStart

        override fun uptime(): Duration = now
    }

    /**
     * A client whose engine answers with [handler] on the test's own dispatcher. On the engine's default dispatcher the
     * request would run in real time while the source's timeout runs in virtual time.
     */
    private fun TestScope.mockClient(handler: MockRequestHandler): HttpClient {
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler(handler)
        }
        return HttpClient(engine)
    }

    /** A source over [mockClient] whose extractor parses the response body. */
    private fun TestScope.bodySource(handler: MockRequestHandler): FSTimeBasisSource {
        return FSTimeBasisSource.http(
            id = testId,
            client = mockClient(handler),
            samples = 1,
            request = { url(testUrl) },
            extract = { Instant.parse(it.bodyAsText()) },
        )
    }

    @Test
    fun shouldBeOfTypeHttpWithTheIdItWasGiven() = runTest {
        val source = bodySource { respond(testTime.toString()) }

        assertEquals(listOf(testId, FSTimeBasisSourceType.Http), listOf(source.id, source.type))
    }

    @Test
    fun shouldSendTheRequestTheCallerBuilt() = runTest {
        val headerName = "X-Test-${Random.nextInt(0, Int.MAX_VALUE)}"
        val headerValue = Random.nextLong().toString()
        var sent: List<String?> = emptyList()
        val client = mockClient { request ->
            sent = listOf(request.method.value, request.url.toString(), request.headers[headerName])
            respond(testTime.toString())
        }
        val source = FSTimeBasisSource.http(
            id = testId,
            client = client,
            samples = 1,
            request = {
                method = HttpMethod.Post
                url(testUrl)
                header(headerName, headerValue)
            },
            extract = { Instant.parse(it.bodyAsText()) },
        )

        source.sample(testUptimeSource)

        assertEquals(listOf("POST", testUrl, headerValue), sent)
    }

    @Test
    fun shouldPlaceTheExtractedTimeAtTheMidpointOfTheRequest() = runTest {
        val elapsed = Random.nextLong(1L, 1_000_000_000L).nanoseconds
        val source = bodySource {
            testUptimeSource.now += elapsed
            respond(testTime.toString())
        }

        val sample = source.sample(testUptimeSource)

        assertEquals(FSTimeBasisSample(testTime, uptimeAtStart + elapsed / 2, elapsed / 2), sample)
    }

    @Test
    fun shouldExtractTheTimeFromWhereTheCallerSays() = runTest {
        val headerName = "X-Test-${Random.nextInt(0, Int.MAX_VALUE)}"
        val client = mockClient { respond("", headers = headersOf(headerName, testTime.toString())) }
        val source = FSTimeBasisSource.http(
            id = testId,
            client = client,
            request = { url(testUrl) },
            extract = { response -> Instant.parse(response.headers[headerName] ?: error("the header is missing")) },
        )

        assertEquals(testTime, source.sample(testUptimeSource).time)
    }

    @Test
    fun shouldMakeAsManyRequestsAsSamplesWereAskedFor() = runTest {
        val samples = Random.nextInt(1, 6)
        var requests = 0
        val client = mockClient {
            requests++
            respond(testTime.toString())
        }
        val source = FSTimeBasisSource.http(testId, client, samples, request = { url(testUrl) }) {
            Instant.parse(it.bodyAsText())
        }

        source.sample(testUptimeSource)

        assertEquals(samples, requests)
    }

    @Test
    fun shouldFailWithNetworkWhenTheRequestFails() = runTest {
        val source = bodySource { throw IllegalStateException("connection refused") }

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(FSTimeBasisSyncFailureReason.Network, failure.reason)
    }

    @Test
    fun shouldFailWithTimeoutWhenTheRequestTimesOut() = runTest {
        val source = bodySource { throw HttpRequestTimeoutException(testUrl, 1L) }

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(FSTimeBasisSyncFailureReason.Timeout, failure.reason)
    }

    @Test
    fun shouldFailWithInvalidResponseWhenTheExtractorThrows() = runTest {
        val client = mockClient { respond("", HttpStatusCode.InternalServerError) }
        val source = FSTimeBasisSource.http(testId, client, request = { url(testUrl) }) { error("no time here") }

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, failure.reason)
    }

    @Test
    fun shouldKeepTheReasonWhenTheExtractorThrowsASourceException() = runTest {
        val reason = FSTimeBasisSyncFailureReason.entries.random()
        val client = mockClient { respond("", HttpStatusCode.Unauthorized) }
        val source = FSTimeBasisSource.http(testId, client, request = { url(testUrl) }) {
            throw FSTimeBasisSourceException(reason, "status ${it.status}")
        }

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(reason, failure.reason)
    }

    @Test
    fun shouldFailWithInvalidResponseWhenTheExtractorCannotParseTheResponse() = runTest {
        val source = bodySource { respond("fl=29f\nts=1700000000.123\n") }

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, failure.reason)
    }

    @Test
    fun shouldFailWithTimeoutWhenTheResponseTakesLongerThanTheTimeout() = runTest {
        val timeout = Random.nextLong(1L, 60_000L).milliseconds
        val client = mockClient {
            delay(timeout + 1.milliseconds)
            respond(testTime.toString())
        }
        val source = FSTimeBasisSource.http(testId, client, timeout = timeout, request = { url(testUrl) }) {
            Instant.parse(it.bodyAsText())
        }

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(FSTimeBasisSyncFailureReason.Timeout, failure.reason)
    }
}
