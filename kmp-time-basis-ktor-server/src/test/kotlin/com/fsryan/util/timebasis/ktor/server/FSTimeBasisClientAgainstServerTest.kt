package com.fsryan.util.timebasis.ktor.server

import com.fsryan.util.timebasis.FSTimeBasisSyncFailureReason
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.FSTimeBasisSourceException
import com.fsryan.util.timebasis.system
import com.fsryan.util.timebasis.FSTimeBasisUptimeSource
import com.fsryan.util.timebasis.ktor.client.timeBasisServer
import com.fsryan.util.timebasis.ktor.protocol.FSTimeBasisProtocol
import io.ktor.client.HttpClient
import io.ktor.server.application.Application
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.routing.routing
import kotlinx.coroutines.runBlocking
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Clock
import kotlin.time.Instant
import io.ktor.client.engine.cio.CIO as ClientCIO

/**
 * The end-to-end test: the client module's source against the server module's route, each configured on its own, over a
 * real socket. Only this proves the two halves agree on the wire.
 */
class FSTimeBasisClientAgainstServerTest {

    // Between 2001 and 2033, with nanosecond precision.
    private val testTime = Instant.fromEpochSeconds(
        epochSeconds = Random.nextLong(1_000_000_000L, 2_000_000_000L),
        nanosecondAdjustment = Random.nextInt(0, 1_000_000_000),
    )
    private val testClock = object: Clock {
        override fun now(): Instant = testTime
    }
    private val testProtocol = FSTimeBasisProtocol("X-Time-${Random.nextInt(0, Int.MAX_VALUE)}")

    private val customHeaderModule: Application.() -> Unit = {
        routing {
            fsTimeBasisRoute(protocol = testProtocol, clock = testClock)
        }
    }

    private fun withServer(
        module: Application.() -> Unit,
        block: suspend (url: String, client: HttpClient) -> Unit,
    ) = runBlocking<Unit> {
        val server = embeddedServer(CIO, port = 0, module = module)
        server.start(wait = false)
        val client = HttpClient(ClientCIO)
        try {
            val port = server.engine.resolvedConnectors().first().port
            block("http://127.0.0.1:$port/time-basis", client)
        } finally {
            client.close()
            server.stop(gracePeriodMillis = 0, timeoutMillis = 1_000)
        }
    }

    @Test
    fun shouldReadTheServersTimeToTheNanosecondWithTheDefaultHeaderName() {
        withServer(module = { routing { fsTimeBasisRoute(clock = testClock) } }) { url, client ->
            val source = FSTimeBasisSource.timeBasisServer("server", client, url)

            assertEquals(testTime, source.sample(FSTimeBasisUptimeSource.system()).time)
        }
    }

    @Test
    fun shouldReadTheServersTimeToTheNanosecondWithACustomHeaderName() {
        withServer(module = customHeaderModule) { url, client ->
            val source = FSTimeBasisSource.timeBasisServer("server", client, url, testProtocol)

            assertEquals(testTime, source.sample(FSTimeBasisUptimeSource.system()).time)
        }
    }

    @Test
    fun shouldFailWithInvalidResponseWhenClientAndServerDisagreeOnTheHeaderName() {
        withServer(module = customHeaderModule) { url, client ->
            val source = FSTimeBasisSource.timeBasisServer("server", client, url)

            val uptimeSource = FSTimeBasisUptimeSource.system()

            val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(uptimeSource) }

            assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, failure.reason)
        }
    }
}
