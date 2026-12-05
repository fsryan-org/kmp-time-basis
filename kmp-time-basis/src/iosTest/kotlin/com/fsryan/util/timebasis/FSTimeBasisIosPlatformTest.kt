package com.fsryan.util.timebasis

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.toKString
import kotlinx.coroutines.runBlocking
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.posix.getenv
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class FSTimeBasisIosPlatformTest {

    @Test
    fun shouldReadAnUptimeThatDoesNotGoBackwards() {
        val first = FSTimeBasisUptimeSource.system().uptime()

        assertTrue(FSTimeBasisUptimeSource.system().uptime() >= first)
    }

    @Test
    fun shouldReportABootIdentifier() {
        assertNotNull(FSTimeBasisBootIdentifierSource.system().bootIdentifier())
    }

    @Test
    fun shouldReportTheSameBootIdentifierEveryTime() {
        val source = FSTimeBasisBootIdentifierSource.system()

        assertEquals(source.bootIdentifier(), source.bootIdentifier())
    }

    @Test
    fun shouldReadBackWhatWasWritten() = runBlocking {
        val storage = FSTimeBasisStorage.system(key = randomId())
        val value = randomId()

        storage.write(value)

        assertEquals(value, storage.read())
        storage.clear()
    }

    @Test
    fun shouldReadNothingAfterClearing() = runBlocking {
        val storage = FSTimeBasisStorage.system(key = randomId())
        storage.write(randomId())

        storage.clear()

        assertEquals(null, storage.read())
    }

    @Test
    fun shouldReadTheLastValueWhenWrittenTwice() = runBlocking {
        val storage = FSTimeBasisStorage.system(key = randomId())
        val last = randomId()
        storage.write(randomId())

        storage.write(last)

        assertEquals(last, storage.read())
        storage.clear()
    }

    @Test
    fun shouldMarkTheFileAndItsDirectoryToBeLeftOutOfBackups() = runBlocking {
        val key = randomId()
        FSTimeBasisStorage.system(key = key).write(randomId())
        val applicationSupport = assertNotNull(
            NSFileManager.defaultManager.URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask).first()
                as? NSURL,
        )
        val directory = assertNotNull(applicationSupport.URLByAppendingPathComponent(STORAGE_DIRECTORY_NAME))
        val file = assertNotNull(directory.URLByAppendingPathComponent(storageFileName(key)))

        assertEquals(listOf(true, true), listOf(directory, file).map { it.isExcludedFromBackup() })
        FSTimeBasisStorage.system(key = key).clear()
    }

    @Test
    fun shouldFailWithNetworkWhenTheHostDoesNotResolve() = runBlocking {
        val source = FSTimeBasisSource.sntp(servers = listOf("no-such-host.invalid"), queryTimeout = 500.milliseconds)

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(FSTimeBasisUptimeSource.system()) }

        assertEquals(FSTimeBasisSyncFailureReason.Network, failure.reason)
    }

    @Test
    fun shouldFailWithTimeoutWhenNothingAnswers() = runBlocking {
        // Nothing listens on this loopback port, and an unanswered UDP datagram looks like silence.
        val source = FSTimeBasisSource.sntp(servers = listOf("127.0.0.1"), port = 9, queryTimeout = 300.milliseconds)

        val failure = assertFailsWith<FSTimeBasisSourceException> { source.sample(FSTimeBasisUptimeSource.system()) }

        val isSilence = when (failure.reason) {
            FSTimeBasisSyncFailureReason.Timeout,
            FSTimeBasisSyncFailureReason.Network -> true
            else -> false
        }
        assertTrue(isSilence, "expected a timeout or a network failure, but was ${failure.reason}")
    }

    /**
     * The integration test against public NTP servers, through the POSIX socket transport. It needs the network, so it
     * runs only when the environment variable `KMP_TIME_BASIS_LIVE_TESTS` is `true`; for the simulator, set
     * `SIMCTL_CHILD_KMP_TIME_BASIS_LIVE_TESTS`.
     *
     * The servers are Cloudflare's by address, not by name: Gradle runs simulator tests with `simctl spawn
     * --standalone`, where no resolver service is running and only names in the hosts file resolve.
     */
    @OptIn(ExperimentalForeignApi::class)
    @Test
    fun shouldAgreeWithTheSystemClockToWithinAMinuteWhenAskingPublicServers() = runBlocking {
        if (getenv("KMP_TIME_BASIS_LIVE_TESTS")?.toKString() != "true") {
            return@runBlocking
        }
        val source = FSTimeBasisSource.sntp(servers = listOf("162.159.200.1", "162.159.200.123"))

        val sample = source.sample(FSTimeBasisUptimeSource.system())

        val now = sample.time + (FSTimeBasisUptimeSource.system().uptime() - sample.uptime)
        val systemTime = Clock.System.now()
        assertTrue((now - systemTime).absoluteValue < 60.seconds, "SNTP says $now, the system clock $systemTime")
    }
}

/** Reads `NSURLIsExcludedFromBackupKey` afresh, not from the URL's cache of resource values. */
@OptIn(ExperimentalForeignApi::class)
private fun NSURL.isExcludedFromBackup(): Boolean? {
    removeCachedResourceValueForKey(NSURLIsExcludedFromBackupKey)
    val values = resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), error = null)
    return (values?.get(NSURLIsExcludedFromBackupKey) as? NSNumber)?.boolValue
}
