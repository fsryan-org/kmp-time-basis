package com.fsryan.util.timebasis.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.fsryan.util.timebasis.FSTimeBasisClock
import com.fsryan.util.timebasis.FSTimeBasisPersistence
import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust
import com.fsryan.util.timebasis.FSTimeBasisResync
import io.ktor.client.HttpClient

/**
 * A clock together with what it was created with that the screen needs: the persistence, to clear the store, or `null`
 * where the platform persists nothing; and the re-sync, to show when the next sync is due, or `null` when it has none.
 */
private class SampleClock(
    val clock: FSTimeBasisClock,
    val persistence: FSTimeBasisPersistence?,
    val resync: FSTimeBasisResync?,
)

@Composable
internal fun SampleApp(platform: SamplePlatform, modifier: Modifier = Modifier) {
    val client = remember { HttpClient() }
    DisposableEffect(client) {
        onDispose { client.close() }
    }

    var settings by remember {
        mutableStateOf(
            SampleSettings(
                serverUrl = platform.defaultServerUrl,
                ntpServers = "time.cloudflare.com, time.google.com",
                sourceKinds = setOf(SampleSourceKind.TimeBasisServer),
                trust = FSTimeBasisPersistenceTrust.SameBootOnly,
            )
        )
    }
    var sampleClock by remember { mutableStateOf<SampleClock?>(null) }
    var createError by remember { mutableStateOf<String?>(null) }
    val current = sampleClock
    DisposableEffect(current) {
        onDispose { current?.clock?.dispose() }
    }

    Column(
        modifier = Modifier.fillMaxSize().then(modifier).verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("kmp-time-basis on ${platform.name}", style = MaterialTheme.typography.titleMedium)
        SettingsPanel(
            settings = settings,
            availableSourceKinds = platform.availableSourceKinds(),
            offersPersistence = platform.persistence != null,
            onSettingsChange = { settings = it },
            // Replacing the clock disposes the one before it, and the new one restores from the store, which is how a
            // process restart is tried without restarting the process.
            onCreateClock = {
                try {
                    val persistence = platform.persistence?.invoke(settings.trust)
                    val sources = platform.sources(settings, client)
                    val resync = settings.resync()
                    val clock = FSTimeBasisClock(sources = sources, persistence = persistence, resync = resync)
                    sampleClock = SampleClock(clock, persistence, resync)
                    createError = null
                } catch (e: IllegalArgumentException) {
                    createError = e.message ?: "The clock could not be created."
                }
            },
        )
        createError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        HorizontalDivider()
        if (current == null) {
            Text("No clock yet. Choose the sources, then create one.")
        } else {
            ClockPanel(clock = current.clock, storage = current.persistence?.storage, resync = current.resync)
        }
    }
}
