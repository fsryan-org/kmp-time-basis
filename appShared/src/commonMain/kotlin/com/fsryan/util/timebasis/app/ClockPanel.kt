package com.fsryan.util.timebasis.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.fsryan.util.timebasis.FSTimeBasis
import com.fsryan.util.timebasis.FSTimeBasisClock
import com.fsryan.util.timebasis.FSTimeBasisResync
import com.fsryan.util.timebasis.FSTimeBasisStorage
import com.fsryan.util.timebasis.FSTimeBasisSyncStatus
import com.fsryan.util.timebasis.FSTimeBasisUptimeSource
import com.fsryan.util.timebasis.system
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** One reading of everything the screen shows that moves by itself. */
private class Reading(val systemTime: Instant, val uptime: Duration)

/**
 * Shows [clock] as it runs: its time against the device's, its sync status and basis, and every sync it has done since
 * it was created. With a [resync], it also shows when the next sync is due, which shows the clock syncing by itself.
 */
@Composable
internal fun ClockPanel(
    clock: FSTimeBasisClock,
    storage: FSTimeBasisStorage?,
    resync: FSTimeBasisResync?,
    modifier: Modifier = Modifier,
) {
    val basis by clock.basis.collectAsState()
    val syncStatus by clock.syncStatus.collectAsState()
    val uptimeSource = remember { FSTimeBasisUptimeSource.system() }
    var reading by remember { mutableStateOf(Reading(Clock.System.now(), uptimeSource.uptime())) }
    LaunchedEffect(uptimeSource) {
        while (true) {
            reading = Reading(Clock.System.now(), uptimeSource.uptime())
            delay(100.milliseconds)
        }
    }
    val scope = rememberCoroutineScope()

    // Every new basis and every failure goes in the history. Pressing Sync marks the next entry, so that what the clock
    // did by itself stands out.
    var history by remember(clock) { mutableStateOf(emptyList<SampleSyncEvent>()) }
    var syncPressed by remember(clock) { mutableStateOf(false) }
    LaunchedEffect(clock) {
        fun record(event: SampleSyncEvent) {
            history = (listOf(event) + history).take(SAMPLE_SYNC_HISTORY_SIZE)
            syncPressed = false
        }
        launch {
            clock.basis.filterNotNull().collect { basis ->
                record(sampleSyncEvent(basis, uptimeSource.uptime(), syncPressed))
            }
        }
        clock.syncStatus.filterIsInstance<FSTimeBasisSyncStatus.Failed>().collect { failed ->
            record(sampleSyncEvent(failed, uptimeSource.uptime(), syncPressed))
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    syncPressed = true
                    clock.sync()
                },
                enabled = syncStatus != FSTimeBasisSyncStatus.InProgress,
            ) {
                Text("Sync")
            }
            if (storage != null) {
                OutlinedButton(onClick = { scope.launch { storage.clear() } }) {
                    Text("Clear stored basis")
                }
            }
        }
        NowValues(synced = basis?.timeAtUptime(reading.uptime), reading = reading)
        SyncStatusValues(syncStatus)
        ResyncValues(resync, basis, syncStatus, reading.uptime)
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
    Column {
        if (resync == null) {
            LabeledValue("Next sync", "only when Sync is pressed")
        } else {
            LabeledValue("Re-sync interval", resync.interval.toString())
            LabeledValue("Next sync", sampleNextSync(resync, basis, syncStatus, uptime))
        }
        basis?.let { LabeledValue("Since last sync", (uptime - it.uptimeAtSync).inWholeSeconds.seconds.toString()) }
    }
}

@Composable
private fun SyncHistory(history: List<SampleSyncEvent>) {
    Column {
        Text("Sync history, newest first, at uptime", style = MaterialTheme.typography.labelLarge)
        if (history.isEmpty()) {
            Text("nothing yet", style = MaterialTheme.typography.bodyMedium)
        }
        history.forEach { event ->
            LabeledValue(
                "${event.atUptime.inWholeSeconds.seconds}, ${event.trigger.label}",
                event.outcome,
            )
        }
    }
}

@Composable
private fun NowValues(synced: Instant?, reading: Reading) {
    Column {
        LabeledValue("Synced time", synced?.toString() ?: "not synced")
        LabeledValue("Device time", reading.systemTime.toString())
        LabeledValue("Synced minus device", synced?.let { (it - reading.systemTime).toString() } ?: "-")
        LabeledValue("Uptime", reading.uptime.toString())
    }
}

@Composable
private fun SyncStatusValues(syncStatus: FSTimeBasisSyncStatus) {
    Column {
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
}

@Composable
private fun BasisValues(basis: FSTimeBasis?) {
    if (basis == null) {
        LabeledValue("Basis", "none")
        return
    }
    Column {
        LabeledValue("Basis origin", basis.origin.name)
        LabeledValue("Source", "${basis.sourceId} (${basis.sourceType})")
        LabeledValue("Error bound", basis.errorBound.toString())
        LabeledValue("Synced time at sync", basis.syncedTime.toString())
        LabeledValue("Device time at sync", basis.systemTimeAtSync.toString())
        LabeledValue("Uptime at sync", basis.uptimeAtSync.toString())
    }
}

@Composable
private fun LabeledValue(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
    }
}
