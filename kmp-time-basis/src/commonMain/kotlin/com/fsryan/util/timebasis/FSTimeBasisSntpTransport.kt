package com.fsryan.util.timebasis

import kotlin.time.Duration

/** Sends one datagram to an NTP server and waits for one back. Each platform that has UDP provides one. */
internal interface FSTimeBasisSntpTransport {
    /**
     * Resolves [host], sends [request] to it and returns the reply, with the uptime readings taken immediately before
     * the send and immediately after the receive, so that name resolution is outside the round trip.
     *
     * Fails with an `FSTimeBasisSourceException`: `Timeout` when no reply came within [timeout], `Network` for
     * everything else. Does not block the calling thread, and stops when the caller is canceled.
     */
    suspend fun exchange(
        host: String,
        port: Int,
        request: ByteArray,
        timeout: Duration,
        uptimeSource: FSTimeBasisUptimeSource,
    ): FSTimeBasisSntpExchange
}

/** A reply and the uptime readings that bracket its round trip. */
internal class FSTimeBasisSntpExchange(val reply: ByteArray, val sentUptime: Duration, val receivedUptime: Duration)
