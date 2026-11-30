package com.fsryan.util.timebasis.android.trustedtime

import androidx.startup.AppInitializer
import androidx.test.platform.app.InstrumentationRegistry
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.FSTimeBasisSourceException
import com.fsryan.util.timebasis.FSTimeBasisSyncFailureReason
import com.fsryan.util.timebasis.FSTimeBasisUptimeSource
import com.fsryan.util.timebasis.system
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes

/** Runs on a device, against the Google Play services it has, whatever their version. */
class FSTimeBasisTrustedTimePlayServicesTest {

    @BeforeTest
    fun registerInitializer() {
        // The library's manifest registers nothing, so the test does what an application's manifest entry would.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        AppInitializer.getInstance(context)
            .initializeComponent(FSTimeBasisTrustedTimeAndroidStartupInitializer::class.java)
    }

    @Test
    fun shouldTellATimeNearTheSystemClockOrFailOverAsUnavailableWhenAskingPlayServices() = runBlocking {
        val uptimeSource = FSTimeBasisUptimeSource.system()

        // Which of the two happens depends on the device's Play services; both are what the source promises.
        val outcome = try {
            val sample = FSTimeBasisSource.trustedTime().sample(uptimeSource)
            val now = sample.time + (uptimeSource.uptime() - sample.uptime)
            if ((now - Clock.System.now()).absoluteValue < 1.minutes) "a time near the system clock" else "$now"
        } catch (e: FSTimeBasisSourceException) {
            if (e.reason == FSTimeBasisSyncFailureReason.Unavailable) "unavailable" else "${e.reason}: ${e.message}"
        }

        assertTrue(outcome == "a time near the system clock" || outcome == "unavailable", "the source gave $outcome")
    }
}
