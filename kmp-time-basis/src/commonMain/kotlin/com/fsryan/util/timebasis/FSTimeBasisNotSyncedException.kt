package com.fsryan.util.timebasis

/**
 * Thrown when an [FSTimeBasisClock] is asked for a synchronized time before it has an [FSTimeBasis].
 *
 * The library never substitutes the system time. Check [FSTimeBasisClock.basis] for `null`, or collect it, to know
 * whether a basis exists.
 */
class FSTimeBasisNotSyncedException internal constructor():
    IllegalStateException("No time basis exists yet: no sync has succeeded and no persisted basis was restored")
