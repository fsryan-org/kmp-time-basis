package com.fsryan.util.timebasis

/**
 * Browser: stores nothing. A basis does not outlive its page, because no uptime counter is known to span page loads
 * without depending on the wall clock; every page syncs for itself.
 */
actual fun FSTimeBasisStorage.Companion.system(key: String): FSTimeBasisStorage = FSTimeBasisNoStorage()

private class FSTimeBasisNoStorage: FSTimeBasisStorage {
    override suspend fun read(): String? = null

    override suspend fun write(value: String) {
        // Nothing to do: see FSTimeBasisStorage.Companion.system.
    }

    override suspend fun clear() {
        // Nothing to do: nothing is stored.
    }
}
