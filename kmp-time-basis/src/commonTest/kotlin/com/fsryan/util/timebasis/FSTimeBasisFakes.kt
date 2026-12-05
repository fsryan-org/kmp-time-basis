package com.fsryan.util.timebasis

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlin.random.Random
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Instant

/** A random instant between 2001 and 2033, with nanosecond precision. */
internal fun randomInstant(): Instant {
    return Instant.fromEpochSeconds(Random.nextLong(1_000_000_000L, 2_000_000_000L), Random.nextInt(0, 1_000_000_000))
}

/** A random uptime reading of up to 30 days, with nanosecond precision. */
internal fun randomUptime(): Duration = Random.nextLong(0L, 30.days.inWholeNanoseconds).nanoseconds

/** A random duration from 1 millisecond up to [max], with nanosecond precision. */
internal fun randomDuration(max: Duration = 10.days): Duration {
    return Random.nextLong(1.milliseconds.inWholeNanoseconds, max.inWholeNanoseconds).nanoseconds
}

/** A random identifier that includes the characters the persisted format has to escape. */
internal fun randomId(): String = "id|${Random.nextLong()}%${Random.nextInt()}"

/** An uptime counter that only moves when a test moves it. */
internal class FSFakeTimeBasisUptimeSource(var now: Duration = randomUptime()): FSTimeBasisUptimeSource {
    override fun uptime(): Duration = now
}

/**
 * An uptime counter that moves with the virtual time of [scheduler], from a random start. [ranAhead] is uptime that
 * passed while no timer ran, as while a device sleeps.
 */
internal class FSVirtualTimeUptimeSource(
    private val scheduler: TestCoroutineScheduler,
    private val start: Duration = randomUptime(),
): FSTimeBasisUptimeSource {
    var ranAhead: Duration = Duration.ZERO

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun uptime(): Duration = start + scheduler.currentTime.milliseconds + ranAhead
}

/** A system clock that only moves when a test moves it. */
internal class FSFakeTimeBasisSystemClock(var now: Instant = randomInstant()): Clock {
    override fun now(): Instant = now
}

/** A source that answers with whatever [onSample] returns or throws, and counts how often it was asked. */
internal class FSFakeTimeBasisSource(
    override val id: String = randomId(),
    override val type: FSTimeBasisSourceType = FSTimeBasisSourceType.entries.random(),
    private val onSample: suspend (FSTimeBasisUptimeSource) -> FSTimeBasisSample,
): FSTimeBasisSource {
    var sampleCount: Int = 0
        private set

    override suspend fun sample(uptimeSource: FSTimeBasisUptimeSource): FSTimeBasisSample {
        sampleCount++
        return onSample(uptimeSource)
    }
}

/** A boot identifier a test sets. */
internal class FSFakeTimeBasisBootIdentifierSource(var bootIdentifier: String?): FSTimeBasisBootIdentifierSource {
    override fun bootIdentifier(): String? = bootIdentifier
}

/** An in-memory store. Emitting to [otherInstanceWrites] plays the part of another tab writing. */
internal class FSFakeTimeBasisStorage(var stored: String? = null): FSTimeBasisStorage {
    val otherInstanceWrites = MutableSharedFlow<String>()

    override suspend fun read(): String? = stored

    override suspend fun write(value: String) {
        stored = value
    }

    override suspend fun clear() {
        stored = null
    }

    override val updates: Flow<String>
        get() = otherInstanceWrites
}
