@file:JvmName("FSTimeBasisTrustedTimeUtil")

package com.fsryan.util.timebasis.android.trustedtime

import com.fsryan.util.timebasis.FSTimeBasisSource
import kotlin.time.Duration.Companion.milliseconds

private const val DEFAULT_TIMEOUT_MILLISECONDS = 10_000L

/**
 * Creates a source backed by Google's TrustedTime API, with the timeout in milliseconds, for callers that cannot pass a
 * `Duration`, such as Java. From Java this is
 * `FSTimeBasisTrustedTimeUtil.trustedTimeSource(FSTimeBasisSource.Companion, ...)`; Kotlin callers use [trustedTime],
 * whose rules apply here too.
 *
 * @receiver the companion of [FSTimeBasisSource], which anchors this function
 * @param id the name of this source
 * @param timeoutMilliseconds how long connecting to Google Play services may take, in milliseconds
 * @return the source
 * @throws IllegalStateException if the application has not registered [FSTimeBasisTrustedTimeAndroidStartupInitializer]
 */
@JvmOverloads
fun FSTimeBasisSource.Companion.trustedTimeSource(
    id: String = "trusted-time",
    timeoutMilliseconds: Long = DEFAULT_TIMEOUT_MILLISECONDS,
): FSTimeBasisSource {
    return trustedTime(id, timeoutMilliseconds.milliseconds)
}
