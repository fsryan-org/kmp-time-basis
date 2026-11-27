package com.fsryan.util.timebasis

/**
 * Somewhere an [FSTimeBasisClock] can get the time from.
 *
 * Consumers may implement this interface. The built-in sources are extensions on [FSTimeBasisSource.Companion]:
 * [function][FSTimeBasisSource.Companion.function] in this module on every target, an SNTP source on the targets that
 * can open a UDP socket, and the HTTP, Ktor and TrustedTime sources in their own modules.
 *
 * Sources are injected into [FSTimeBasisClock] as an ordered list and tried in that order.
 */
interface FSTimeBasisSource {
    /**
     * The name the consumer gave this source. It is copied to [FSTimeBasis.sourceId] and
     * [FSTimeBasisSyncFailure.sourceId], so it must be unique among the sources of one clock.
     */
    val id: String

    /** What kind of source this is; copied to [FSTimeBasis.sourceType]. */
    val type: FSTimeBasisSourceType

    /**
     * Asks the source for the time once.
     *
     * An implementation reads [uptimeSource] as close as it can to the moment the time it returns was true, and must
     * not read the system clock to produce the time. It should fail with an [FSTimeBasisSourceException] so that the
     * failure reaches [FSTimeBasisSyncStatus.Failed] with a reason; any other exception is reported as
     * [FSTimeBasisSyncFailureReason.Unknown]. It must let a `CancellationException` propagate.
     *
     * @param uptimeSource the uptime counter the calling clock projects time with; [FSTimeBasisSample.uptime] must be a
     * reading of this counter
     * @return the time, the uptime reading at which it was true, and its error bound
     * @throws FSTimeBasisSourceException if the source could not produce a time
     */
    suspend fun sample(uptimeSource: FSTimeBasisUptimeSource): FSTimeBasisSample

    /** Anchors the built-in sources, such as [function][FSTimeBasisSource.Companion.function]. */
    companion object
}

/**
 * The failure of an [FSTimeBasisSource] to produce a time.
 *
 * An implementation of [FSTimeBasisSource] throws this from [FSTimeBasisSource.sample] to say why it failed.
 *
 * @property reason the category of the failure, reported in [FSTimeBasisSyncFailure.reason]
 * @param message a description of the failure, reported in [FSTimeBasisSyncFailure.message]
 * @param cause the exception that caused the failure, or `null` when there is none
 */
class FSTimeBasisSourceException(
    val reason: FSTimeBasisSyncFailureReason,
    message: String,
    cause: Throwable? = null,
): Exception(message, cause)

/** Why an [FSTimeBasisSource] failed to produce a time. */
enum class FSTimeBasisSyncFailureReason {
    /** The source did not answer in time. */
    Timeout,

    /** The source could not be reached: name resolution, the socket or the request failed. */
    Network,

    /** The source answered, but the answer was malformed or failed validation. */
    InvalidResponse,

    /** The source exists but has no time to give, such as Play services being absent or a server refusing. */
    Unavailable,

    /** The source failed with an exception that was not an [FSTimeBasisSourceException]. */
    Unknown,
}
