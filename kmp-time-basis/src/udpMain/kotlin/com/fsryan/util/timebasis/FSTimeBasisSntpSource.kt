package com.fsryan.util.timebasis

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Creates an [FSTimeBasisSource] that asks NTP servers for the time by SNTP over UDP.
 *
 * It exists on the targets that can open a UDP socket: JVM, Android and iOS. A browser cannot, and uses an HTTP source
 * instead.
 *
 * Every server is queried at the same time, [samplesPerServer] times each. For each server the sample with the shortest
 * round trip is kept, and the source answers with the median of the servers, so one server that is wrong does not
 * decide the time when there are three or more. Servers that fail are left out; the source fails only when every server
 * does. Each host name is resolved to its IPv4 and IPv6 addresses, which are tried in turn.
 *
 * A reply is rejected when it is not in server mode, says the server's clock is unsynchronized, has stratum 0 (a
 * kiss-of-death) or 16 and above, does not echo the timestamp that was sent, or exceeds [maxRootDelay] or
 * [maxRootDispersion].
 *
 * The library ships no default servers. `time.cloudflare.com` and `time.google.com` are public; do not mix servers that
 * smear leap seconds, as Google's do, with servers that do not.
 *
 * @param servers the host names or IP addresses of the NTP servers; copied
 * @param id the name of this source, copied to [FSTimeBasis.sourceId]
 * @param port the UDP port of every server
 * @param samplesPerServer how many times each server is queried per sync; a value below 1 is treated as 1
 * @param queryTimeout how long to wait for the reply to one query
 * @param maxRootDelay the largest round trip a server may report between itself and its reference clock
 * @param maxRootDispersion the largest error a server may report relative to its reference clock
 * @return the source; its [FSTimeBasisSource.sample] throws [FSTimeBasisSourceException] when no server gave a usable
 * reply
 * @throws IllegalArgumentException if [servers] is empty
 */
fun FSTimeBasisSource.Companion.sntp(
    servers: List<String>,
    id: String = "sntp",
    port: Int = NTP_PORT,
    samplesPerServer: Int = 3,
    queryTimeout: Duration = 2.seconds,
    maxRootDelay: Duration = 1.seconds,
    maxRootDispersion: Duration = 1.seconds,
): FSTimeBasisSource {
    require(servers.isNotEmpty()) { "The SNTP source needs at least one server" }
    val config = FSTimeBasisSntpConfig(
        port = port,
        samplesPerServer = samplesPerServer.coerceAtLeast(1),
        queryTimeout = queryTimeout,
        maxRootDelay = maxRootDelay,
        maxRootDispersion = maxRootDispersion,
    )
    return FSTimeBasisSntpSourceImpl(id, servers.toList(), config, transport = platformSntpTransport())
}

/** The UDP socket of the platform. */
internal expect fun platformSntpTransport(): FSTimeBasisSntpTransport
