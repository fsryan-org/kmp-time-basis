package com.fsryan.util.timebasis

import platform.Foundation.NSUserDefaults

/** iOS: keeps the basis in the standard `NSUserDefaults`. */
actual fun FSTimeBasisStorage.Companion.system(key: String): FSTimeBasisStorage = FSTimeBasisUserDefaultsStorage(key)

private class FSTimeBasisUserDefaultsStorage(private val key: String): FSTimeBasisStorage {
    override suspend fun read(): String? = NSUserDefaults.standardUserDefaults.stringForKey(key)

    override suspend fun write(value: String) {
        NSUserDefaults.standardUserDefaults.setObject(value, forKey = key)
    }

    override suspend fun clear() {
        NSUserDefaults.standardUserDefaults.removeObjectForKey(key)
    }
}
