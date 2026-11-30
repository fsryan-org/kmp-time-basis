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
import com.fsryan.util.timebasis.FSTimeBasisStorage
import com.fsryan.util.timebasis.FSTimeBasisSyncStatus
import com.fsryan.util.timebasis.FSTimeBasisUptimeSource
import com.fsryan.util.timebasis.system
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/** One reading of everything the screen shows that moves by itself. */
private class Reading(val systemTime: Instant, val uptime: Duration)

@Composable
internal fun ClockPanel(clock: FSTimeBasisClock, storage: FSTimeBasisStorage?, modifier: Modifier = Modifier) {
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

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { clock.sync() }, enabled = syncStatus != FSTimeBasisSyncStatus.InProgress) {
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
        BasisValues(basis)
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
