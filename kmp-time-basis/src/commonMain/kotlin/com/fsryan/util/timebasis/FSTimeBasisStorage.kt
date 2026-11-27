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
     * Values written to the same store by another instance, such as another browser tab of the same origin.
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
         * This is a wire contract with earlier runs of the application, and in a browser between the pages of the
         * origin: changing it abandons every stored basis.
         */
        const val DEFAULT_KEY: String = "com.fsryan.util.timebasis.basis"
    }
}

/**
 * Creates the store of the platform.
 *
 * The implementation depends on the platform:
 * - Android: a private `SharedPreferences` file named `com.fsryan.util.timebasis`. It needs the application context,
 * which `FSTimeBasisAndroidStartupInitializer` captures.
 * - iOS: the standard `NSUserDefaults`.
 * - JVM: the user node `com/fsryan/util/timebasis` of `java.util.prefs.Preferences`, which allows a key of at most 80
 * characters.
 * - Browser (JS and WasmJs): `localStorage`, which every tab and page of one origin shares. A value written by one page
 * reaches the [FSTimeBasisStorage.updates] of the stores on the other open pages of the origin, through a
 * `BroadcastChannel` named after [key]; where `BroadcastChannel` is missing, other pages see the value when they next
 * load. Its members throw when the browser blocks storage, as in some private browsing modes; an [FSTimeBasisClock]
 * ignores that, and the page then syncs for itself.
 *
 * @param key the key the basis is kept under. It is a wire contract with earlier runs of the application: changing it
 * abandons the stored basis.
 * @return the store
 * @throws IllegalStateException on Android, if the application has not registered
 * `FSTimeBasisAndroidStartupInitializer` with `androidx.startup`
 */
expect fun FSTimeBasisStorage.Companion.system(key: String = FSTimeBasisStorage.DEFAULT_KEY): FSTimeBasisStorage
