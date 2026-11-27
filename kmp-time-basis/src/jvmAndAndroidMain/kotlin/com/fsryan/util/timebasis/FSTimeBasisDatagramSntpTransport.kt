package com.fsryan.util.timebasis

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException
import kotlin.time.Duration

internal actual fun platformSntpTransport(): FSTimeBasisSntpTransport = FSTimeBasisDatagramSntpTransport()

/** SNTP over a `java.net.DatagramSocket`, which the JVM and Android share. */
private class FSTimeBasisDatagramSntpTransport: FSTimeBasisSntpTransport {
    override suspend fun exchange(
        host: String,
        port: Int,
        request: ByteArray,
        timeout: Duration,
        uptimeSource: FSTimeBasisUptimeSource,
    ): FSTimeBasisSntpExchange {
        var lastFailure: FSTimeBasisSourceException? = null
        for (address in resolve(host)) {
            try {
                return exchangeWith(address, port, request, timeout, uptimeSource)
            } catch (e: FSTimeBasisSourceException) {
                lastFailure = e
            }
        }
        throw lastFailure ?: FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.Network, "$host has no address")
    }

    /** Every IPv4 and IPv6 address of [host], in the order the resolver prefers them. */
    private suspend fun resolve(host: String): Array<InetAddress> {
        return withContext(Dispatchers.IO) {
            try {
                InetAddress.getAllByName(host)
            } catch (e: IOException) {
                throw FSTimeBasisSourceException(
                    FSTimeBasisSyncFailureReason.Network,
                    "Could not resolve $host: ${e.message}",
                    e,
                )
            }
        }
    }

    private suspend fun exchangeWith(
        address: InetAddress,
        port: Int,
        request: ByteArray,
        timeout: Duration,
        uptimeSource: FSTimeBasisUptimeSource,
    ): FSTimeBasisSntpExchange {
        val socket = try {
            DatagramSocket()
        } catch (e: IOException) {
            throw FSTimeBasisSourceException(
                FSTimeBasisSyncFailureReason.Network,
                "Could not open a UDP socket: ${e.message}",
                e,
            )
        }
        return coroutineScope {
            // A blocked receive does not notice cancellation; closing the socket ends it.
            val closeOnCancellation = launch(start = CoroutineStart.UNDISPATCHED) {
                try {
                    awaitCancellation()
                } finally {
                    socket.close()
                }
            }
            try {
                withContext(Dispatchers.IO) { blockingExchange(socket, address, port, request, timeout, uptimeSource) }
            } finally {
                closeOnCancellation.cancel()
            }
        }
    }

    private fun blockingExchange(
        socket: DatagramSocket,
        address: InetAddress,
        port: Int,
        request: ByteArray,
        timeout: Duration,
        uptimeSource: FSTimeBasisUptimeSource,
    ): FSTimeBasisSntpExchange {
        val reply = DatagramPacket(ByteArray(NTP_PACKET_SIZE), NTP_PACKET_SIZE)
        try {
            val sentUptime = uptimeSource.uptime()
            socket.send(DatagramPacket(request, request.size, address, port))
            // The socket is left unconnected: connecting a wildcard-bound socket fails on some hosts (macOS behind
            // certain VPNs, for one). So a datagram from anyone else is skipped here instead.
            do {
                val remaining = timeout - (uptimeSource.uptime() - sentUptime)
                socket.soTimeout = remaining.inWholeMilliseconds.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
                socket.receive(reply)
            } while (reply.address != address || reply.port != port)
            val receivedUptime = uptimeSource.uptime()
            return FSTimeBasisSntpExchange(
                reply = reply.data.copyOf(reply.length),
                sentUptime = sentUptime,
                receivedUptime = receivedUptime,
            )
        } catch (e: SocketTimeoutException) {
            throw FSTimeBasisSourceException(
                FSTimeBasisSyncFailureReason.Timeout,
                "$address did not reply within $timeout",
                e,
            )
        } catch (e: IOException) {
            throw FSTimeBasisSourceException(
                FSTimeBasisSyncFailureReason.Network,
                "Exchange with $address failed: ${e.message}",
                e,
            )
        }
    }
}
