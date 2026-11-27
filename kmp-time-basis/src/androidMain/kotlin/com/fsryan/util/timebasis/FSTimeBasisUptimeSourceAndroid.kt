package com.fsryan.util.timebasis

import android.os.SystemClock
import kotlin.time.Duration.Companion.nanoseconds

/**
 * Android: reads `SystemClock.elapsedRealtimeNanos()`, which counts during device sleep. A stored reading stays usable
 * until the device reboots.
 */
actual fun FSTimeBasisUptimeSource.Companion.system(): FSTimeBasisUptimeSource {
    return FSTimeBasisUptimeSource { SystemClock.elapsedRealtimeNanos().nanoseconds }
}
