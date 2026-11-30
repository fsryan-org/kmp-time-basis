package com.fsryan.util.timebasis.app

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.fsryan.util.timebasis.FSTimeBasisPersistence
import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.system
import com.fsryan.util.timebasis.android.trustedtime.trustedTime
import com.fsryan.util.timebasis.sntp

@Composable
internal actual fun rememberSamplePlatform(): SamplePlatform = remember { AndroidSamplePlatform() }

// The library gets its context from the startup initializer that the Android app registers in its manifest.
private class AndroidSamplePlatform: SamplePlatform {
    override val name: String = "Android ${Build.VERSION.RELEASE}"

    // The development machine as an emulator reaches it. A device needs the machine's address on the network.
    override val defaultServerUrl: String = "http://10.0.2.2:8090/time-basis"

    override val sntpSource: ((servers: List<String>) -> FSTimeBasisSource)? = { servers ->
        FSTimeBasisSource.sntp(servers)
    }

    override val trustedTimeSource: (() -> FSTimeBasisSource)? = { FSTimeBasisSource.trustedTime() }

    override val persistence: ((trust: FSTimeBasisPersistenceTrust) -> FSTimeBasisPersistence)? = { trust ->
        FSTimeBasisPersistence.system(trust)
    }
}
