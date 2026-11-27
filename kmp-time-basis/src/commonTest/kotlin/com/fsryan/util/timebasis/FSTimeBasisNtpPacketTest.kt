package com.fsryan.util.timebasis

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class FSTimeBasisNtpPacketTest {

    private val testNonce = Random.nextLong()

    // A unit of an NTP fraction is under a quarter of a nanosecond; a unit of the short format is 15 microseconds.
    private val timestampResolution = 1.nanoseconds
    private val shortFormatResolution = 16.microseconds

    @Test
    fun shouldEncodeARequestAsVersionFourClientModeWithTheNonceAsItsOnlyTimestamp() {
        val expected = ByteArray(NTP_PACKET_SIZE)
        expected[0] = 0x23
        expected.putLong(40, testNonce)

        assertEquals(expected.toList(), encodeNtpRequest(testNonce).toList())
    }

    @Test
    fun shouldDecodeNothingWhenThePacketIsShorterThanAnNtpHeader() {
        assertNull(decodeNtpPacket(ByteArray(NTP_PACKET_SIZE - 1)))
    }

    @Test
    fun shouldDecodeTheHeaderFields() {
        val leapIndicator = Random.nextInt(0, 4)
        val mode = Random.nextInt(0, 8)
        val stratum = Random.nextInt(0, 256)
        val reply = ntpReply(testNonce, randomInstant(), randomInstant(), leapIndicator, mode, stratum)

        val packet = decodeNtpPacket(reply)

        assertEquals(listOf(leapIndicator, mode, stratum), listOf(packet?.leapIndicator, packet?.mode, packet?.stratum))
    }

    @Test
    fun shouldDecodeTheOriginateTimestampBitForBit() {
        val reply = ntpReply(testNonce, randomInstant(), randomInstant())

        assertEquals(testNonce, decodeNtpPacket(reply)?.originate)
    }

    @Test
    fun shouldDecodeTheReceiveTimeToTheNanosecond() {
        val receiveTime = randomInstant()
        val reply = ntpReply(testNonce, receiveTime, randomInstant())

        val error = (decodeNtpPacket(reply)?.receiveTime ?: Instant.DISTANT_PAST) - receiveTime

        assertEquals(Duration.ZERO, error.absoluteValue.coerceAtLeast(timestampResolution) - timestampResolution)
    }

    @Test
    fun shouldDecodeTheTransmitTimeToTheNanosecond() {
        val transmitTime = randomInstant()
        val reply = ntpReply(testNonce, randomInstant(), transmitTime)

        val error = (decodeNtpPacket(reply)?.transmitTime ?: Instant.DISTANT_PAST) - transmitTime

        assertEquals(Duration.ZERO, error.absoluteValue.coerceAtLeast(timestampResolution) - timestampResolution)
    }

    @Test
    fun shouldDecodeRootDelayAndRootDispersion() {
        val rootDelay = randomDuration(max = 30.seconds)
        val rootDispersion = randomDuration(max = 30.seconds)
        val reply = ntpReply(
            originate = testNonce,
            receiveTime = randomInstant(),
            transmitTime = randomInstant(),
            rootDelay = rootDelay,
            rootDispersion = rootDispersion,
        )
        val packet = decodeNtpPacket(reply)

        val largestError = maxOf(
            ((packet?.rootDelay ?: Duration.INFINITE) - rootDelay).absoluteValue,
            ((packet?.rootDispersion ?: Duration.INFINITE) - rootDispersion).absoluteValue,
        )

        assertEquals(Duration.ZERO, largestError.coerceAtLeast(shortFormatResolution) - shortFormatResolution)
    }

    @Test
    fun shouldReadANegativeRootDelayAsItsSize() {
        val reply = ntpReply(testNonce, randomInstant(), randomInstant())
        reply.putInt(4, -(1 shl 16))

        assertEquals(1.seconds, decodeNtpPacket(reply)?.rootDelay)
    }

    @Test
    fun shouldReadATimestampWithItsTopBitSetAsEraZero() {
        // 0xE0000000 seconds after 1900 is in 2019.
        val timestamp = 0xE000_0000L shl 32
        val expected = Instant.fromEpochSeconds(0xE000_0000L - TEST_NTP_TO_UNIX_EPOCH_SECONDS)

        assertEquals(expected, ntpTimestampToInstant(timestamp))
    }

    @Test
    fun shouldReadATimestampWithItsTopBitClearAsEraOne() {
        // The seconds field wrapped to zero on 2036-02-07T06:28:16Z; one hour later it reads 3600.
        val timestamp = 3600L shl 32

        assertEquals(Instant.parse("2036-02-07T07:28:16Z"), ntpTimestampToInstant(timestamp))
    }

    @Test
    fun shouldReadTheLastSecondOfEraZeroAndTheFirstOfEraOneOneSecondApart() {
        val lastOfEraZero = ntpTimestampToInstant(0xFFFF_FFFFL shl 32)
        val firstOfEraOne = ntpTimestampToInstant(0L)

        assertEquals(1.seconds, firstOfEraOne - lastOfEraZero)
    }

    @Test
    fun shouldReadHalfTheFractionRangeAsHalfASecond() {
        val timestamp = (0xE000_0000L shl 32) or 0x8000_0000L

        assertEquals(500_000_000, ntpTimestampToInstant(timestamp).nanosecondsOfSecond)
    }
}
