package com.fsryan.util.timebasis

import kotlinx.cinterop.CPointer
import kotlinx.cinterop.CPointerVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.MemScope
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.refTo
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import platform.posix.AF_UNSPEC
import platform.posix.POLLIN
import platform.posix.SOCK_DGRAM
import platform.posix.addrinfo
import platform.posix.close
import platform.posix.connect
import platform.posix.freeaddrinfo
import platform.posix.getaddrinfo
import platform.posix.memset
import platform.posix.poll
import platform.posix.pollfd
import platform.posix.recv
import platform.posix.send
import platform.posix.socket
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** How long one `poll` may block before the coroutine checks whether it was canceled. */
private val POLL_SLICE = 50.milliseconds

internal actual fun platformSntpTransport(): FSTimeBasisSntpTransport = FSTimeBasisPosixSntpTransport()

/**
 * SNTP over a POSIX datagram socket, so that the primary module needs neither Ktor nor Network.framework. The blocking
 * calls run on [Dispatchers.IO], and the wait for the reply is cut into slices of [POLL_SLICE] so that cancellation is
 * noticed.
 */
@OptIn(ExperimentalForeignApi::class)
private class FSTimeBasisPosixSntpTransport: FSTimeBasisSntpTransport {
    override suspend fun exchange(
        host: String,
        port: Int,
        request: ByteArray,
        timeout: Duration,
        uptimeSource: FSTimeBasisUptimeSource,
    ): FSTimeBasisSntpExchange {
        return withContext(Dispatchers.IO) {
            memScoped {
                val addresses = resolve(host, port)
                try {
                    exchangeWithFirstAnswering(addresses, host, request, timeout, uptimeSource)
                } finally {
                    freeaddrinfo(addresses)
                }
            }
        }
    }

    /** Every IPv4 and IPv6 address of [host], as a list the caller frees. */
    private fun MemScope.resolve(host: String, port: Int): CPointer<addrinfo> {
        val hints = alloc<addrinfo>()
        memset(hints.ptr, 0, sizeOf<addrinfo>().convert())
        hints.ai_family = AF_UNSPEC
        hints.ai_socktype = SOCK_DGRAM
        val result = alloc<CPointerVar<addrinfo>>()
        val status = getaddrinfo(host, port.toString(), hints.ptr, result.ptr)
        val addresses = result.value
        if (status != 0 || addresses == null) {
            throw FSTimeBasisSourceException(
                FSTimeBasisSyncFailureReason.Network,
                "Could not resolve $host (getaddrinfo: $status)",
            )
        }
        return addresses
    }

    private suspend fun exchangeWithFirstAnswering(
        addresses: CPointer<addrinfo>,
        host: String,
        request: ByteArray,
        timeout: Duration,
        uptimeSource: FSTimeBasisUptimeSource,
    ): FSTimeBasisSntpExchange {
        var lastFailure: FSTimeBasisSourceException? = null
        var next: CPointer<addrinfo>? = addresses
        while (next != null) {
            val address = next.pointed
            try {
                return exchangeWith(address, host, request, timeout, uptimeSource)
            } catch (e: FSTimeBasisSourceException) {
                lastFailure = e
            }
            next = address.ai_next
        }
        throw lastFailure ?: FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.Network, "$host has no address")
    }

    private suspend fun exchangeWith(
        address: addrinfo,
        host: String,
        request: ByteArray,
        timeout: Duration,
        uptimeSource: FSTimeBasisUptimeSource,
    ): FSTimeBasisSntpExchange {
        val descriptor = socket(address.ai_family, address.ai_socktype, address.ai_protocol)
        if (descriptor < 0) {
            throw FSTimeBasisSourceException(
                FSTimeBasisSyncFailureReason.Network,
                "Could not open a UDP socket for $host",
            )
        }
        try {
            // Connected, so that only this server's datagrams are received.
            if (connect(descriptor, address.ai_addr, address.ai_addrlen) != 0) {
                throw FSTimeBasisSourceException(
                    FSTimeBasisSyncFailureReason.Network,
                    "Could not connect a UDP socket to $host",
                )
            }
            val sentUptime = uptimeSource.uptime()
            if (send(descriptor, request.refTo(0), request.size.convert(), 0) != request.size.toLong()) {
                throw FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.Network, "Could not send to $host")
            }
            awaitReadable(descriptor, host, timeout, sentUptime, uptimeSource)
            val reply = ByteArray(NTP_PACKET_SIZE)
            val received = recv(descriptor, reply.refTo(0), reply.size.convert(), 0)
            val receivedUptime = uptimeSource.uptime()
            if (received < 0) {
                throw FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.Network, "Could not receive from $host")
            }
            return FSTimeBasisSntpExchange(
                reply = reply.copyOf(received.toInt()),
                sentUptime = sentUptime,
                receivedUptime = receivedUptime,
            )
        } finally {
            close(descriptor)
        }
    }

    /** Returns once [descriptor] has a datagram to read; fails when [timeout] passes first. */
    private suspend fun awaitReadable(
        descriptor: Int,
        host: String,
        timeout: Duration,
        sentUptime: Duration,
        uptimeSource: FSTimeBasisUptimeSource,
    ) {
        memScoped {
            val pollDescriptor = alloc<pollfd>()
            pollDescriptor.fd = descriptor
            pollDescriptor.events = POLLIN.convert()
            while (true) {
                currentCoroutineContext().ensureActive()
                val remaining = timeout - (uptimeSource.uptime() - sentUptime)
                if (remaining <= Duration.ZERO) {
                    throw FSTimeBasisSourceException(
                        FSTimeBasisSyncFailureReason.Timeout,
                        "$host did not reply within $timeout",
                    )
                }
                val slice = minOf(remaining, POLL_SLICE).inWholeMilliseconds.toInt().coerceAtLeast(1)
                val ready = poll(pollDescriptor.ptr, 1u, slice)
                if (ready > 0) {
                    return
                }
                if (ready < 0) {
                    throw FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.Network, "Waiting for $host failed")
                }
            }
        }
    }
}
