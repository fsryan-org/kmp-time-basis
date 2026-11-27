package com.fsryan.util.timebasis.ktor.client

import com.fsryan.util.timebasis.FSTimeBasisSyncFailureReason
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.FSTimeBasisSourceException
import com.fsryan.util.timebasis.FSTimeBasisSourceType
import com.fsryan.util.timebasis.FSTimeBasisUptimeSource
import com.fsryan.util.timebasis.ktor.protocol.FSTimeBasisProtocol
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant

class FSTimeBasisServerSourceTest {

    private val testId = "source-${Random.nextLong()}"
    private val testUrl = "https://${Random.nextLong()}.example/time-basis"
    // Between 2001 and 2033, with nanosecond precision.
    private val testTime = Instant.fromEpochSeconds(
        epochSeconds = Random.nextLong(1_000_000_000L, 2_000_000_000L),
        nanosecondAdjustment = Random.nextInt(0, 1_000_000_000),
    )
    private val testProtocol = FSTimeBasisProtocol("X-Time-${Random.nextInt(0, Int.MAX_VALUE)}")
    private val testUptimeSource = FSTimeBasisUptimeSource { Random.nextLong(0L, 1_000_000_000_000L).nanoseconds }

    /**
     * A source whose server answers [status] with [headerName] carrying [headerValue]. The engine answers on the test's
     * own dispatcher: on its default one the request would run in real time while the source's timeout runs in virtual
     * time.
     */
    private fun TestScope.source(
        protocol: FSTimeBasisProtocol,
        headerName: String = protocol.headerName,
        headerValue: String = protocol.format(testTime),
        status: HttpStatusCode = HttpStatusCode.NoContent,
        onRequest: (method: String, url: String) -> Unit = { _, _ -> },
    ): FSTimeBasisSource {
        val engine = MockEngine.create {
            dispatcher = StandardTestDispatcher(testScheduler)
            addHandler { request ->
                onRequest(request.method.value, request.url.toString())
                respond("", status, headersOf(headerName, headerValue))
            }
        }
        return FSTimeBasisSource.timeBasisServer(testId, HttpClient(engine), testUrl, protocol, samples = 1)
    }

    @Test
    fun shouldBeOfTypeHttpWithTheIdItWasGiven() = runTest {
        val source = source(testProtocol)

        assertEquals(listOf(testId, FSTimeBasisSourceType.Http), listOf(source.id, source.type))
    }

    @Test
    fun shouldSendHeadToTheUrl() = runTest {
        var sent: List<String> = emptyList()
        val source = source(testProtocol) { method, url -> sent = listOf(method, url) }

        source.sample(testUptimeSource)

        assertEquals(listOf("HEAD", testUrl), sent)
    }

    @Test
    fun shouldReadTheTimeFromTheDefaultHeaderToTheNanosecond() = runTest {
        val source = source(FSTimeBasisProtocol())

        assertEquals(testTime, source.sample(testUptimeSource).time)
    }

    @Test
    fun shouldReadTheTimeFromTheHeaderTheProtocolNames() = runTest {
        val source = source(testProtocol)

        assertEquals(testTime, source.sample(testUptimeSource).time)
    }

    @Test
    fun shouldFailWithInvalidResponseWhenTheServerUsesAnotherHeaderName() = runTest {
        val source = source(testProtocol, headerName = FSTimeBasisProtocol.DEFAULT_HEADER_NAME)

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, failure.reason)
    }

    @Test
    fun shouldFailWithInvalidResponseWhenTheHeaderIsNotATime() = runTest {
        val source = source(testProtocol, headerValue = "not-a-time-${Random.nextLong()}")

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, failure.reason)
    }

    @Test
    fun shouldFailWithUnavailableWhenTheServerAnswersWithAnUnsuccessfulStatus() = runTest {
        val status = listOf(
            HttpStatusCode.Unauthorized,
            HttpStatusCode.NotFound,
            HttpStatusCode.InternalServerError,
        ).random()
        val source = source(testProtocol, status = status)

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(testUptimeSource) }

        assertEquals(FSTimeBasisSyncFailureReason.Unavailable, failure.reason)
    }
}
