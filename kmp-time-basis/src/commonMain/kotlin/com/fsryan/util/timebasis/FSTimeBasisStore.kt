package com.fsryan.util.timebasis

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.mapNotNull
import kotlin.time.Clock

/**
 * The clock's view of its persistence: bases in and out, with the encoding, the trust rules and the failures of the
 * consumer's store kept behind it. The store is best effort, so no member fails: a failing store behaves like an empty
 * one.
 */
internal interface FSTimeBasisStore {
    /** Every basis another instance stores that may be used here. */
    val restorableUpdates: Flow<FSTimeBasis>

    /** Returns the stored basis as it may be used now, or `null` when there is none or it may not be restored. */
    suspend fun restore(): FSTimeBasis?

    /** Stores [synced] with the boot identifier of the current boot. */
    suspend fun save(synced: FSTimeBasis)
}

internal fun FSTimeBasisStore(
    persistence: FSTimeBasisPersistence,
    uptimeSource: FSTimeBasisUptimeSource,
    systemClock: Clock,
): FSTimeBasisStore {
    return FSTimeBasisStoreImpl(persistence = persistence, uptimeSource = uptimeSource, systemClock = systemClock)
}

private class FSTimeBasisStoreImpl(
    private val persistence: FSTimeBasisPersistence,
    private val uptimeSource: FSTimeBasisUptimeSource,
    private val systemClock: Clock,
): FSTimeBasisStore {
    override val restorableUpdates: Flow<FSTimeBasis>
        get() = updatesOrNone().mapNotNull { written -> ignoringFailures { restorable(written) } }.catch { }

    override suspend fun restore(): FSTimeBasis? {
        return ignoringFailures { persistence.storage.read()?.let { restorable(it) } }
    }

    override suspend fun save(synced: FSTimeBasis) {
        ignoringFailures {
            val bootIdentifier = persistence.bootIdentifierSource.bootIdentifier()
            persistence.storage.write(encodePersistedBasis(synced, bootIdentifier))
        }
    }

    private fun updatesOrNone(): Flow<String> {
        if (persistence.trust == FSTimeBasisPersistenceTrust.None) {
            return emptyFlow()
        }
        return ignoringFailures { persistence.storage.updates } ?: emptyFlow()
    }

    private fun restorable(encoded: String): FSTimeBasis? {
        val persisted = decodePersistedBasis(encoded) ?: return null
        return restoreBasis(
            persisted = persisted,
            uptimeNow = uptimeSource.uptime(),
            systemTimeNow = systemClock.now(),
            bootIdentifierNow = persistence.bootIdentifierSource.bootIdentifier(),
            persistence = persistence,
        )
    }

    private inline fun <T> ignoringFailures(block: () -> T): T? {
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Nothing to do, and nobody to tell: a failing store is the same as no store.
            null
        }
    }
}
