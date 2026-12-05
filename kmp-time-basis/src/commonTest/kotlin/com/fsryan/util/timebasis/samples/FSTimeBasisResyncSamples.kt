package com.fsryan.util.timebasis.samples

import com.fsryan.util.timebasis.FSTimeBasisClock
import com.fsryan.util.timebasis.FSTimeBasisResync
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.function
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

internal fun fsTimeBasisResyncSample(fetchTimeFromServer: suspend () -> Instant) {
    // Syncs at once without a call to sync(), then 30 minutes after each sync. A failed sync is retried after 30 s,
    // 1 min, 2 min, 4 min, 8 min, then every 10 min until one succeeds.
    val clock = FSTimeBasisClock(
        sources = listOf(FSTimeBasisSource.function(id = "my-server", fetch = fetchTimeFromServer)),
        resync = FSTimeBasisResync(interval = 30.minutes, maxRetryDelay = 10.minutes),
    )

    // The clock keeps syncing until it is disposed.
    clock.dispose()
}
