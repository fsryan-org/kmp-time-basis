package com.fsryan.util.timebasis

import kotlin.time.Duration

/**
 * JVM: `java.util.prefs.Preferences`, and no boot identifier. The tolerance is ignored, because the uptime counter
 * restarts with every process.
 */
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
        bootIdentifierSource = FSTimeBasisBootIdentifierSource.system(),
    )
}
