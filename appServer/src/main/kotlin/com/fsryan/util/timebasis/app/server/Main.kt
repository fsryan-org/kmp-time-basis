package com.fsryan.util.timebasis.app.server

import com.fsryan.util.timebasis.ktor.protocol.FSTimeBasisProtocol
import com.fsryan.util.timebasis.ktor.server.fsTimeBasisRoute
import io.ktor.http.HttpMethod
import io.ktor.server.application.install
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import io.ktor.server.plugins.cors.routing.CORS
import io.ktor.server.routing.routing
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

private const val DEFAULT_PORT = 8090

/**
 * Serves `HEAD /time-basis` for the sample apps.
 *
 * `TIME_BASIS_PORT` sets the port (default 8090, clear of the 8080 the browser launchers are served from).
 * `TIME_BASIS_OFFSET_SECONDS` moves the served time off this machine's clock, so that an app showing the served time is
 * visibly not showing its own device's.
 */
fun main() {
    val port = System.getenv("TIME_BASIS_PORT")?.toIntOrNull() ?: DEFAULT_PORT
    val offset = (System.getenv("TIME_BASIS_OFFSET_SECONDS")?.toLongOrNull() ?: 0L).seconds
    println("Time basis sample server: HEAD http://localhost:$port/time-basis, offset from this machine=$offset")
    embeddedServer(CIO, port = port) {
        install(CORS) {
            anyHost()
            allowMethod(HttpMethod.Head)
            exposeHeader(FSTimeBasisProtocol.DEFAULT_HEADER_NAME)
        }
        routing {
            fsTimeBasisRoute(clock = OffsetClock(offset))
        }
    }.start(wait = true)
}

private class OffsetClock(private val offset: Duration): Clock {
    override fun now(): Instant = Clock.System.now() + offset
}
