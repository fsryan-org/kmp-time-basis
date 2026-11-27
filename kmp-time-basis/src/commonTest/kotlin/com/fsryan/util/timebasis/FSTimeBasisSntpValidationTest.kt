package com.fsryan.util.timebasis

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration.Companion.milliseconds

class FSTimeBasisSntpValidationTest {

    private val testNonce = Random.nextLong()
    private val testServer = randomId()
    private val testReceiveTime = randomInstant()
    private val testTransmitTime = randomInstant()
    private val testSource = FSTimeBasisSntpSourceImpl(
        id = randomId(),
        servers = listOf(testServer),
        config = testSntpConfig,
        transport = FSFakeTimeBasisSntpTransport(emptyMap()),
    )

    private fun reasonForRejecting(reply: ByteArray): FSTimeBasisSyncFailureReason {
        val failure = assertFailsWith<FSTimeBasisSourceException> {
            testSource.validatedNtpReply(reply, nonce = testNonce, server = testServer)
        }
        return failure.reason
    }

    @Test
    fun shouldAcceptAReplyThatBreaksNoRule() {
        val reply = ntpReply(testNonce, testReceiveTime, testTransmitTime)

        val packet = testSource.validatedNtpReply(reply, nonce = testNonce, server = testServer)

        assertEquals(testTransmitTime.throughNtp(), packet.transmitTime)
    }

    @Test
    fun shouldAcceptAReplyAtTheRootLimits() {
        val reply = ntpReply(
            originate = testNonce,
            receiveTime = testReceiveTime,
            transmitTime = testTransmitTime,
            rootDelay = testSntpConfig.maxRootDelay,
            rootDispersion = testSntpConfig.maxRootDispersion,
        )

        val packet = testSource.validatedNtpReply(reply, nonce = testNonce, server = testServer)

        assertEquals(testSntpConfig.maxRootDelay, packet.rootDelay)
    }

    @Test
    fun shouldRejectAReplyThatIsTooShort() {
        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, reasonForRejecting(ByteArray(NTP_PACKET_SIZE - 1)))
    }

    @Test
    fun shouldRejectAReplyThatIsNotInServerMode() {
        // Every mode but 4 (server): 0 to 3 and 5 to 7.
        val mode = (Random.nextInt(0, 7) + 5) % 8
        val reply = ntpReply(testNonce, testReceiveTime, testTransmitTime, mode = mode)

        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, reasonForRejecting(reply))
    }

    @Test
    fun shouldRejectAReplyWhoseLeapIndicatorSaysUnsynchronized() {
        val reply = ntpReply(testNonce, testReceiveTime, testTransmitTime, leapIndicator = 3)

        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, reasonForRejecting(reply))
    }

    @Test
    fun shouldReportAKissOfDeathAsUnavailable() {
        val reply = ntpReply(testNonce, testReceiveTime, testTransmitTime, stratum = 0)

        assertEquals(FSTimeBasisSyncFailureReason.Unavailable, reasonForRejecting(reply))
    }

    @Test
    fun shouldRejectAReplyWithStratumSixteenOrAbove() {
        val reply = ntpReply(testNonce, testReceiveTime, testTransmitTime, stratum = Random.nextInt(16, 256))

        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, reasonForRejecting(reply))
    }

    @Test
    fun shouldRejectAReplyThatDoesNotEchoTheNonce() {
        val reply = ntpReply(testNonce + 1, testReceiveTime, testTransmitTime)

        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, reasonForRejecting(reply))
    }

    @Test
    fun shouldRejectAReplyWithoutATransmitTimestamp() {
        val reply = ntpReply(testNonce, testReceiveTime, testTransmitTime, transmitTimestamp = 0L)

        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, reasonForRejecting(reply))
    }

    @Test
    fun shouldRejectAReplyWhoseRootDelayExceedsTheLimit() {
        val rootDelay = testSntpConfig.maxRootDelay + 1.milliseconds
        val reply = ntpReply(testNonce, testReceiveTime, testTransmitTime, rootDelay = rootDelay)

        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, reasonForRejecting(reply))
    }

    @Test
    fun shouldRejectAReplyWhoseRootDispersionExceedsTheLimit() {
        val rootDispersion = testSntpConfig.maxRootDispersion + 1.milliseconds
        val reply = ntpReply(testNonce, testReceiveTime, testTransmitTime, rootDispersion = rootDispersion)

        assertEquals(FSTimeBasisSyncFailureReason.InvalidResponse, reasonForRejecting(reply))
    }
}
