package com.fsryan.util.timebasis

import kotlin.time.Duration

/** Browser: keeps and restores nothing, whatever the arguments; every page syncs for itself. */
actual fun FSTimeBasisPersistence.Companion.system(
    trust: FSTimeBasisPersistenceTrust,
    maxAge: Duration,
    key: String,
    uptimeConsistencyTolerance: Duration?,
): FSTimeBasisPersistence {
    return FSTimeBasisPersistence(
        storage = FSTimeBasisStorage.system(key),
        trust = FSTimeBasisPersistenceTrust.None,
        maxAge = maxAge,
    )
}
