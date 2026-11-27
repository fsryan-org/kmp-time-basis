@file:JvmName("FSTimeBasisRoutes")

package com.fsryan.util.timebasis.ktor.server

import com.fsryan.util.timebasis.ktor.protocol.FSTimeBasisProtocol
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.head
import kotlin.time.Clock

private const val NO_STORE = "no-store"

/**
 * Installs a route that answers `HEAD` with the server's time in a response header, for the Ktor client source of this
 * library to synchronize with.
 *
 * The response is `204 No Content` with the header that [protocol] names set to the time at which the request was
 * handled, and `Cache-Control: no-store` so that no cache answers in the server's place.
 *
 * Because it is an extension on [Route], where it is called decides who may ask: call it directly in `routing { }` for
 * an open route, or inside `authenticate { }` to require the credentials of that block.
 *
 * A browser client on another origin needs the server's CORS configuration to allow its origin and the `HEAD` method,
 * and to expose the header: with Ktor's CORS plugin, `allowMethod(HttpMethod.Head)` and
 * `exposeHeader(protocol.headerName)`.
 *
 * @receiver the route to install under; its path is a prefix of [path]
 * @param path the path of the route, relative to the receiver
 * @param protocol the header name; pass the same value to the client source
 * @param clock where the time comes from. The server's system clock by default, so the server's own time must be kept
 * accurate, for instance by NTP.
 * @return the created route
 */
@JvmOverloads
fun Route.fsTimeBasisRoute(
    path: String = "/time-basis",
    protocol: FSTimeBasisProtocol = FSTimeBasisProtocol(),
    clock: Clock = Clock.System,
): Route {
    return head(path) {
        call.response.header(HttpHeaders.CacheControl, NO_STORE)
        call.response.header(protocol.headerName, protocol.format(clock.now()))
        call.respond(HttpStatusCode.NoContent)
    }
}
