package com.fsryan.util.timebasis

import kotlin.time.Duration
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant

internal const val NTP_PACKET_SIZE = 48
internal const val NTP_PORT = 123
internal const val NTP_MODE_SERVER = 4
internal const val NTP_LEAP_UNSYNCHRONIZED = 3
internal const val NTP_STRATUM_KISS_OF_DEATH = 0
internal const val NTP_STRATUM_UNSYNCHRONIZED = 16

private const val NTP_VERSION = 4
private const val NTP_MODE_CLIENT = 3
private const val OFFSET_ROOT_DELAY = 4
private const val OFFSET_ROOT_DISPERSION = 8
private const val OFFSET_ORIGINATE = 24
private const val OFFSET_RECEIVE = 32
private const val OFFSET_TRANSMIT = 40

/** Seconds from the NTP epoch (1900-01-01) to the Unix epoch (1970-01-01). */
private const val NTP_TO_UNIX_EPOCH_SECONDS = 2_208_988_800L
private const val SECONDS_PER_ERA = 1L shl 32
private const val ERA_PIVOT_SECONDS = 1L shl 31
private const val NANOSECONDS_PER_SECOND = 1_000_000_000L
private const val SHORT_FORMAT_FRACTION_BITS = 16
private const val TIMESTAMP_FRACTION_BITS = 32
private const val UNSIGNED_INT_MASK = 0xFFFF_FFFFL
private const val UNSIGNED_BYTE_MASK = 0xFF
private const val LEAP_SHIFT = 6
private const val VERSION_SHIFT = 3
private const val TWO_BIT_MASK = 0x3
private const val THREE_BIT_MASK = 0x7

/** The fields of an NTP reply that SNTP uses. */
internal class FSTimeBasisNtpPacket(
    val leapIndicator: Int,
    val mode: Int,
    val stratum: Int,
    val rootDelay: Duration,
    val rootDispersion: Duration,
    /** The originate timestamp as its raw 64 bits: it is only ever compared with the nonce that was sent. */
    val originate: Long,
    val receiveTime: Instant,
    val transmitTime: Instant,
    val transmitIsZero: Boolean,
)

/**
 * Builds a client request. The transmit timestamp is [nonce] rather than the time: the server copies it into the
 * reply's originate timestamp, which is all it is for, and a random value discloses nothing about this device's clock.
 */
internal fun encodeNtpRequest(nonce: Long): ByteArray {
    val packet = ByteArray(NTP_PACKET_SIZE)
    packet[0] = ((NTP_VERSION shl VERSION_SHIFT) or NTP_MODE_CLIENT).toByte()
    packet.writeLong(OFFSET_TRANSMIT, nonce)
    return packet
}

/** Decodes a reply, or returns `null` when [bytes] is too short to be an NTP packet. */
internal fun decodeNtpPacket(bytes: ByteArray): FSTimeBasisNtpPacket? {
    if (bytes.size < NTP_PACKET_SIZE) {
        return null
    }
    val first = bytes[0].toInt() and UNSIGNED_BYTE_MASK
    val transmit = bytes.readLong(OFFSET_TRANSMIT)
    return FSTimeBasisNtpPacket(
        leapIndicator = (first ushr LEAP_SHIFT) and TWO_BIT_MASK,
        mode = first and THREE_BIT_MASK,
        stratum = bytes[1].toInt() and UNSIGNED_BYTE_MASK,
        // Root delay is signed; only its size matters to the limit check.
        rootDelay = shortFormatToDuration(bytes.readInt(OFFSET_ROOT_DELAY).toLong()).absoluteValue,
        rootDispersion = shortFormatToDuration(bytes.readInt(OFFSET_ROOT_DISPERSION).toLong() and UNSIGNED_INT_MASK),
        originate = bytes.readLong(OFFSET_ORIGINATE),
        receiveTime = ntpTimestampToInstant(bytes.readLong(OFFSET_RECEIVE)),
        transmitTime = ntpTimestampToInstant(transmit),
        transmitIsZero = transmit == 0L,
    )
}

/**
 * Converts a 64-bit NTP timestamp (32 bits of seconds since 1900, 32 bits of fraction) to an [Instant].
 *
 * The seconds field wraps in February 2036. As RFC 4330 section 3 advises, a value with its top bit clear is read as
 * belonging to the next era (2036 to 2104), and one with it set as belonging to this era (1968 to 2036), so no clock is
 * needed to resolve the era.
 */
internal fun ntpTimestampToInstant(timestamp: Long): Instant {
    val seconds = (timestamp ushr TIMESTAMP_FRACTION_BITS) and UNSIGNED_INT_MASK
    val fraction = timestamp and UNSIGNED_INT_MASK
    val secondsSince1900 = if (seconds < ERA_PIVOT_SECONDS) seconds + SECONDS_PER_ERA else seconds
    val nanoseconds = (fraction * NANOSECONDS_PER_SECOND) ushr TIMESTAMP_FRACTION_BITS
    return Instant.fromEpochSeconds(secondsSince1900 - NTP_TO_UNIX_EPOCH_SECONDS, nanoseconds)
}

/** Converts an NTP short format value (16 bits of seconds, 16 bits of fraction) to a [Duration]. */
private fun shortFormatToDuration(value: Long): Duration {
    return ((value * NANOSECONDS_PER_SECOND) shr SHORT_FORMAT_FRACTION_BITS).nanoseconds
}

private fun ByteArray.readInt(offset: Int): Int {
    var value = 0
    for (index in offset until offset + Int.SIZE_BYTES) {
        value = (value shl Byte.SIZE_BITS) or (this[index].toInt() and UNSIGNED_BYTE_MASK)
    }
    return value
}

private fun ByteArray.readLong(offset: Int): Long {
    var value = 0L
    for (index in offset until offset + Long.SIZE_BYTES) {
        value = (value shl Byte.SIZE_BITS) or (this[index].toLong() and UNSIGNED_BYTE_MASK.toLong())
    }
    return value
}

private fun ByteArray.writeLong(offset: Int, value: Long) {
    for (index in 0 until Long.SIZE_BYTES) {
        val shift = (Long.SIZE_BYTES - 1 - index) * Byte.SIZE_BITS
        this[offset + index] = (value ushr shift).toByte()
    }
}
