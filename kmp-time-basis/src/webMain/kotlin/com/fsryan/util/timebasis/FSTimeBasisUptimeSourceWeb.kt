package com.fsryan.util.timebasis

import kotlin.js.JsAny
import kotlin.time.Duration.Companion.milliseconds

/**
 * Browser: reads `performance.timeOrigin + performance.now()`, so that readings taken on different pages of one browser
 * session are comparable. Browsers may coarsen its resolution.
 */
actual fun FSTimeBasisUptimeSource.Companion.system(): FSTimeBasisUptimeSource {
    return FSTimeBasisUptimeSource { (performance.timeOrigin + performance.now()).milliseconds }
}

private external interface Performance: JsAny {
    val timeOrigin: Double

    fun now(): Double
}

private external val performance: Performance
