package com.fsryan.util.timebasis.app

import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust
import com.fsryan.util.timebasis.FSTimeBasisResync
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.function
import com.fsryan.util.timebasis.ktor.client.timeBasisServer
import io.ktor.client.HttpClient
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The sources the sample can put into a clock, in the order the clock tries them. */
internal enum class SampleSourceKind(val label: String) {
    TimeBasisServer("Time basis server"),
    Sntp("SNTP"),
    TrustedTime("Android TrustedTime"),
    DeviceClock("Device clock, through a function source"),
}

/** How often the next clock syncs by itself, if at all. */
internal enum class SampleResync(val label: String, val resync: () -> FSTimeBasisResync?) {
    Off("Off: only when Sync is pressed", { null }),
    EveryMinute("Every minute", { FSTimeBasisResync(interval = 1.minutes, firstRetryDelay = 5.seconds) }),
    Every15Minutes("Every 15 minutes", { FSTimeBasisResync(interval = 15.minutes) }),
    Hourly("Every hour", { FSTimeBasisResync(interval = 1.hours) }),
}

/** What the next clock is created with. */
internal data class SampleSettings(
    val serverUrl: String,
    val ntpServers: String,
    val sourceKinds: Set<SampleSourceKind>,
    val trust: FSTimeBasisPersistenceTrust,
    val resync: SampleResync = SampleResync.Off,
)

/** The [SampleSourceKind]s this platform can build. */
internal fun SamplePlatform.availableSourceKinds(): List<SampleSourceKind> {
    return SampleSourceKind.entries.filter { kind ->
        when (kind) {
            SampleSourceKind.Sntp -> sntpSource != null
            SampleSourceKind.TrustedTime -> trustedTimeSource != null
            SampleSourceKind.TimeBasisServer, SampleSourceKind.DeviceClock -> true
        }
    }
}

/** The sources [settings] selects, in [SampleSourceKind] order. */
internal fun SamplePlatform.sources(settings: SampleSettings, client: HttpClient): List<FSTimeBasisSource> {
    val ntpServers = settings.ntpServers.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    return SampleSourceKind.entries.filter { it in settings.sourceKinds }.mapNotNull { kind ->
        when (kind) {
            SampleSourceKind.TimeBasisServer -> FSTimeBasisSource.timeBasisServer(
                id = "sample-server",
                client = client,
                url = settings.serverUrl.trim(),
            )
            SampleSourceKind.Sntp -> sntpSource?.invoke(ntpServers)
            SampleSourceKind.TrustedTime -> trustedTimeSource?.invoke()
            // Agrees with the device clock by construction: sync with it, change the device clock, and the clock's time
            // must not move until the next sync.
            SampleSourceKind.DeviceClock -> FSTimeBasisSource.function(id = "device-clock") { Clock.System.now() }
        }
    }
}
