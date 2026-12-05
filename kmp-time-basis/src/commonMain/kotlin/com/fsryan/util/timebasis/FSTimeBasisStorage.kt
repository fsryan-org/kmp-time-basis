package com.fsryan.util.timebasis

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/**
 * Where an [FSTimeBasisClock] keeps its basis between process restarts.
 *
 * It stores one opaque string. Consumers may implement this interface over any key-value store;
 * [system][FSTimeBasisStorage.Companion.system] is the store of the platform.
 *
 * A clock calls [read] once when it is created and [write] after every sync. An exception thrown by any member is
 * ignored by the clock, which then behaves as if nothing was stored. An implementation must not block the calling
 * thread for long: a clock calls [read] on the thread that creates it, and a [read] that returns without suspending
 * lets the clock have its restored basis before its factory returns.
 *
 * Keep the stored value out of backups and device-to-device transfers. A basis carried to another device, or to the
 * same device after a reset, holds an uptime reading of another counter: on Android, whose boot identifier is a boot
 * count, it can be restored as if it were on the running counter, and the clock is then wrong by any amount. The
 * [system][FSTimeBasisStorage.Companion.system] stores of Android and iOS are left out of both.
 */
interface FSTimeBasisStorage {
    /**
     * Returns what the last [write] stored.
     *
     * @return the stored string, or `null` when nothing is stored
     */
    suspend fun read(): String?

    /**
     * Stores [value], replacing what was stored before.
     *
     * @param value the string to store; its format belongs to the library and may change between versions
     */
    suspend fun write(value: String)

    /** Removes what was stored, so that the next [read] returns `null`. */
    suspend fun clear()

    /**
     * Values written to the same store by another instance, such as another process of the application that shares the
     * store.
     *
     * A clock collects this until it is disposed, and treats every emission as it treats the value it reads at start.
     * The default never emits, which suits a store that only one clock writes.
     */
    val updates: Flow<String>
        get() = emptyFlow()

    /** Holds [DEFAULT_KEY] and anchors [system][FSTimeBasisStorage.Companion.system]. */
    companion object {
        /**
         * The key that [system][FSTimeBasisStorage.Companion.system] keeps the basis under by default.
         *
         * This is a wire contract with earlier runs of the application: changing it abandons every stored basis.
         */
        const val DEFAULT_KEY: String = "com.fsryan.util.timebasis.basis"
    }
}

/**
 * Creates the store of the platform.
 *
 * The implementation depends on the platform:
 * - Android: a file in the directory `com.fsryan.util.timebasis` of the application's `noBackupFilesDir`, which Auto
 * Backup and device-to-device transfers leave out. It needs the application context, which
 * `FSTimeBasisAndroidStartupInitializer` captures.
 * - iOS: a file in the directory `com.fsryan.util.timebasis` of the application's `Library/Application Support`,
 * marked with `NSURLIsExcludedFromBackupKey` so that iCloud and computer backups leave it out.
 *
 * On Android and iOS, each key has its own file, named after the key. ASCII letters, digits, `_`, `-` and every `.` but
 * a leading one are kept as they are; every other character takes three to twelve characters of the name, which can
 * be at most 255 characters long.
 * - JVM: the user node `com/fsryan/util/timebasis` of `java.util.prefs.Preferences`, which allows a key of at most 80
 * characters.
 * - Browser (JS and WasmJs): a store that keeps nothing, so that every page syncs for itself. No uptime counter is
 * known to span page loads without depending on the wall clock, and a basis carried to another page would trust the
 * wall clock. An application that accepts that can supply its own time through a
 * [function][FSTimeBasisSource.Companion.function] source.
 *
 * @param key the key the basis is kept under. It is a wire contract with earlier runs of the application: changing it
 * abandons the stored basis.
 * @return the store
 * @throws IllegalArgumentException on Android and iOS, if [key] is empty or too long to name a file, and on the JVM,
 * if [key] is longer than 80 characters
 * @throws IllegalStateException on Android, if the application has not registered
 * `FSTimeBasisAndroidStartupInitializer` with `androidx.startup`
 */
expect fun FSTimeBasisStorage.Companion.system(key: String = FSTimeBasisStorage.DEFAULT_KEY): FSTimeBasisStorage
