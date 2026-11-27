package com.fsryan.util.timebasis.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The sample app's root: every launcher shows this and nothing else. */
@Composable
fun App() {
    MaterialTheme {
        Surface(modifier = Modifier.fillMaxSize()) {
            SampleApp(platform = rememberSamplePlatform(), modifier = Modifier.safeDrawingPadding())
        }
    }
}
