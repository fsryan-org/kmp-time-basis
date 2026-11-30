package com.fsryan.util.timebasis.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.fsryan.util.timebasis.FSTimeBasisPersistence
import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.sntp
import com.fsryan.util.timebasis.system

@Composable
internal actual fun rememberSamplePlatform(): SamplePlatform = remember { JvmSamplePlatform() }

private class JvmSamplePlatform: SamplePlatform {
    override val name: String = "JVM ${System.getProperty("java.version")} on ${System.getProperty("os.name")}"

    override val defaultServerUrl: String = "http://localhost:8090/time-basis"

    override val sntpSource: ((servers: List<String>) -> FSTimeBasisSource)? = { servers ->
        FSTimeBasisSource.sntp(servers)
    }

    override val trustedTimeSource: (() -> FSTimeBasisSource)? = null

    override val persistence: ((trust: FSTimeBasisPersistenceTrust) -> FSTimeBasisPersistence)? = { trust ->
        FSTimeBasisPersistence.system(trust)
    }
}
