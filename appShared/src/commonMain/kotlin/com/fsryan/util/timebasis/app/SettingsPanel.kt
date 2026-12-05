package com.fsryan.util.timebasis.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust

@Composable
internal fun SettingsPanel(
    settings: SampleSettings,
    availableSourceKinds: List<SampleSourceKind>,
    offersPersistence: Boolean,
    onSettingsChange: (SampleSettings) -> Unit,
    onCreateClock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Sources, tried in this order", style = MaterialTheme.typography.labelLarge)
        availableSourceKinds.forEach { kind ->
            val isSelected = kind in settings.sourceKinds
            Row(
                modifier = Modifier.fillMaxWidth().toggleable(
                    value = isSelected,
                    role = Role.Checkbox,
                    onValueChange = { nowSelected ->
                        val kinds = if (nowSelected) settings.sourceKinds + kind else settings.sourceKinds - kind
                        onSettingsChange(settings.copy(sourceKinds = kinds))
                    },
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Checkbox(checked = isSelected, onCheckedChange = null)
                Text(kind.label)
            }
        }
        OutlinedTextField(
            value = settings.serverUrl,
            onValueChange = { onSettingsChange(settings.copy(serverUrl = it)) },
            label = { Text("Time basis server URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (SampleSourceKind.Sntp in availableSourceKinds) {
            OutlinedTextField(
                value = settings.ntpServers,
                onValueChange = { onSettingsChange(settings.copy(ntpServers = it)) },
                label = { Text("NTP servers, separated by commas") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (offersPersistence) {
            Text("Trust in a stored basis", style = MaterialTheme.typography.labelLarge)
            FSTimeBasisPersistenceTrust.entries.forEach { trust ->
                Row(
                    modifier = Modifier.fillMaxWidth().selectable(
                        selected = trust == settings.trust,
                        role = Role.RadioButton,
                        onClick = { onSettingsChange(settings.copy(trust = trust)) },
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RadioButton(selected = trust == settings.trust, onClick = null)
                    Text(trust.name)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().toggleable(
                value = settings.resyncs,
                role = Role.Checkbox,
                onValueChange = { onSettingsChange(settings.copy(resyncs = it)) },
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Checkbox(checked = settings.resyncs, onCheckedChange = null)
            Text("Re-sync by itself")
        }
        if (settings.resyncs) {
            OutlinedTextField(
                value = settings.resyncInterval,
                onValueChange = { onSettingsChange(settings.copy(resyncInterval = it)) },
                label = { Text("Re-sync interval, at least 1m, such as 1m, 15m or 1h") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = settings.resyncFirstRetryDelay,
                onValueChange = { onSettingsChange(settings.copy(resyncFirstRetryDelay = it)) },
                label = { Text("First retry after a failed sync, doubling after each further one, such as 5s") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Button(onClick = onCreateClock, enabled = settings.sourceKinds.isNotEmpty()) {
            Text("Create clock")
        }
    }
}
