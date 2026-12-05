package com.fsryan.util.timebasis.app

import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust
import com.fsryan.util.timebasis.FSTimeBasisResync
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.function
import com.fsryan.util.timebasis.ktor.client.timeBasisServer
import io.ktor.client.HttpClient
import kotlin.time.Clock
import kotlin.time.Duration

/** The sources the sample can put into a clock, in the order the clock tries them. */
internal enum class SampleSourceKind(val label: String) {
    TimeBasisServer("Time basis server"),
    Sntp("SNTP"),
    TrustedTime("Android TrustedTime"),
    DeviceClock("Device clock, through a function source"),
}

/**
 * What the next clock is created with. The re-sync durations are text as typed, in Kotlin's duration format (`90s`,
 * `15m`, `1h 30m`), and are read only when [resyncs] is on.
 */
internal data class SampleSettings(
    val serverUrl: String,
    val ntpServers: String,
    val sourceKinds: Set<SampleSourceKind>,
    val trust: FSTimeBasisPersistenceTrust,
    val resyncs: Boolean = false,
    val resyncInterval: String = "1m",
    val resyncFirstRetryDelay: String = "5s",
)

/**
 * The re-sync the next clock is created with, or `null` when it syncs only when Sync is pressed.
 *
 * @throws IllegalArgumentException if a duration cannot be read, or if [FSTimeBasisResync] rejects it
 */
internal fun SampleSettings.resync(): FSTimeBasisResync? {
    if (!resyncs) {
        return null
    }
    return FSTimeBasisResync(
        interval = parseSampleDuration("The re-sync interval", resyncInterval),
        firstRetryDelay = parseSampleDuration("The first retry delay", resyncFirstRetryDelay),
    )
}

private fun parseSampleDuration(name: String, text: String): Duration {
    return requireNotNull(Duration.parseOrNull(text.trim())) {
        "$name, \"$text\", is not a duration such as 90s, 15m or 1h"
    }
}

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
