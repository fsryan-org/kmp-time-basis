package com.fsryan.util.timebasis.app

import androidx.compose.runtime.Composable
import com.fsryan.util.timebasis.FSTimeBasisPersistence
import com.fsryan.util.timebasis.FSTimeBasisPersistenceTrust
import com.fsryan.util.timebasis.FSTimeBasisSource

/** What the platform the sample runs on brings to it: the parts of the library that exist on that platform only. */
internal interface SamplePlatform {
    /** Shown at the top of the screen, so that a screenshot says where it was taken. */
    val name: String

    /** The sample server's address as this platform reaches it when the server runs on the development machine. */
    val defaultServerUrl: String

    /** Builds the SNTP source over the given servers, or `null` where the platform cannot open a UDP socket. */
    val sntpSource: ((servers: List<String>) -> FSTimeBasisSource)?

    /** Builds the TrustedTime source, or `null` where there are no Google Play services. */
    val trustedTimeSource: (() -> FSTimeBasisSource)?

    /**
     * Builds the platform's own store and boot identifier, trusted as far as the given trust says, or `null` where the
     * library persists nothing (the browser).
     */
    val persistence: ((trust: FSTimeBasisPersistenceTrust) -> FSTimeBasisPersistence)?
}

@Composable
internal expect fun rememberSamplePlatform(): SamplePlatform
