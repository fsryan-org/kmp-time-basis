package com.fsryan.util.timebasis

/**
 * The kind of time source that produced an [FSTimeBasis].
 *
 * The entry names are a wire contract: a persisted basis stores its source type by name, so renaming an entry makes
 * every basis persisted by an earlier version unreadable.
 */
enum class FSTimeBasisSourceType {
    /** SNTP over UDP. */
    Sntp,

    /** An HTTP request made through a Ktor `HttpClient`. */
    Http,

    /** Google's TrustedTime API on Android. */
    TrustedTime,

    /** A function supplied by the consumer that returns the time as an ISO-8601 string. */
    Function,
}
