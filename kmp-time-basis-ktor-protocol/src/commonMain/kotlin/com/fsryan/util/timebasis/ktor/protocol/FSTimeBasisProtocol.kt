@file:JvmName("FSTimeBasisProtocolFactory")

package com.fsryan.util.timebasis.ktor.protocol

import kotlin.jvm.JvmName
import kotlin.jvm.JvmOverloads
import kotlin.time.Instant

private const val NANOSECOND_DIGITS = 9
private const val TOKEN_PUNCTUATION = "!#$%&'*+-.^_`|~"

/**
 * The wire contract between the Ktor server route and the Ktor client source of this library: which response header
 * carries the time, and how the time is written.
 *
 * Create one with the [FSTimeBasisProtocol] function, and pass the same value to the server route and to the client
 * source. Values are immutable, and two protocols with the same [headerName] are equal.
 *
 * The server answers `HEAD` with the header set to the time at which it handled the request. The client takes that to
 * be the time at the midpoint of the round trip.
 */
interface FSTimeBasisProtocol {
    /**
     * The name of the response header that carries the time.
     *
     * This is a wire contract: a server and the clients deployed against it must agree on it. A browser client on
     * another origin can read the header only if the server names it in `Access-Control-Expose-Headers`.
     */
    val headerName: String

    /**
     * Writes [time] the way the header carries it: ISO-8601, in UTC with the `Z` designator, always with nine
     * fractional digits, such as `2026-11-27T10:15:30.123000000Z`.
     *
     * @param time the time to write
     * @return the header value
     */
    fun format(time: Instant): String

    /**
     * Reads a header value written by [format]. Any ISO-8601 date and time with a UTC designator or an offset is
     * accepted, with or without fractional seconds.
     *
     * @param value the header value; surrounding whitespace is ignored
     * @return the time
     * @throws IllegalArgumentException if [value] is not such a date and time
     */
    fun parse(value: String): Instant

    /** Holds [DEFAULT_HEADER_NAME]. */
    companion object {
        /**
         * The header name used when none is chosen.
         *
         * This is a wire contract: changing it breaks every client and server deployed with the default.
         */
        const val DEFAULT_HEADER_NAME: String = "X-Time-Basis"
    }
}

/**
 * Creates an [FSTimeBasisProtocol]. From Java this is `FSTimeBasisProtocolFactory.create(...)`.
 *
 * @param headerName the name of the response header that carries the time
 * @return the protocol
 * @throws IllegalArgumentException if [headerName] is empty or has a character that an HTTP header name may not have:
 * anything but ASCII letters, digits and ``!#$%&'*+-.^_`|~``
 */
@JvmName("create")
@JvmOverloads
fun FSTimeBasisProtocol(headerName: String = FSTimeBasisProtocol.DEFAULT_HEADER_NAME): FSTimeBasisProtocol {
    require(headerName.isNotEmpty() && headerName.all(::isTokenCharacter)) {
        "'$headerName' is not a valid HTTP header name"
    }
    return FSTimeBasisProtocolData(headerName)
}

private fun isTokenCharacter(character: Char): Boolean {
    return character in 'a'..'z' || character in 'A'..'Z' || character in '0'..'9' || character in TOKEN_PUNCTUATION
}

private data class FSTimeBasisProtocolData(override val headerName: String): FSTimeBasisProtocol {
    override fun format(time: Instant): String {
        // Instant.toString() drops a zero fraction and trims others to 3 or 6 digits; the header never does.
        val wholeSeconds = Instant.fromEpochSeconds(time.epochSeconds).toString().removeSuffix("Z")
        val fraction = time.nanosecondsOfSecond.toString().padStart(NANOSECOND_DIGITS, '0')
        return "$wholeSeconds.${fraction}Z"
    }

    override fun parse(value: String): Instant = Instant.parse(value.trim())
}
