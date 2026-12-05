package com.fsryan.util.timebasis

import androidx.startup.AppInitializer
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.turbine.test
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

/** Runs on a device, against its uptime counter, its boot count and the file store in `noBackupFilesDir`. */
class FSTimeBasisAndroidPlatformTest {

    private val testKey = randomId()
    private val testTime = randomInstant()
    private val networkSource = FSFakeTimeBasisSource {
        FSTimeBasisSample(time = testTime, uptime = it.uptime(), errorBound = randomDuration(max = 500.milliseconds))
    }

    @BeforeTest
    fun registerInitializer() {
        // The library's manifest registers nothing, so the test does what an application's manifest entry would.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        AppInitializer.getInstance(context).initializeComponent(FSTimeBasisAndroidStartupInitializer::class.java)
    }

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
        val storage = FSTimeBasisStorage.system(key = testKey)
        val value = randomId()

        storage.write(value)

        assertEquals(value, storage.read())
        storage.clear()
    }

    @Test
    fun shouldReadNothingAfterClearing() = runBlocking {
        val storage = FSTimeBasisStorage.system(key = testKey)
        storage.write(randomId())

        storage.clear()

        assertNull(storage.read())
    }

    @Test
    fun shouldReadTheLastValueWhenWrittenTwice() = runBlocking {
        val storage = FSTimeBasisStorage.system(key = testKey)
        val last = randomId()
        storage.write(randomId())

        storage.write(last)

        assertEquals(last, storage.read())
        storage.clear()
    }

    @Test
    fun shouldKeepTheValueInTheDirectoryThatIsNeverBackedUp() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val value = randomId()
        FSTimeBasisStorage.system(key = testKey).write(value)

        val file = File(File(context.noBackupFilesDir, STORAGE_DIRECTORY_NAME), storageFileName(testKey))

        assertEquals(value, file.readText())
        FSTimeBasisStorage.system(key = testKey).clear()
    }

    @Test
    fun shouldRestoreTheBasisOnTheSameUptimeWhenTheNextClockIsCreatedDuringTheSameBoot() = runTest {
        val firstClock = FSTimeBasisClockImpl(
            sources = listOf(networkSource),
            uptimeSource = FSTimeBasisUptimeSource.system(),
            systemClock = Clock.System,
            persistence = FSTimeBasisPersistence.system(key = testKey),
            scope = backgroundScope,
        )
        firstClock.basis.test {
            skipItems(1) // null: never synced
            firstClock.sync()
            assertNotNull(awaitItem(), "the first clock must have synced for this test to mean anything")
        }

        val nextClock = FSTimeBasisClockImpl(
            sources = listOf(networkSource),
            uptimeSource = FSTimeBasisUptimeSource.system(),
            systemClock = Clock.System,
            persistence = FSTimeBasisPersistence.system(key = testKey),
            scope = backgroundScope,
        )

        assertEquals(FSTimeBasisOrigin.RestoredOnSameUptime, nextClock.basis.value?.origin)
        FSTimeBasisStorage.system(key = testKey).clear()
    }
}
