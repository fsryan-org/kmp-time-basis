package com.fsryan.util.timebasis.web.demo.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.fsryan.util.timebasis.FSTimeBasis
import com.fsryan.util.timebasis.FSTimeBasisClock
import com.fsryan.util.timebasis.FSTimeBasisResync
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.FSTimeBasisSyncStatus
import com.fsryan.util.timebasis.FSTimeBasisUptimeSource
import com.fsryan.util.timebasis.function
import com.fsryan.util.timebasis.ktor.client.timeBasisServer
import com.fsryan.util.timebasis.system
import com.varabyte.kobweb.compose.css.FontWeight
import com.varabyte.kobweb.compose.foundation.layout.Column
import com.varabyte.kobweb.compose.foundation.layout.Row
import com.varabyte.kobweb.compose.ui.Modifier
import com.varabyte.kobweb.compose.ui.modifiers.fontWeight
import com.varabyte.kobweb.compose.ui.modifiers.gap
import com.varabyte.kobweb.compose.ui.modifiers.padding
import com.varabyte.kobweb.core.Page
import com.varabyte.kobweb.silk.components.forms.Button
import com.varabyte.kobweb.silk.components.text.SpanText
import io.ktor.client.HttpClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.size
import org.jetbrains.compose.web.css.cssRem
import org.jetbrains.compose.web.dom.CheckboxInput
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Label
import org.jetbrains.compose.web.dom.Text
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private const val DEFAULT_SERVER_URL = "http://localhost:8090/time-basis"
private const val URL_FIELD_SIZE = 48
private const val HISTORY_SIZE = 50

/**
 * The whole sample: pick the sources, create a clock, and watch its time against the browser's. The library keeps no
 * basis in a browser, so every page load starts unsynced. It is the JS twin of the Compose sample in :appShared.
 */
@Page
@Composable
fun HomePage() {
    val client = remember { HttpClient() }
    DisposableEffect(client) {
        onDispose { client.close() }
    }
    var serverUrl by remember { mutableStateOf(DEFAULT_SERVER_URL) }
    var useServer by remember { mutableStateOf(true) }
    var useDeviceClock by remember { mutableStateOf(false) }
    var resyncs by remember { mutableStateOf(false) }
    var resyncInterval by remember { mutableStateOf("1m") }
    var resyncFirstRetryDelay by remember { mutableStateOf("5s") }
    var clock by remember { mutableStateOf<DemoClock?>(null) }
    var createError by remember { mutableStateOf<String?>(null) }
    val currentClock = clock
    DisposableEffect(currentClock) {
        onDispose { currentClock?.clock?.dispose() }
    }

    Column(Modifier.padding(1.cssRem).gap(1.cssRem)) {
        H1 { Text("kmp-time-basis on Kotlin/JS") }
        Column(Modifier.gap(0.5.cssRem)) {
            LabeledCheckbox("Time basis server", useServer) { useServer = it }
            Input(InputType.Url) {
                value(serverUrl)
                size(URL_FIELD_SIZE)
                onInput { serverUrl = it.value }
            }
            LabeledCheckbox("Device clock, through a function source", useDeviceClock) { useDeviceClock = it }
            LabeledCheckbox("Re-sync by itself", resyncs) { resyncs = it }
            if (resyncs) {
                LabeledInput("Re-sync interval, at least 1m, such as 1m, 15m or 1h", resyncInterval) {
                    resyncInterval = it
                }
                LabeledInput("First retry after a failed sync, doubling after each one", resyncFirstRetryDelay) {
                    resyncFirstRetryDelay = it
                }
            }
        }
        Button(
            onClick = {
                val sources = sources(client, serverUrl.trim(), useServer, useDeviceClock)
                try {
                    val resync = if (resyncs) {
                        FSTimeBasisResync(
                            interval = parseDuration("The re-sync interval", resyncInterval),
                            firstRetryDelay = parseDuration("The first retry delay", resyncFirstRetryDelay),
                        )
                    } else {
                        null
                    }
                    clock = DemoClock(FSTimeBasisClock(sources = sources, resync = resync), resync)
                    createError = null
                } catch (e: IllegalArgumentException) {
                    createError = e.message ?: "The clock could not be created."
                }
            },
        ) {
            Text("Create clock")
        }
        createError?.let { SpanText(it) }
        if (currentClock != null) {
            ClockPanel(currentClock.clock, currentClock.resync)
        }
    }
}

/** A clock and the re-sync it was created with, or `null` when it syncs only when Sync is pressed. */
private class DemoClock(val clock: FSTimeBasisClock, val resync: FSTimeBasisResync?)

/** Who started what a [DemoSyncEvent] records. */
private enum class DemoSyncTrigger(val label: String) {
    SyncPressed("Sync pressed"),
    ByItself("by itself"),
}

/** One thing the clock did: a new basis or a failed sync, at the uptime when the page saw it. */
private class DemoSyncEvent(val atUptime: Duration, val trigger: DemoSyncTrigger, val outcome: String)

private fun parseDuration(name: String, text: String): Duration {
    return requireNotNull(Duration.parseOrNull(text.trim())) {
        "$name, \"$text\", is not a duration such as 90s, 15m or 1h"
    }
}

private fun sources(
    client: HttpClient,
    serverUrl: String,
    useServer: Boolean,
    useDeviceClock: Boolean,
): List<FSTimeBasisSource> {
    val server = FSTimeBasisSource.timeBasisServer(id = "sample-server", client = client, url = serverUrl)
    // Agrees with the device clock by construction: sync with it, change the device clock, and the clock's time must
    // not move until the next sync.
    val deviceClock = FSTimeBasisSource.function(id = "device-clock") { Clock.System.now() }
    return listOfNotNull(server.takeIf { useServer }, deviceClock.takeIf { useDeviceClock })
}

@Composable
private fun LabeledCheckbox(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Label {
        CheckboxInput(checked) {
            onChange { onCheckedChange(it.value) }
        }
        Text(" $label")
    }
}

@Composable
private fun LabeledInput(label: String, value: String, onValueChange: (String) -> Unit) {
    Label {
        Text("$label ")
        Input(InputType.Text) {
            value(value)
            onInput { onValueChange(it.value) }
        }
    }
}

@Composable
private fun ClockPanel(clock: FSTimeBasisClock, resync: FSTimeBasisResync?) {
    val basis by clock.basis.collectAsState()
    val syncStatus by clock.syncStatus.collectAsState()
    val uptimeSource = remember { FSTimeBasisUptimeSource.system() }
    var systemTime by remember { mutableStateOf(Clock.System.now()) }
    var uptime by remember { mutableStateOf(uptimeSource.uptime()) }
    LaunchedEffect(uptimeSource) {
        while (true) {
            systemTime = Clock.System.now()
            uptime = uptimeSource.uptime()
            delay(100.milliseconds)
        }
    }
    val synced = basis?.timeAtUptime(uptime)

    // Every new basis and every failure goes in the history. Pressing Sync marks the next entry, so that what the clock
    // did by itself stands out.
    var history by remember(clock) { mutableStateOf(emptyList<DemoSyncEvent>()) }
    var syncPressed by remember(clock) { mutableStateOf(false) }
    LaunchedEffect(clock) {
        fun record(outcome: String) {
            val trigger = if (syncPressed) DemoSyncTrigger.SyncPressed else DemoSyncTrigger.ByItself
            history = (listOf(DemoSyncEvent(uptimeSource.uptime(), trigger, outcome)) + history).take(HISTORY_SIZE)
            syncPressed = false
        }
        launch {
            clock.basis.filterNotNull().collect { record("Synced from ${it.sourceId}, error bound ${it.errorBound}") }
        }
        clock.syncStatus.filterIsInstance<FSTimeBasisSyncStatus.Failed>().collect { failed ->
            record("Failed: " + failed.failures.joinToString { "${it.sourceId} ${it.reason}" })
        }
    }

    Column(Modifier.gap(0.75.cssRem)) {
        Button(
            onClick = {
                syncPressed = true
                clock.sync()
            },
            enabled = syncStatus != FSTimeBasisSyncStatus.InProgress,
        ) {
            Text("Sync")
        }
        LabeledValue("Synced time", synced?.toString() ?: "not synced")
        LabeledValue("Device time", systemTime.toString())
        LabeledValue("Synced minus device", synced?.let { (it - systemTime).toString() } ?: "-")
        LabeledValue("Uptime", uptime.toString())
        SyncStatusValues(syncStatus)
        ResyncValues(resync, basis, syncStatus, uptime)
        BasisValues(basis)
        SyncHistory(history)
    }
}

@Composable
private fun ResyncValues(
    resync: FSTimeBasisResync?,
    basis: FSTimeBasis?,
    syncStatus: FSTimeBasisSyncStatus,
    uptime: Duration,
) {
    if (resync == null) {
        LabeledValue("Next sync", "only when Sync is pressed")
    } else {
        LabeledValue("Re-sync interval", resync.interval.toString())
        // The clock checks at least once a minute, so a sync that is due starts within about a minute.
        val nextSync = when {
            syncStatus == FSTimeBasisSyncStatus.InProgress -> "now, in progress"
            syncStatus is FSTimeBasisSyncStatus.Failed -> {
                "retrying, ${resync.firstRetryDelay} after the first failure, doubling up to ${resync.maxRetryDelay}"
            }
            basis == null -> "due now"
            else -> {
                val remaining = basis.uptimeAtSync + resync.interval - uptime
                if (remaining.isPositive()) "in ${remaining.inWholeSeconds.seconds}" else "due now"
            }
        }
        LabeledValue("Next sync", nextSync)
    }
    basis?.let { LabeledValue("Since last sync", (uptime - it.uptimeAtSync).inWholeSeconds.seconds.toString()) }
}

@Composable
private fun SyncHistory(history: List<DemoSyncEvent>) {
    SpanText("Sync history, newest first, at uptime", Modifier.fontWeight(FontWeight.Bold))
    if (history.isEmpty()) {
        SpanText("nothing yet")
    }
    history.forEach { event ->
        LabeledValue("${event.atUptime.inWholeSeconds.seconds}, ${event.trigger.label}", event.outcome)
    }
}

@Composable
private fun SyncStatusValues(syncStatus: FSTimeBasisSyncStatus) {
    when (syncStatus) {
        FSTimeBasisSyncStatus.Idle -> LabeledValue("Sync status", "Idle")
        FSTimeBasisSyncStatus.InProgress -> LabeledValue("Sync status", "InProgress")
        is FSTimeBasisSyncStatus.Failed -> {
            LabeledValue("Sync status", "Failed")
            syncStatus.failures.forEach { failure ->
                LabeledValue(failure.sourceId, "${failure.reason}: ${failure.message}")
            }
        }
    }
}

@Composable
private fun BasisValues(basis: FSTimeBasis?) {
    if (basis == null) {
        LabeledValue("Basis", "none")
        return
    }
    LabeledValue("Basis origin", basis.origin.name)
    LabeledValue("Source", "${basis.sourceId} (${basis.sourceType})")
    LabeledValue("Error bound", basis.errorBound.toString())
    LabeledValue("Synced time at sync", basis.syncedTime.toString())
    LabeledValue("Device time at sync", basis.systemTimeAtSync.toString())
    LabeledValue("Uptime at sync", basis.uptimeAtSync.toString())
}

@Composable
private fun LabeledValue(label: String, value: String) {
    Row(Modifier.gap(0.5.cssRem)) {
        SpanText("$label:", Modifier.fontWeight(FontWeight.Bold))
        SpanText(value)
    }
}
