package com.fsryan.util.timebasis

import java.util.prefs.Preferences

private const val PREFERENCES_NODE = "com/fsryan/util/timebasis"

/**
 * JVM: keeps the basis in the user node `com/fsryan/util/timebasis` of `java.util.prefs.Preferences`, which allows a
 * key of at most 80 characters.
 */
actual fun FSTimeBasisStorage.Companion.system(key: String): FSTimeBasisStorage {
    // Preferences checks the length only when the key is used, which would be at the first write, long after this call.
    require(key.length <= Preferences.MAX_KEY_LENGTH) {
        "The storage key \"$key\" has ${key.length} characters, more than the ${Preferences.MAX_KEY_LENGTH} that " +
            "java.util.prefs.Preferences allows"
    }
    return FSTimeBasisPreferencesStorage(key)
}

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
