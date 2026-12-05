package com.fsryan.util.timebasis.app

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.runComposeUiTest
import com.fsryan.util.timebasis.FSTimeBasisOrigin
import com.fsryan.util.timebasis.FSTimeBasisPersistence
import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.FSTimeBasisStorage
import kotlin.test.Test

private const val WAIT_MILLIS = 10_000L

@OptIn(ExperimentalTestApi::class)
class SampleAppTest {

    @Test
    fun shouldShowASyncedBasisWhenSyncedWithTheDeviceClockSource() = runComposeUiTest {
        setContent { SampleApp(platform = FakeSamplePlatform(FakeStorage())) }
        createClockOnTheDeviceClockSource()

        clickOn("Sync")

        waitForText(FSTimeBasisOrigin.Synced.name)
        onNodeWithText("device-clock (Function)").assertExists()
        onNodeWithText("not synced").assertDoesNotExist()
    }

    @Test
    fun shouldRestoreTheStoredBasisWhenTheClockIsCreatedAgain() = runComposeUiTest {
        val storage = FakeStorage()
        setContent { SampleApp(platform = FakeSamplePlatform(storage)) }
        createClockOnTheDeviceClockSource()
        clickOn("Sync")
        waitUntil(timeoutMillis = WAIT_MILLIS) { storage.value != null }

        clickOn("Create clock")

        waitForText(FSTimeBasisOrigin.RestoredOnSameUptime.name)
    }

    @Test
    fun shouldShowNoBasisWhenTheClockIsCreatedAgainAfterTheStoreIsCleared() = runComposeUiTest {
        val storage = FakeStorage()
        setContent { SampleApp(platform = FakeSamplePlatform(storage)) }
        createClockOnTheDeviceClockSource()
        clickOn("Sync")
        waitUntil(timeoutMillis = WAIT_MILLIS) { storage.value != null }
        clickOn("Clear stored basis")
        waitUntil(timeoutMillis = WAIT_MILLIS) { storage.value == null }

        clickOn("Create clock")

        waitForText("not synced")
        onNodeWithText(FSTimeBasisOrigin.RestoredOnSameUptime.name).assertDoesNotExist()
    }

    @Test
    fun shouldSyncWithoutSyncBeingPressedWhenTheClockReSyncsByItself() = runComposeUiTest {
        setContent { SampleApp(platform = FakeSamplePlatform(FakeStorage())) }
        clickOn("Re-sync by itself")

        createClockOnTheDeviceClockSource()

        waitForText(FSTimeBasisOrigin.Synced.name)
    }

    @Test
    fun shouldListTheSyncAsDoneByItselfWhenTheClockReSyncsByItself() = runComposeUiTest {
        setContent { SampleApp(platform = FakeSamplePlatform(FakeStorage())) }
        clickOn("Re-sync by itself")

        createClockOnTheDeviceClockSource()

        waitForText(SampleSyncTrigger.ByItself.label, substring = true)
    }

    @Test
    fun shouldListTheSyncAsPressedWhenSyncIsPressed() = runComposeUiTest {
        setContent { SampleApp(platform = FakeSamplePlatform(FakeStorage())) }
        createClockOnTheDeviceClockSource()

        clickOn("Sync")

        waitForText(SampleSyncTrigger.SyncPressed.label, substring = true)
    }

    @Test
    fun shouldShowTheNextSyncAsAnIntervalAwayWhenTheClockHasJustSyncedByItself() = runComposeUiTest {
        setContent { SampleApp(platform = FakeSamplePlatform(FakeStorage())) }
        clickOn("Re-sync by itself")
        onNodeWithText("Re-sync interval", substring = true).performTextReplacement("2h")

        createClockOnTheDeviceClockSource()

        waitForText("in 1h 59m", substring = true)
    }

    @Test
    fun shouldShowWhyTheClockWasNotCreatedWhenTheIntervalIsShorterThanAMinute() = runComposeUiTest {
        setContent { SampleApp(platform = FakeSamplePlatform(FakeStorage())) }
        clickOn("Re-sync by itself")
        onNodeWithText("Re-sync interval", substring = true).performTextReplacement("30s")

        createClockOnTheDeviceClockSource()

        waitForText("The resync interval must be at least 1m", substring = true)
    }

    @Test
    fun shouldShowWhyTheClockWasNotCreatedWhenTheIntervalIsNotADuration() = runComposeUiTest {
        setContent { SampleApp(platform = FakeSamplePlatform(FakeStorage())) }
        clickOn("Re-sync by itself")
        onNodeWithText("Re-sync interval", substring = true).performTextReplacement("soon")

        createClockOnTheDeviceClockSource()

        waitForText("is not a duration", substring = true)
    }

    private fun ComposeUiTest.createClockOnTheDeviceClockSource() {
        clickOn(SampleSourceKind.TimeBasisServer.label)
        clickOn(SampleSourceKind.DeviceClock.label)
        clickOn("Create clock")
    }

    private fun ComposeUiTest.clickOn(text: String) {
        onNodeWithText(text).performScrollTo().performClick()
        waitForIdle()
    }

    private fun ComposeUiTest.waitForText(text: String, substring: Boolean = false) {
        waitUntil(timeoutMillis = WAIT_MILLIS) {
            onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().isNotEmpty()
        }
    }
}

/** A platform with no sources of its own, whose store is [storage] and whose boot never changes. */
private class FakeSamplePlatform(private val storage: FakeStorage): SamplePlatform {
    override val name: String = "a test"
    override val defaultServerUrl: String = "http://localhost:8090/time-basis"
    override val sntpSource: ((servers: List<String>) -> FSTimeBasisSource)? = null
    override val trustedTimeSource: (() -> FSTimeBasisSource)? = null

    override val persistence: ((trust: FSTimeBasisPersistenceTrust) -> FSTimeBasisPersistence)? = { trust ->
        FSTimeBasisPersistence(storage = storage, trust = trust, bootIdentifierSource = { "boot" })
    }
}

private class FakeStorage: FSTimeBasisStorage {
    @Volatile
    var value: String? = null
        private set

    override suspend fun read(): String? = value

    override suspend fun write(value: String) {
        this.value = value
    }

    override suspend fun clear() {
        value = null
    }
}
