package com.fsryan.util.timebasis

import java.util.prefs.Preferences

private const val PREFERENCES_NODE = "com/fsryan/util/timebasis"

/** JVM: keeps the basis in the user node `com/fsryan/util/timebasis` of `java.util.prefs.Preferences`. */
actual fun FSTimeBasisStorage.Companion.system(key: String): FSTimeBasisStorage = FSTimeBasisPreferencesStorage(key)

private class FSTimeBasisPreferencesStorage(private val key: String): FSTimeBasisStorage {
    private val preferences: Preferences
        get() = Preferences.userRoot().node(PREFERENCES_NODE)

    override suspend fun read(): String? = preferences.get(key, null)

    override suspend fun write(value: String) {
        preferences.put(key, value)
    }

    override suspend fun clear() {
        preferences.remove(key)
    }
}
