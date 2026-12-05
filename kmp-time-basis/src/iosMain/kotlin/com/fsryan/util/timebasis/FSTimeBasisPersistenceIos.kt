package com.fsryan.util.timebasis

import kotlin.time.Duration

/** iOS: a file in `Library/Application Support`, left out of backups, and the kernel's boot session UUID. */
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
