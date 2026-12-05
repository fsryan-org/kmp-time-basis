package com.fsryan.util.timebasis

import kotlin.time.Duration

/**
 * Android: a file in `noBackupFilesDir` and the boot count, with the application context of the startup initializer.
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
        uptimeConsistencyTolerance = uptimeConsistencyTolerance,
    )
}
