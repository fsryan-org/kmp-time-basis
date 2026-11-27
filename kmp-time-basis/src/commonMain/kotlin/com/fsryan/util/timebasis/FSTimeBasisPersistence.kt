package com.fsryan.util.timebasis

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * How an [FSTimeBasisClock] persists its basis, and how far it trusts a persisted basis when it starts.
 *
 * Create one with the [FSTimeBasisPersistence] function, or take the configuration of the platform from
 * [system][FSTimeBasisPersistence.Companion.system]. Values are immutable.
 *
 * A persisted basis can be restored in two ways:
 * - **On the same uptime counter.** When the stored uptime reading is provably a reading of the counter that is running
 * now, the basis is as good as when it was taken. The proof is a matching [bootIdentifierSource] value, or, where the
 * platform has no boot identifier and [uptimeConsistencyTolerance] is set, the uptime counter and the system clock
 * agreeing on how much time has passed since the sync.
 * - **Through the system clock.** Otherwise the time that has passed since the sync can only be measured on the system
 * clock, and the restored basis is exactly as reliable as that clock.
 *
 * A network sync always replaces a restored basis.
 */
interface FSTimeBasisPersistence {
    /** Where the basis is kept. */
    val storage: FSTimeBasisStorage

    /** Which of the two ways of restoring a persisted basis are allowed. */
    val trust: FSTimeBasisPersistenceTrust

    /** How long after its sync a persisted basis may still be restored; [Duration.INFINITE] for no limit. */
    val maxAge: Duration

    /** Identifies the current boot, to prove that a stored uptime reading is on the running counter. */
    val bootIdentifierSource: FSTimeBasisBootIdentifierSource

    /**
     * How far the uptime counter and the system clock may disagree about the time passed since the sync for the stored
     * uptime reading still to count as being on the running counter, or `null` to never accept that as proof. It is
     * used only when neither the stored basis nor [bootIdentifierSource] has a boot identifier.
     */
    val uptimeConsistencyTolerance: Duration?

    /** Anchors [system][FSTimeBasisPersistence.Companion.system]. */
    companion object
}

/** How far an [FSTimeBasisClock] trusts a persisted basis when it starts. */
enum class FSTimeBasisPersistenceTrust {
    /** Nothing is restored. The basis is absent until a sync succeeds. The basis is still written. */
    None,

    /**
     * A persisted basis is restored only when its uptime reading is provably on the running uptime counter. On the JVM
     * this never restores.
     */
    SameBootOnly,

    /** As [SameBootOnly]; otherwise the basis is restored through the system clock. */
    WallClockAllowed,
}

/**
 * Creates an [FSTimeBasisPersistence].
 *
 * @param storage where the basis is kept
 * @param trust which ways of restoring a persisted basis are allowed
 * @param maxAge how long after its sync a persisted basis may still be restored; a negative value is treated as zero,
 * which restores nothing
 * @param bootIdentifierSource identifies the current boot; [FSTimeBasisBootIdentifierSource.Companion.none] on
 * platforms without a boot identifier
 * @param uptimeConsistencyTolerance how far the uptime counter and the system clock may disagree about the time passed
 * since the sync for the stored uptime reading still to count as being on the running counter, or `null` to never
 * accept that as proof. Set it only where readings of the [FSTimeBasisUptimeSource] stay comparable after the process
 * restarts, as in a browser; with the JVM's counter it would accept a coincidence. A negative value is treated as zero.
 * @return the configuration
 */
fun FSTimeBasisPersistence(
    storage: FSTimeBasisStorage,
    trust: FSTimeBasisPersistenceTrust = FSTimeBasisPersistenceTrust.SameBootOnly,
    maxAge: Duration = Duration.INFINITE,
    bootIdentifierSource: FSTimeBasisBootIdentifierSource = FSTimeBasisBootIdentifierSource.none(),
    uptimeConsistencyTolerance: Duration? = null,
): FSTimeBasisPersistence {
    return FSTimeBasisPersistenceData(
        storage = storage,
        trust = trust,
        maxAge = maxAge.coerceAtLeast(Duration.ZERO),
        bootIdentifierSource = bootIdentifierSource,
        uptimeConsistencyTolerance = uptimeConsistencyTolerance?.coerceAtLeast(Duration.ZERO),
    )
}

private data class FSTimeBasisPersistenceData(
    override val storage: FSTimeBasisStorage,
    override val trust: FSTimeBasisPersistenceTrust,
    override val maxAge: Duration,
    override val bootIdentifierSource: FSTimeBasisBootIdentifierSource,
    override val uptimeConsistencyTolerance: Duration?,
): FSTimeBasisPersistence

/**
 * Creates the [FSTimeBasisPersistence] of the platform: the basis is kept in
 * [FSTimeBasisStorage.system][FSTimeBasisStorage.Companion.system] under [key], and the current boot is identified by
 * [FSTimeBasisBootIdentifierSource.system][FSTimeBasisBootIdentifierSource.Companion.system].
 *
 * The implementation depends on the platform:
 * - Android and iOS: a persisted basis counts as being on the running uptime counter when the device has not rebooted
 * since, as told by the boot identifier. Only when the device reports no boot identifier is the basis validated by
 * [uptimeConsistencyTolerance] instead. On Android it needs the application context, which
 * `FSTimeBasisAndroidStartupInitializer` captures.
 * - JVM: there is no boot identifier and the uptime counter starts anew with every process, so a persisted basis is
 * restored only through the system clock, when [trust] is [FSTimeBasisPersistenceTrust.WallClockAllowed].
 * [uptimeConsistencyTolerance] is ignored: with a counter that restarts, an agreement would be a coincidence. The store
 * belongs to the operating system's user, not to the application, so two applications that keep the default [key] share
 * one basis.
 * - Browser (JS and WasmJs): the basis is shared by every page of the origin, so that only the first page of a browser
 * session has to reach the time endpoint. A browser has no boot identifier, so a stored basis is validated by
 * consistency: the time passed since its sync is measured on the uptime counter and on the system clock, and when the
 * two agree within [uptimeConsistencyTolerance] the basis is restored as fully trusted. When they disagree, the browser
 * was restarted, the device slept in a way the uptime counter did not count, or the system clock changed; the basis is
 * then discarded, or restored through the system clock if [trust] allows it.
 *
 * For another store or boot identifier, use the [FSTimeBasisPersistence] function.
 *
 * @param trust which ways of restoring a persisted basis are allowed
 * @param maxAge how long after its sync a persisted basis may still be restored
 * @param key the key the basis is kept under; see [FSTimeBasisStorage.system][FSTimeBasisStorage.Companion.system]
 * @param uptimeConsistencyTolerance how far the uptime counter and the system clock may disagree about the time passed
 * since the sync for a stored uptime reading without a boot identifier still to count as being on the running counter,
 * or `null` to never accept that as proof. Ignored on the JVM.
 * @return the configuration
 * @throws IllegalStateException on Android, if the application has not registered
 * `FSTimeBasisAndroidStartupInitializer` with `androidx.startup`
 */
expect fun FSTimeBasisPersistence.Companion.system(
    trust: FSTimeBasisPersistenceTrust = FSTimeBasisPersistenceTrust.SameBootOnly,
    maxAge: Duration = Duration.INFINITE,
    key: String = FSTimeBasisStorage.DEFAULT_KEY,
    uptimeConsistencyTolerance: Duration? = 2.seconds,
): FSTimeBasisPersistence
