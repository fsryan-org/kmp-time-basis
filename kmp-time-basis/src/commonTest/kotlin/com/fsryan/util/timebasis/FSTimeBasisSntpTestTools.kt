package com.fsryan.util.timebasis

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

internal const val TEST_NTP_TO_UNIX_EPOCH_SECONDS = 2_208_988_800L

/** The 64-bit NTP timestamp of [instant], wrapping the seconds as the wire format does. */
internal fun ntpTimestampOf(instant: Instant): Long {
    val seconds = (instant.epochSeconds + TEST_NTP_TO_UNIX_EPOCH_SECONDS) and 0xFFFF_FFFFL
    val fraction = (instant.nanosecondsOfSecond.toLong() shl 32) / 1_000_000_000L
    return (seconds shl 32) or fraction
}

/** [instant] as it reads after a trip through an NTP timestamp, whose fraction is in units of 2^-32 seconds. */
internal fun Instant.throughNtp(): Instant = ntpTimestampToInstant(ntpTimestampOf(this))

/** The NTP short format (16.16 fixed point seconds) of [duration]. */
internal fun ntpShortFormatOf(duration: Duration): Int = ((duration.inWholeNanoseconds shl 16) / 1_000_000_000L).toInt()

/** A server reply that passes validation unless a parameter says otherwise. */
internal fun ntpReply(
    originate: Long,
    receiveTime: Instant,
    transmitTime: Instant,
    leapIndicator: Int = 0,
    mode: Int = NTP_MODE_SERVER,
    stratum: Int = 2,
    rootDelay: Duration = 10.milliseconds,
    rootDispersion: Duration = 20.milliseconds,
    transmitTimestamp: Long = ntpTimestampOf(transmitTime),
): ByteArray {
    val packet = ByteArray(NTP_PACKET_SIZE)
    packet[0] = ((leapIndicator shl 6) or (4 shl 3) or mode).toByte()
    packet[1] = stratum.toByte()
    packet.putInt(4, ntpShortFormatOf(rootDelay))
    packet.putInt(8, ntpShortFormatOf(rootDispersion))
    packet.putLong(24, originate)
    packet.putLong(32, ntpTimestampOf(receiveTime))
    packet.putLong(40, transmitTimestamp)
    return packet
}

internal fun ByteArray.putInt(offset: Int, value: Int) {
    for (index in 0 until 4) {
        this[offset + index] = (value ushr ((3 - index) * 8)).toByte()
    }
}

internal fun ByteArray.putLong(offset: Int, value: Long) {
    for (index in 0 until 8) {
        this[offset + index] = (value ushr ((7 - index) * 8)).toByte()
    }
}

internal fun ByteArray.longAt(offset: Int): Long {
    var value = 0L
    for (index in offset until offset + 8) {
        value = (value shl 8) or (this[index].toLong() and 0xFF)
    }
    return value
}

internal val testSntpConfig = FSTimeBasisSntpConfig(
    port = NTP_PORT,
    samplesPerServer = 3,
    queryTimeout = 2.seconds,
    maxRootDelay = 1.seconds,
    maxRootDispersion = 1.seconds,
)

/** A server in a test: a function from the request to the exchange the transport reports. */
internal typealias FSFakeTimeBasisSntpServer = suspend (request: ByteArray) -> FSTimeBasisSntpExchange

/** A transport whose servers are functions. */
internal class FSFakeTimeBasisSntpTransport(
    private val servers: Map<String, FSFakeTimeBasisSntpServer>,
): FSTimeBasisSntpTransport {
    override suspend fun exchange(
        host: String,
        port: Int,
        request: ByteArray,
        timeout: Duration,
        uptimeSource: FSTimeBasisUptimeSource,
    ): FSTimeBasisSntpExchange {
        val server = requireNotNull(servers[host]) { "the test has no server named $host" }
        return server(request)
    }
}
