package com.fsryan.util.timebasis

import android.content.Context
import androidx.startup.Initializer

/**
 * Captures the application context for the parts of this library that need one on Android:
 * [FSTimeBasisPersistence.system][FSTimeBasisPersistence.Companion.system],
 * [FSTimeBasisStorage.system][FSTimeBasisStorage.Companion.system] and
 * [FSTimeBasisBootIdentifierSource.system][FSTimeBasisBootIdentifierSource.Companion.system].
 *
 * The library does not register it. The application adds it to the `androidx.startup` provider in its manifest, and
 * `androidx.startup` then creates it before `Application.onCreate` runs:
 *
 * ```xml
 * <provider
 *   android:name="androidx.startup.InitializationProvider"
 *   android:authorities="${applicationId}.androidx-startup"
 *   android:exported="false"
 *   tools:node="merge">
 *   <meta-data
 *     android:name="com.fsryan.util.timebasis.FSTimeBasisAndroidStartupInitializer"
 *     android:value="androidx.startup" />
 * </provider>
 * ```
 *
 * The class name in that entry is a wire contract with every application that registers it: renaming or moving this
 * class breaks them.
 */
class FSTimeBasisAndroidStartupInitializer: Initializer<Context> {
    /**
     * Keeps the application context of [context] for the life of the process.
     *
     * @param context the context `androidx.startup` supplies
     * @return the application context that was kept
     */
    override fun create(context: Context): Context {
        val applicationContext = context.applicationContext
        appcontext = applicationContext
        return applicationContext
    }

    /**
     * Lists the initializers that must run before this one.
     *
     * @return an empty list: this initializer depends on no other
     */
    override fun dependencies(): List<Class<out Initializer<*>>> = emptyList()
}

// Process-lifetime state: the library needs the application context for as long as the process lives, and the
// application context lives that long.
private var appcontext: Context? = null

/**
 * Returns the application context that [FSTimeBasisAndroidStartupInitializer] captured, or throws when the application
 * has not registered it.
 */
internal fun requireApplicationContext(): Context {
    return checkNotNull(appcontext) {
        "FSTimeBasisAndroidStartupInitializer is not registered with androidx.startup " +
            "in the application's manifest, so there is no application context"
    }
}
