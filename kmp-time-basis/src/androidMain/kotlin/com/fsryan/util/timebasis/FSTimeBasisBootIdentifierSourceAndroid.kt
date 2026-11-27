package com.fsryan.util.timebasis

import android.content.Context
import android.provider.Settings

private const val NO_BOOT_COUNT = -1

/**
 * Android: reads the boot count, `Settings.Global.BOOT_COUNT`, with the application context that
 * [FSTimeBasisAndroidStartupInitializer] captures.
 */
actual fun FSTimeBasisBootIdentifierSource.Companion.system(): FSTimeBasisBootIdentifierSource {
    return FSTimeBasisBootCountIdentifierSource(requireApplicationContext())
}

private class FSTimeBasisBootCountIdentifierSource(private val context: Context): FSTimeBasisBootIdentifierSource {
    override fun bootIdentifier(): String? {
        val bootCount = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, NO_BOOT_COUNT)
        return if (bootCount == NO_BOOT_COUNT) null else bootCount.toString()
    }
}
