@file:JvmName("FSTimeBasisUtil")
@file:JvmMultifileClass

package com.fsryan.util.timebasis

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

private const val DEFAULT_SAMPLES = 3
private const val DEFAULT_FETCH_TIMEOUT_MILLISECONDS = 10_000L
private const val DEFAULT_QUERY_TIMEOUT_MILLISECONDS = 2_000L
private const val DEFAULT_ROOT_LIMIT_MILLISECONDS = 1_000L
private const val DEFAULT_NTP_PORT = 123

/** A maximum age in milliseconds that means "no limit"; see [create][FSTimeBasisPersistence.Companion.create]. */
const val FS_TIME_BASIS_NO_MAX_AGE: Long = Long.MAX_VALUE

/**
 * Creates an SNTP source from limits in milliseconds, for callers that cannot pass a `Duration`, such as Java. From
 * Java this is `FSTimeBasisUtil.sntpSource(FSTimeBasisSource.Companion, ...)`; Kotlin callers use
 * [sntp][FSTimeBasisSource.Companion.sntp], whose rules apply here too.
 *
 * @receiver the companion of [FSTimeBasisSource], which anchors this function
 * @param servers the NTP servers to query, as host names or addresses
 * @param id the name of this source
 * @param port the UDP port of the servers
 * @param samplesPerServer how many times each server is queried per sync
 * @param queryTimeoutMilliseconds how long one query may take, in milliseconds
 * @param maxRootDelayMilliseconds the largest root delay a reply may report, in milliseconds
 * @param maxRootDispersionMilliseconds the largest root dispersion a reply may report, in milliseconds
 * @return the source
 * @throws IllegalArgumentException if [servers] is empty
 */
@JvmOverloads
fun FSTimeBasisSource.Companion.sntpSource(
    servers: List<String>,
    id: String = "sntp",
    port: Int = DEFAULT_NTP_PORT,
    samplesPerServer: Int = DEFAULT_SAMPLES,
    queryTimeoutMilliseconds: Long = DEFAULT_QUERY_TIMEOUT_MILLISECONDS,
    maxRootDelayMilliseconds: Long = DEFAULT_ROOT_LIMIT_MILLISECONDS,
    maxRootDispersionMilliseconds: Long = DEFAULT_ROOT_LIMIT_MILLISECONDS,
): FSTimeBasisSource {
    return sntp(
        servers = servers,
        id = id,
        port = port,
        samplesPerServer = samplesPerServer,
        queryTimeout = queryTimeoutMilliseconds.milliseconds,
        maxRootDelay = maxRootDelayMilliseconds.milliseconds,
        maxRootDispersion = maxRootDispersionMilliseconds.milliseconds,
    )
}

/**
 * Creates a source backed by a blocking function that returns the time, for callers that cannot write a `suspend`
 * function, such as Java. From Java this is `FSTimeBasisUtil.blockingFunctionSource(FSTimeBasisSource.Companion, ...)`;
 * Kotlin callers use [function][FSTimeBasisSource.Companion.function], whose rules for sampling and for failures apply
 * here too.
 *
 * [fetch] is called on a background thread that may block, and that thread is interrupted when the sync is canceled or
 * [timeoutMilliseconds] passes.
 *
 * @receiver the companion of [FSTimeBasisSource], which anchors this function
 * @param id the name of this source
 * @param fetch returns the current time
 * @param type what kind of source [fetch] is
 * @param samples how many times [fetch] is called per sync; a value below 1 is treated as 1
 * @param timeoutMilliseconds how long one call to [fetch] may take, in milliseconds
 * @return the source
 */
@JvmOverloads
fun FSTimeBasisSource.Companion.blockingFunctionSource(
    id: String,
    fetch: FSTimeBasisBlockingFetch,
    type: FSTimeBasisSourceType = FSTimeBasisSourceType.Function,
    samples: Int = DEFAULT_SAMPLES,
    timeoutMilliseconds: Long = DEFAULT_FETCH_TIMEOUT_MILLISECONDS,
): FSTimeBasisSource {
    return function(id, type, samples, timeoutMilliseconds.milliseconds) {
        runInterruptible(Dispatchers.IO) { fetch.fetch() }
    }
}

/**
 * Creates an [FSTimeBasisPersistence] over a blocking store, with the maximum age in milliseconds, for callers that
 * cannot pass a `Duration` or write a `suspend` function, such as Java. From Java this is
 * `FSTimeBasisUtil.create(FSTimeBasisPersistence.Companion, ...)`; Kotlin callers use the [FSTimeBasisPersistence]
 * function.
 *
 * @receiver the companion of [FSTimeBasisPersistence], which anchors this function
 * @param storage where the basis is kept
 * @param trust which ways of restoring a persisted basis are allowed
 * @param maxAgeMilliseconds how long after its sync a persisted basis may still be restored, in milliseconds;
 * [FS_TIME_BASIS_NO_MAX_AGE] for no limit
 * @param bootIdentifierSource identifies the current boot
 * @return the configuration
 */
@JvmOverloads
fun FSTimeBasisPersistence.Companion.create(
    storage: FSTimeBasisBlockingStorage,
    trust: FSTimeBasisPersistenceTrust = FSTimeBasisPersistenceTrust.SameBootOnly,
    maxAgeMilliseconds: Long = FS_TIME_BASIS_NO_MAX_AGE,
    bootIdentifierSource: FSTimeBasisBootIdentifierSource = FSTimeBasisBootIdentifierSource.none(),
): FSTimeBasisPersistence {
    return FSTimeBasisPersistence(
        storage = FSTimeBasisBlockingStorageAdapter(storage),
        trust = trust,
        maxAge = maxAgeOf(maxAgeMilliseconds),
        bootIdentifierSource = bootIdentifierSource,
    )
}

/**
 * Creates the [FSTimeBasisPersistence] of the platform with the maximum age in milliseconds, for callers that cannot
 * pass a `Duration`, such as Java. From Java this is `FSTimeBasisUtil.system(FSTimeBasisPersistence.Companion, ...)`;
 * Kotlin callers use the [system][FSTimeBasisPersistence.Companion.system] that takes a duration, whose rules apply
 * here too.
 *
 * @receiver the companion of [FSTimeBasisPersistence], which anchors this function
 * @param trust which ways of restoring a persisted basis are allowed
 * @param maxAgeMilliseconds how long after its sync a persisted basis may still be restored, in milliseconds;
 * [FS_TIME_BASIS_NO_MAX_AGE] for no limit
 * @return the configuration
 * @throws IllegalStateException on Android, if the application has not registered
 * `FSTimeBasisAndroidStartupInitializer` with `androidx.startup`
 */
fun FSTimeBasisPersistence.Companion.system(
    trust: FSTimeBasisPersistenceTrust,
    maxAgeMilliseconds: Long,
): FSTimeBasisPersistence {
    return system(trust = trust, maxAge = maxAgeOf(maxAgeMilliseconds))
}

/**
 * Creates an [FSTimeBasisResync] with its durations in milliseconds, for callers that cannot pass a `Duration`, such as
 * Java. From Java this is `FSTimeBasisUtil.create(FSTimeBasisResync.Companion, ...)`; Kotlin callers use the
 * [FSTimeBasisResync] function, whose rules apply here too.
 *
 * @receiver the companion of [FSTimeBasisResync], which anchors this function
 * @param intervalMilliseconds how long after the sync of the current basis the next sync is due, in milliseconds; at
 * least one minute; one hour when not given
 * @param firstRetryDelayMilliseconds how long to wait after a failed sync before retrying, in milliseconds; 30 seconds
 * when not given; a value above the interval is treated as the interval
 * @param maxRetryDelayMilliseconds the cap for the doubling wait between retries, in milliseconds; the interval when
 * not given; clamped to the range from the first retry delay to the interval
 * @return the configuration
 * @throws IllegalArgumentException if [intervalMilliseconds] is shorter than one minute, or if
 * [firstRetryDelayMilliseconds] is not positive
 */
@JvmOverloads
fun FSTimeBasisResync.Companion.create(
    intervalMilliseconds: Long = DEFAULT_RESYNC_INTERVAL.inWholeMilliseconds,
    firstRetryDelayMilliseconds: Long = DEFAULT_RESYNC_FIRST_RETRY_DELAY.inWholeMilliseconds,
    maxRetryDelayMilliseconds: Long = intervalMilliseconds,
): FSTimeBasisResync {
    return FSTimeBasisResync(
        interval = intervalMilliseconds.milliseconds,
        firstRetryDelay = firstRetryDelayMilliseconds.milliseconds,
        maxRetryDelay = maxRetryDelayMilliseconds.milliseconds,
    )
}

internal fun maxAgeOf(maxAgeMilliseconds: Long): Duration {
    return if (maxAgeMilliseconds == FS_TIME_BASIS_NO_MAX_AGE) Duration.INFINITE else maxAgeMilliseconds.milliseconds
}

/**
 * A blocking function that returns the current time; see
 * [blockingFunctionSource][FSTimeBasisSource.Companion.blockingFunctionSource].
 */
fun interface FSTimeBasisBlockingFetch {
    /**
     * Returns the current time. From Java, `Instant.Companion.fromEpochMilliseconds(...)` makes one from milliseconds
     * since the epoch, and `Instant.Companion.parse(...)` from an ISO-8601 date and time that carries a UTC designator
     * or an offset.
     *
     * @return the time
     * @throws Exception if the time could not be fetched; the sample then fails
     */
    @Throws(Exception::class)
    fun fetch(): Instant
}

/**
 * A store of one string that blocks while it reads and writes: [FSTimeBasisStorage] for callers that cannot write
 * `suspend` functions, such as Java. Pass one to [create][FSTimeBasisPersistence.Companion.create].
 *
 * It is called on the thread that creates the clock and on the clock's background thread, so it must answer quickly.
 */
interface FSTimeBasisBlockingStorage {
    /**
     * Returns what the last [write] stored.
     *
     * @return the stored string, or `null` when nothing is stored
     */
    fun read(): String?

    /**
     * Stores [value], replacing what was stored before.
     *
     * @param value the string to store
     */
    fun write(value: String)

    /** Removes what was stored, so that the next [read] returns `null`. */
    fun clear()
}

private class FSTimeBasisBlockingStorageAdapter(private val storage: FSTimeBasisBlockingStorage): FSTimeBasisStorage {
    override suspend fun read(): String? = storage.read()

    override suspend fun write(value: String) {
        storage.write(value)
    }

    override suspend fun clear() {
        storage.clear()
    }
}
