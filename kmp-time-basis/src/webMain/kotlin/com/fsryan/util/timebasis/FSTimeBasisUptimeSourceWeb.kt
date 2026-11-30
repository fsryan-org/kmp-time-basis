package com.fsryan.util.timebasis

import kotlin.js.JsAny
import kotlin.time.Duration.Companion.milliseconds

/**
 * Browser: reads `performance.now()`, which starts at zero when the page loads, so readings are comparable only within
 * one page. Browsers may coarsen its resolution.
 */
actual fun FSTimeBasisUptimeSource.Companion.system(): FSTimeBasisUptimeSource {
    return FSTimeBasisUptimeSource { performance.now().milliseconds }
}

private external interface Performance: JsAny {
    fun now(): Double
}

private external val performance: Performance
