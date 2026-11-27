package com.fsryan.util.timebasis

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlin.random.Random
import kotlin.time.Duration
import kotlin.time.Instant

/** The limits a reply must meet, and how many samples are taken. */
internal class FSTimeBasisSntpConfig(
    val port: Int,
    val samplesPerServer: Int,
    val queryTimeout: Duration,
    val maxRootDelay: Duration,
    val maxRootDispersion: Duration,
)

/**
 * The SNTP engine: queries every server at once, keeps each server's sample with the shortest round trip, and answers
 * with the median of the servers. Everything but the socket is here, so it is tested without a network. The members
 * that are `internal` rather than `private` are so only because this module's tests call them.
 */
internal class FSTimeBasisSntpSourceImpl(
    override val id: String,
    private val servers: List<String>,
    private val config: FSTimeBasisSntpConfig,
    private val transport: FSTimeBasisSntpTransport,
    private val nextNonce: () -> Long = { Random.nextLong() },
): FSTimeBasisSource {
    override val type: FSTimeBasisSourceType
        get() = FSTimeBasisSourceType.Sntp

    override suspend fun sample(uptimeSource: FSTimeBasisUptimeSource): FSTimeBasisSample {
        val failures = ArrayList<FSTimeBasisSourceException>(servers.size)
        val perServer = coroutineScope {
            servers.map { server -> async { bestSampleOrFailure(server, uptimeSource) } }.awaitAll()
        }
        val samples = perServer.mapNotNull { result ->
            result.exceptionOrNull()?.let { failures += it as FSTimeBasisSourceException }
            result.getOrNull()
        }
        return medianSample(samples) ?: throw allServersFailed(failures)
    }

    private fun allServersFailed(failures: List<FSTimeBasisSourceException>): FSTimeBasisSourceException {
        val reason = failures.firstOrNull()?.reason ?: FSTimeBasisSyncFailureReason.Unavailable
        val message = "No server of source '$id' gave a usable reply: ${failures.joinToString { it.message.orEmpty() }}"
        return FSTimeBasisSourceException(reason, message, failures.firstOrNull())
    }

    /** Samples [server] up to the configured number of times, stopping at its first failure. */
    private suspend fun bestSampleOrFailure(
        server: String,
        uptimeSource: FSTimeBasisUptimeSource,
    ): Result<FSTimeBasisSample> {
        var best: FSTimeBasisSample? = null
        repeat(config.samplesPerServer) {
            val next = try {
                sampleOnce(server, uptimeSource)
            } catch (e: CancellationException) {
                throw e
            } catch (e: FSTimeBasisSourceException) {
                return best?.let { Result.success(it) } ?: Result.failure(e)
            }
            best = shorterRoundTrip(best, next)
        }
        return best?.let { Result.success(it) } ?: Result.failure(noSamples(server))
    }

    private fun noSamples(server: String): FSTimeBasisSourceException {
        return FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.Unavailable, "$server was not sampled")
    }

    private suspend fun sampleOnce(server: String, uptimeSource: FSTimeBasisUptimeSource): FSTimeBasisSample {
        val nonce = nextNonce()
        val exchange = transport.exchange(
            host = server,
            port = config.port,
            request = encodeNtpRequest(nonce),
            timeout = config.queryTimeout,
            uptimeSource = uptimeSource,
        )
        val packet = validatedNtpReply(exchange.reply, nonce = nonce, server = server)
        return sampleOf(packet, sentUptime = exchange.sentUptime, receivedUptime = exchange.receivedUptime)
    }

    /**
     * Decodes [reply] and applies the rejection rules, failing with an `FSTimeBasisSourceException` naming the rule.
     */
    internal fun validatedNtpReply(reply: ByteArray, nonce: Long, server: String): FSTimeBasisNtpPacket {
        val packet = decodeNtpPacket(reply) ?: throw invalidReply("$server sent ${reply.size} bytes, too few for NTP")
        if (packet.stratum == NTP_STRATUM_KISS_OF_DEATH) {
            throw FSTimeBasisSourceException(
                FSTimeBasisSyncFailureReason.Unavailable,
                "$server refused the request (kiss-of-death)",
            )
        }
        val violation = when {
            packet.mode != NTP_MODE_SERVER -> "has mode ${packet.mode}, not server mode"
            packet.leapIndicator == NTP_LEAP_UNSYNCHRONIZED -> "says its clock is unsynchronized"
            packet.stratum >= NTP_STRATUM_UNSYNCHRONIZED -> "has stratum ${packet.stratum}"
            packet.originate != nonce -> "does not echo the timestamp that was sent"
            packet.transmitIsZero -> "has no transmit timestamp"
            packet.rootDelay > config.maxRootDelay -> "has a root delay of ${packet.rootDelay}"
            packet.rootDispersion > config.maxRootDispersion -> "has a root dispersion of ${packet.rootDispersion}"
            else -> return packet
        }
        throw invalidReply("The reply from $server $violation")
    }

    private fun invalidReply(message: String): FSTimeBasisSourceException {
        return FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.InvalidResponse, message)
    }

    /**
     * The round trip on the network: the uptime that passed between send and receive, less the time the server held the
     * request. Never negative, whatever the server claims.
     */
    internal fun roundTrip(
        sentUptime: Duration,
        receivedUptime: Duration,
        serverReceiveTime: Instant,
        serverTransmitTime: Instant,
    ): Duration {
        val elapsed = receivedUptime - sentUptime
        val heldByServer = (serverTransmitTime - serverReceiveTime).coerceAtLeast(Duration.ZERO)
        return (elapsed - heldByServer).coerceAtLeast(Duration.ZERO)
    }

    /**
     * Turns a reply into a sample anchored at the receive: assuming the two legs took equally long, the time when the
     * reply arrived is the server's transmit time plus half the round trip. This is the standard NTP offset, `((T2 -
     * T1) + (T3 - T4)) / 2`, with the uptime counter standing in for the client clock.
     */
    private fun sampleOf(
        packet: FSTimeBasisNtpPacket,
        sentUptime: Duration,
        receivedUptime: Duration,
    ): FSTimeBasisSample {
        val roundTrip = roundTrip(
            sentUptime = sentUptime,
            receivedUptime = receivedUptime,
            serverReceiveTime = packet.receiveTime,
            serverTransmitTime = packet.transmitTime,
        )
        return FSTimeBasisSample(
            time = packet.transmitTime + roundTrip / 2,
            uptime = receivedUptime,
            // Half the round trip, plus how far the server itself may be from its reference (its root distance).
            errorBound = roundTrip / 2 + packet.rootDelay / 2 + packet.rootDispersion,
        )
    }

    /** Half the round trip is the only part of the error bound that differs between samples of one server. */
    private fun shorterRoundTrip(best: FSTimeBasisSample?, next: FSTimeBasisSample): FSTimeBasisSample {
        return if (best == null || next.errorBound < best.errorBound) next else best
    }

    /**
     * The median of [samples] by what each says the time was at uptime zero, or `null` when there are none. With an
     * even number, the two middle samples are averaged and the larger of their error bounds is kept.
     */
    internal fun medianSample(samples: List<FSTimeBasisSample>): FSTimeBasisSample? {
        if (samples.isEmpty()) {
            return null
        }
        val sorted = samples.sortedBy { it.time - it.uptime }
        val upper = sorted[sorted.size / 2]
        if (sorted.size % 2 == 1) {
            return upper
        }
        val lower = sorted[sorted.size / 2 - 1]
        val lowerTimeAtUpperUptime = lower.time + (upper.uptime - lower.uptime)
        return FSTimeBasisSample(
            time = lowerTimeAtUpperUptime + (upper.time - lowerTimeAtUpperUptime) / 2,
            uptime = upper.uptime,
            errorBound = maxOf(lower.errorBound, upper.errorBound),
        )
    }
}
