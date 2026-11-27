package com.fsryan.util.timebasis

import android.content.Context
import android.content.SharedPreferences

private const val PREFERENCES_NAME = "com.fsryan.util.timebasis"

/**
 * Android: keeps the basis in a private `SharedPreferences` file, with the application context that
 * [FSTimeBasisAndroidStartupInitializer] captures.
 */
actual fun FSTimeBasisStorage.Companion.system(key: String): FSTimeBasisStorage {
    return FSTimeBasisSharedPreferencesStorage(requireApplicationContext(), key)
}

private class FSTimeBasisSharedPreferencesStorage(
    private val context: Context,
    private val key: String,
): FSTimeBasisStorage {
    private val preferences: SharedPreferences
        get() = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    override suspend fun read(): String? = preferences.getString(key, null)

    override suspend fun write(value: String) {
        preferences.edit().putString(key, value).apply()
    }

    override suspend fun clear() {
        preferences.edit().remove(key).apply()
    }
}
