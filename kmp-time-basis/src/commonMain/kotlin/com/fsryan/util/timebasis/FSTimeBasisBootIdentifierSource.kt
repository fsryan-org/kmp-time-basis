package com.fsryan.util.timebasis

/**
 * Identifies the current boot of the device, so that an uptime reading stored earlier can be matched to the counter it
 * was read from.
 *
 * Two readings of an [FSTimeBasisUptimeSource] are comparable only when they were taken during the same boot. An
 * application that stores an uptime reading with an event should store [bootIdentifier] next to it; when the identifier
 * still matches, [FSTimeBasisClock.timeAtUptime] converts the reading, and when it does not, only
 * [FSTimeBasisClock.timeAtSystemTime] is left.
 *
 * Consumers may implement this interface; it has one function, so a lambda will do.
 * [system][FSTimeBasisBootIdentifierSource.Companion.system] is the source of the platform, and
 * [FSTimeBasisBootIdentifierSource.Companion.none] is for when there is no boot identifier.
 */
fun interface FSTimeBasisBootIdentifierSource {
    /**
     * Returns the identifier of the current boot.
     *
     * @return a value that is the same for the whole of one boot and differs between boots, or `null` when the platform
     * has no such value
     */
    fun bootIdentifier(): String?

    /** Holds [none] and anchors [system][FSTimeBasisBootIdentifierSource.Companion.system]. */
    companion object {
        /**
         * Creates a source for platforms without a boot identifier (JVM and browsers).
         *
         * @return a source whose identifier is always `null`
         */
        fun none(): FSTimeBasisBootIdentifierSource = FSTimeBasisBootIdentifierSource { null }
    }
}

/**
 * Creates the boot identifier source of the platform.
 *
 * The implementation depends on the platform:
 * - Android: the boot count, `Settings.Global.BOOT_COUNT`, which the system increments at every boot. It needs the
 * application context, which `FSTimeBasisAndroidStartupInitializer` captures.
 * - iOS: the kernel's boot session UUID, `kern.bootsessionuuid`, which changes at every boot.
 * - JVM and browser (JS and WasmJs): there is no boot identifier, so this is
 * [none][FSTimeBasisBootIdentifierSource.none].
 *
 * @return a source whose identifier is that value, or `null` where the platform or the device reports none
 * @throws IllegalStateException on Android, if the application has not registered
 * `FSTimeBasisAndroidStartupInitializer` with `androidx.startup`
 */
expect fun FSTimeBasisBootIdentifierSource.Companion.system(): FSTimeBasisBootIdentifierSource
