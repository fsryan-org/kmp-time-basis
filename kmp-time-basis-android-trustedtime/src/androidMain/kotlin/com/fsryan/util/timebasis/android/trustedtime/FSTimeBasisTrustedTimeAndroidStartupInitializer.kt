package com.fsryan.util.timebasis.android.trustedtime

import android.content.Context
import androidx.startup.Initializer
import com.fsryan.util.timebasis.FSTimeBasisAndroidStartupInitializer
import com.fsryan.util.timebasis.FSTimeBasisSource

/**
 * Captures the application context for the [trustedTime][FSTimeBasisSource.Companion.trustedTime] source.
 *
 * The library does not register it. The application adds it to the `androidx.startup` provider in its manifest. It
 * depends on [FSTimeBasisAndroidStartupInitializer], so an application that registers this one need not register that
 * one as well:
 *
 * ```xml
 * <provider
 *   android:name="androidx.startup.InitializationProvider"
 *   android:authorities="${applicationId}.androidx-startup"
 *   android:exported="false"
 *   tools:node="merge">
 *   <meta-data
 *     android:name="com.fsryan.util.timebasis.android.trustedtime.FSTimeBasisTrustedTimeAndroidStartupInitializer"
 *     android:value="androidx.startup" />
 * </provider>
 * ```
 *
 * The class name in that entry is a wire contract with every application that registers it: renaming or moving this
 * class breaks them.
 */
class FSTimeBasisTrustedTimeAndroidStartupInitializer: Initializer<Context> {
    /**
     * Keeps the application context of [context] for the life of the process.
     *
     * @param context the context `androidx.startup` supplies
     * @return the application context that was kept
     */
    override fun create(context: Context): Context {
        val applicationContext = context.applicationContext
        capturedApplicationContext = applicationContext
        return applicationContext
    }

    /**
     * Lists the initializers that must run before this one.
     *
     * @return [FSTimeBasisAndroidStartupInitializer], so that registering this initializer sets up the rest of the
     * library too
     */
    override fun dependencies(): List<Class<out Initializer<*>>> {
        return listOf(FSTimeBasisAndroidStartupInitializer::class.java)
    }
}

// Process-lifetime state: the library needs the application context for as long as the process lives, and the
// application context lives that long.
private var capturedApplicationContext: Context? = null

/**
 * Returns the application context that [FSTimeBasisTrustedTimeAndroidStartupInitializer] captured, or throws when the
 * application has not registered it.
 */
internal fun requireApplicationContext(): Context {
    return checkNotNull(capturedApplicationContext) {
        "FSTimeBasisTrustedTimeAndroidStartupInitializer is not registered with " +
            "androidx.startup in the application's manifest, so there is no application context"
    }
}
