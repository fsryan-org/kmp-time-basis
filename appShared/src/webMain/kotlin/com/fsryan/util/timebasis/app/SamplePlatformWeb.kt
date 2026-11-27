package com.fsryan.util.timebasis.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.fsryan.util.timebasis.FSTimeBasisPersistence
import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.system

@Composable
internal actual fun rememberSamplePlatform(): SamplePlatform = remember { WebSamplePlatform() }

private class WebSamplePlatform: SamplePlatform {
    override val name: String = "the browser"

    override val defaultServerUrl: String = "http://localhost:8090/time-basis"

    // A browser cannot open a UDP socket.
    override val sntpSource: ((servers: List<String>) -> FSTimeBasisSource)? = null

    override val trustedTimeSource: (() -> FSTimeBasisSource)? = null

    override fun persistence(trust: FSTimeBasisPersistenceTrust): FSTimeBasisPersistence {
        return FSTimeBasisPersistence.system(trust)
    }
}
