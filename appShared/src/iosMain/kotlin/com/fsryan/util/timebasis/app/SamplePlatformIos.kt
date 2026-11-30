package com.fsryan.util.timebasis.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.fsryan.util.timebasis.FSTimeBasisPersistence
import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.system
import com.fsryan.util.timebasis.sntp
import platform.UIKit.UIDevice

@Composable
internal actual fun rememberSamplePlatform(): SamplePlatform = remember { IosSamplePlatform() }

private class IosSamplePlatform: SamplePlatform {
    override val name: String = "${UIDevice.currentDevice.systemName} ${UIDevice.currentDevice.systemVersion}"

    // Right for a simulator, which shares the development machine's network. A device needs the machine's address on
    // the network.
    override val defaultServerUrl: String = "http://localhost:8090/time-basis"

    override val sntpSource: ((servers: List<String>) -> FSTimeBasisSource)? = { servers ->
        FSTimeBasisSource.sntp(servers)
    }

    override val trustedTimeSource: (() -> FSTimeBasisSource)? = null

    override val persistence: ((trust: FSTimeBasisPersistenceTrust) -> FSTimeBasisPersistence)? = { trust ->
        FSTimeBasisPersistence.system(trust)
    }
}
