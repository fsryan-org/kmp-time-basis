package com.fsryan.util.timebasis

import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * Creates a random basis, as a sync would produce it unless [origin] says otherwise. Every property is random unless a
 * test passes it: times between 2001 and 2033, an uptime of up to 30 days, an error bound of up to half a second.
 */
internal fun FSTimeBasis.Companion.test(
    syncedTime: Instant = randomInstant(),
    uptimeAtSync: Duration = randomUptime(),
    systemTimeAtSync: Instant = randomInstant(),
    sourceId: String = randomId(),
    sourceType: FSTimeBasisSourceType = FSTimeBasisSourceType.entries.random(),
    errorBound: Duration = randomDuration(max = 500.milliseconds),
    origin: FSTimeBasisOrigin = FSTimeBasisOrigin.Synced,
): FSTimeBasisData {
    return FSTimeBasisData(
        syncedTime = syncedTime,
        uptimeAtSync = uptimeAtSync,
        systemTimeAtSync = systemTimeAtSync,
        sourceId = sourceId,
        sourceType = sourceType,
        errorBound = errorBound,
        origin = origin,
    )
}
