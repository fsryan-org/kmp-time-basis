package com.fsryan.util.timebasis

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Duration
import kotlin.time.Duration.Companion.microseconds
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class FSTimeBasisSntpSourceTest {

    private val testUptimeSource = FSFakeTimeBasisUptimeSource()
    private val sentUptime = randomUptime()

    // What the true time is at uptime zero. Every honest server below tells the time on this line.
    private val trueTimeAtUptimeZero = randomInstant()
    private val rootDelay = 10.milliseconds
    private val rootDispersion = 20.milliseconds

    /**
     * A server whose clock is [clockError] off, with a symmetric network: each query in turn takes one of [roundTrips]
     * on the network, and the server holds it for [heldByServer].
     */
    private fun server(
        roundTrips: List<Duration>,
        clockError: Duration = Duration.ZERO,
        heldByServer: Duration = Duration.ZERO,
    ): FSFakeTimeBasisSntpServer {
        val remaining = roundTrips.toMutableList()
        return { request ->
            // Once the scripted round trips are used up, the server stops answering.
            val roundTrip = remaining.removeFirstOrNull() ?: throw serverDown()
            val receiveTime = trueTimeAtUptimeZero + sentUptime + roundTrip / 2 + clockError
            FSTimeBasisSntpExchange(
                reply = ntpReply(
                    originate = request.longAt(40),
                    receiveTime = receiveTime,
                    transmitTime = receiveTime + heldByServer,
                    rootDelay = rootDelay,
                    rootDispersion = rootDispersion,
                ),
                sentUptime = sentUptime,
                receivedUptime = sentUptime + roundTrip + heldByServer,
            )
        }
    }

    private fun serverDown() = FSTimeBasisSourceException(FSTimeBasisSyncFailureReason.Timeout, randomId())

    private fun failingServer(reason: FSTimeBasisSyncFailureReason): FSFakeTimeBasisSntpServer {
        return { throw FSTimeBasisSourceException(reason, randomId()) }
    }

    private fun source(
        servers: Map<String, FSFakeTimeBasisSntpServer>,
        samplesPerServer: Int = 1,
    ): FSTimeBasisSntpSourceImpl {
        val config = FSTimeBasisSntpConfig(
            port = NTP_PORT,
            samplesPerServer = samplesPerServer,
            queryTimeout = 2.seconds,
            maxRootDelay = 1.seconds,
            maxRootDispersion = 1.seconds,
        )
        val transport = FSFakeTimeBasisSntpTransport(servers)
        return FSTimeBasisSntpSourceImpl(randomId(), servers.keys.toList(), config, transport)
    }

    /**
     * How far [sample] is from the true time, rounded to the microsecond: the NTP wire format and halving odd durations
     * each lose up to a nanosecond.
     */
    private fun errorOf(sample: FSTimeBasisSample): Duration {
        val error = sample.time - (trueTimeAtUptimeZero + sample.uptime)
        return (error.inWholeNanoseconds + 500).floorDiv(1_000).microseconds
    }

    @Test
    fun shouldTellTheTrueTimeWhenTheNetworkIsSymmetric() = runTest {
        val roundTrip = randomDuration(max = 1.seconds)
        val held = randomDuration(max = 1.seconds)
        val source = source(mapOf("a" to server(listOf(roundTrip), heldByServer = held)))

        val sample = source.sample(testUptimeSource)

        assertEquals(Duration.ZERO, errorOf(sample))
    }

    @Test
    fun shouldAnchorTheSampleAtTheUptimeTheReplyArrived() = runTest {
        val roundTrip = randomDuration(max = 1.seconds)
        val source = source(mapOf("a" to server(listOf(roundTrip))))

        val sample = source.sample(testUptimeSource)

        assertEquals(sentUptime + roundTrip, sample.uptime)
    }

    @Test
    fun shouldBoundTheErrorByHalfTheRoundTripPlusTheRootDistance() = runTest {
        val shortest = randomDuration(max = 100.milliseconds)
        val servers = mapOf("a" to server(listOf(shortest + 30.milliseconds, shortest, shortest + 10.milliseconds)))
        val source = source(servers, samplesPerServer = 3)

        val sample = source.sample(testUptimeSource)

        // The shortest of the three round trips was kept; the root values lose up to 16 microseconds on the wire.
        val expected = shortest / 2 + rootDelay / 2 + rootDispersion
        assertEquals(0.0, (sample.errorBound - expected).inWholeMicroseconds.toDouble(), absoluteTolerance = 40.0)
    }

    @Test
    fun shouldAnswerWithTheMedianServerWhenOneOfThreeIsWrong() = runTest {
        val roundTrip = randomDuration(max = 100.milliseconds)
        val servers = mapOf(
            "early" to server(listOf(roundTrip), clockError = -randomDuration(max = 10.seconds)),
            "right" to server(listOf(roundTrip)),
            "late" to server(listOf(roundTrip), clockError = 1.seconds + randomDuration(max = 3600.seconds)),
        )

        val sample = source(servers).sample(testUptimeSource)

        assertEquals(Duration.ZERO, errorOf(sample))
    }

    @Test
    fun shouldAverageTheTwoMiddleServersWhenTheirNumberIsEven() = runTest {
        val roundTrip = randomDuration(max = 100.milliseconds)
        val clockError = 2.milliseconds * randomDuration(max = 1.seconds).inWholeMilliseconds.toInt()
        val servers = mapOf(
            "right" to server(listOf(roundTrip)),
            "wrong" to server(listOf(roundTrip), clockError = clockError),
        )

        val sample = source(servers).sample(testUptimeSource)

        assertEquals(clockError / 2, errorOf(sample))
    }

    @Test
    fun shouldLeaveOutAServerThatFails() = runTest {
        val servers = mapOf(
            "down" to failingServer(FSTimeBasisSyncFailureReason.Timeout),
            "up" to server(listOf(randomDuration(max = 100.milliseconds))),
        )

        val sample = source(servers).sample(testUptimeSource)

        assertEquals(Duration.ZERO, errorOf(sample))
    }

    @Test
    fun shouldLeaveOutAServerWhoseReplyDoesNotEchoTheNonce() = runTest {
        val spoofed: FSFakeTimeBasisSntpServer = { request ->
            val lie = Instant.DISTANT_FUTURE
            FSTimeBasisSntpExchange(ntpReply(request.longAt(40) + 1, lie, lie), sentUptime, sentUptime + 1.milliseconds)
        }
        val servers = mapOf("spoofed" to spoofed, "honest" to server(listOf(randomDuration(max = 100.milliseconds))))

        val sample = source(servers).sample(testUptimeSource)

        assertEquals(Duration.ZERO, errorOf(sample))
    }

    @Test
    fun shouldKeepAServersEarlierSamplesWhenALaterQueryFails() = runTest {
        val roundTrip = randomDuration(max = 100.milliseconds)
        // One round trip is scripted and three samples are asked for: the second query throws.
        val source = source(mapOf("a" to server(listOf(roundTrip))), samplesPerServer = 3)

        val sample = source.sample(testUptimeSource)

        assertEquals(Duration.ZERO, errorOf(sample))
    }

    @Test
    fun shouldFailWithTheFirstServersReasonWhenEveryServerFails() = runTest {
        val reason = FSTimeBasisSyncFailureReason.entries.random()
        val servers = mapOf("a" to failingServer(reason), "b" to failingServer(FSTimeBasisSyncFailureReason.Unknown))

        val failure = assertFailsWith<FSTimeBasisSourceException> { source(servers).sample(testUptimeSource) }

        assertEquals(reason, failure.reason)
    }

    @Test
    fun shouldNeverComputeANegativeRoundTripWhenTheServerClaimsToHaveHeldTheRequestLongerThanItTook() {
        val elapsed = randomDuration(max = 1.seconds)
        val receiveTime = randomInstant()

        val roundTrip = source(emptyMap()).roundTrip(
            sentUptime = sentUptime,
            receivedUptime = sentUptime + elapsed,
            serverReceiveTime = receiveTime,
            serverTransmitTime = receiveTime + elapsed + randomDuration(),
        )

        assertEquals(Duration.ZERO, roundTrip)
    }

    @Test
    fun shouldHaveNoMedianWhenThereAreNoSamples() {
        assertEquals(null, source(emptyMap()).medianSample(emptyList()))
    }
}
