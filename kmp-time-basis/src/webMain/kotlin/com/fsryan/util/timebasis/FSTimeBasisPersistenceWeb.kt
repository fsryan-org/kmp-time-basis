package com.fsryan.util.timebasis

import kotlin.time.Duration

/** Browser: `localStorage`, validated by the uptime counter and the system clock agreeing within the tolerance. */
actual fun FSTimeBasisPersistence.Companion.system(
    trust: FSTimeBasisPersistenceTrust,
    maxAge: Duration,
    key: String,
    uptimeConsistencyTolerance: Duration?,
): FSTimeBasisPersistence {
    return FSTimeBasisPersistence(
        storage = FSTimeBasisStorage.system(key),
        trust = trust,
        maxAge = maxAge,
        uptimeConsistencyTolerance = uptimeConsistencyTolerance,
    )
}
