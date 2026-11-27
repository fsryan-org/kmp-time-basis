package com.fsryan.util.timebasis.web.demo.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.fsryan.util.timebasis.FSTimeBasis
import com.fsryan.util.timebasis.FSTimeBasisClock
import com.fsryan.util.timebasis.FSTimeBasisPersistence
import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.FSTimeBasisStorage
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
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.name
import org.jetbrains.compose.web.attributes.size
import org.jetbrains.compose.web.css.cssRem
import org.jetbrains.compose.web.dom.CheckboxInput
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Label
import org.jetbrains.compose.web.dom.RadioInput
import org.jetbrains.compose.web.dom.Text
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds

private const val DEFAULT_SERVER_URL = "http://localhost:8090/time-basis"
private const val URL_FIELD_SIZE = 48

/**
 * The whole sample: pick the sources and how far a stored basis is trusted, create a clock, and watch its time against
 * the browser's. It is the JS twin of the Compose sample in :appShared.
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
    var trust by remember { mutableStateOf(FSTimeBasisPersistenceTrust.SameBootOnly) }
    var clock by remember { mutableStateOf<FSTimeBasisClock?>(null) }
    var createError by remember { mutableStateOf<String?>(null) }
    val currentClock = clock
    DisposableEffect(currentClock) {
        onDispose { currentClock?.dispose() }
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
        }
        Column(Modifier.gap(0.5.cssRem)) {
            SpanText("Trust in a stored basis", Modifier.fontWeight(FontWeight.Bold))
            FSTimeBasisPersistenceTrust.entries.forEach { entry ->
                Label {
                    RadioInput(checked = entry == trust) {
                        name("trust")
                        onChange { trust = entry }
                    }
                    Text(" ${entry.name}")
                }
            }
        }
        Button(
            onClick = {
                val sources = sources(client, serverUrl.trim(), useServer, useDeviceClock)
                try {
                    clock = FSTimeBasisClock(sources = sources, persistence = FSTimeBasisPersistence.system(trust))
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
            ClockPanel(currentClock)
        }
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
private fun ClockPanel(clock: FSTimeBasisClock) {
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
    val scope = rememberCoroutineScope()
    val synced = basis?.timeAtUptime(uptime)

    Column(Modifier.gap(0.75.cssRem)) {
        Row(Modifier.gap(0.5.cssRem)) {
            Button(onClick = { clock.sync() }, enabled = syncStatus != FSTimeBasisSyncStatus.InProgress) {
                Text("Sync")
            }
            Button(onClick = { scope.launch { FSTimeBasisStorage.system().clear() } }) {
                Text("Clear stored basis")
            }
        }
        LabeledValue("Synced time", synced?.toString() ?: "not synced")
        LabeledValue("Device time", systemTime.toString())
        LabeledValue("Synced minus device", synced?.let { (it - systemTime).toString() } ?: "-")
        LabeledValue("Uptime", uptime.toString())
        SyncStatusValues(syncStatus)
        BasisValues(basis)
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
