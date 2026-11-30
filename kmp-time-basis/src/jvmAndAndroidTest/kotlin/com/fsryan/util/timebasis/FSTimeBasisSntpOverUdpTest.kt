package com.fsryan.util.timebasis

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * Drives the real `DatagramSocket` transport, which the JVM and Android share: against an NTP server on the loopback
 * interface, and live. It runs on the JVM and on an Android device.
 */
class FSTimeBasisSntpOverUdpTest {

    // 127.0.0.1 by number: InetAddress.getLoopbackAddress() is 127.0.0.1 on the JVM but ::1 on Android.
    private val serverSocket = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))

    // The local server tells this time, far from the system clock, at the moment each request arrives.
    private val serverTime = randomInstant()

    @AfterTest
    fun closeServer() {
        serverSocket.close()
    }

    /** Answers every request with [serverTime] until the socket is closed. */
    private fun startServer() {
        thread(isDaemon = true) {
            val request = DatagramPacket(ByteArray(NTP_PACKET_SIZE), NTP_PACKET_SIZE)
            while (!serverSocket.isClosed) {
                try {
                    serverSocket.receive(request)
                    val reply = ntpReply(request.data.longAt(40), receiveTime = serverTime, transmitTime = serverTime)
                    serverSocket.send(DatagramPacket(reply, reply.size, request.socketAddress))
                } catch (_: java.io.IOException) {
                    return@thread
                }
            }
        }
    }

    private fun localSource(host: String = "127.0.0.1") = FSTimeBasisSource.sntp(
        servers = listOf(host),
        port = serverSocket.localPort,
        queryTimeout = 500.milliseconds,
    )

    @Test
    fun shouldTellTheServersTimeWhenTheServerAnswers() = runBlocking<Unit> {
        startServer()

        val sample = localSource().sample(FSTimeBasisUptimeSource.system())

        // Loopback round trips are far below the 50 milliseconds allowed here.
        assertEquals(0.0, (sample.time - serverTime).inWholeMilliseconds.toDouble(), absoluteTolerance = 50.0)
    }

    @Test
    fun shouldResolveAHostNameToAnAddressThatAnswers() = runBlocking<Unit> {
        startServer()

        // "localhost" may resolve to ::1 first, where nothing listens; the IPv4 address then answers.
        val sample = localSource(host = "localhost").sample(FSTimeBasisUptimeSource.system())

        assertEquals(0.0, (sample.time - serverTime).inWholeMilliseconds.toDouble(), absoluteTolerance = 50.0)
    }

    @Test
    fun shouldFailWithTimeoutWhenTheServerDoesNotAnswer() = runBlocking<Unit> {
        // The socket is bound but nothing reads it.
        val source = localSource()

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(FSTimeBasisUptimeSource.system()) }

        assertEquals(FSTimeBasisSyncFailureReason.Timeout, failure.reason)
    }

    @Test
    fun shouldFailWithNetworkWhenTheHostDoesNotResolve() = runBlocking<Unit> {
        val source = localSource(host = "no-such-host.invalid")

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(FSTimeBasisUptimeSource.system()) }

        assertEquals(FSTimeBasisSyncFailureReason.Network, failure.reason)
    }

    @Test
    fun shouldStopWaitingWhenCancelled() = runBlocking<Unit> {
        val port = serverSocket.localPort
        val source = FSTimeBasisSource.sntp(listOf("127.0.0.1"), port = port, queryTimeout = 60.seconds)
        val sampling = async(Dispatchers.Default) { source.sample(FSTimeBasisUptimeSource.system()) }
        delay(200.milliseconds)

        sampling.cancel()

        // Without cancellation support this would wait out the 60 second query timeout.
        assertFailsWith<CancellationException> { withTimeout(5.seconds) { sampling.await() } }
    }

    /**
     * The integration test against public NTP servers. It needs the network, so it runs only when the environment
     * variable `KMP_TIME_BASIS_LIVE_TESTS` is `true`.
     */
    @Test
    fun shouldAgreeWithTheSystemClockToWithinAMinuteWhenAskingPublicServers() = runBlocking<Unit> {
        assumeTrue(System.getenv("KMP_TIME_BASIS_LIVE_TESTS") == "true")
        val source = FSTimeBasisSource.sntp(servers = listOf("time.cloudflare.com", "time.apple.com", "pool.ntp.org"))

        val sample = source.sample(FSTimeBasisUptimeSource.system())

        val now: Instant = sample.time + (FSTimeBasisUptimeSource.system().uptime() - sample.uptime)
        val systemTime = Clock.System.now()
        assertTrue((now - systemTime).absoluteValue < 60.seconds, "SNTP says $now, the system clock $systemTime")
    }
}
