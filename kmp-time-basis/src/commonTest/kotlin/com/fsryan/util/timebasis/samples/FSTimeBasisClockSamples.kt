package com.fsryan.util.timebasis.samples

import com.fsryan.util.timebasis.system
import com.fsryan.util.timebasis.FSTimeBasisClock
import com.fsryan.util.timebasis.FSTimeBasisSource
import com.fsryan.util.timebasis.FSTimeBasisUptimeSource
import com.fsryan.util.timebasis.function
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlin.time.Clock
import kotlin.time.Instant

internal suspend fun fsTimeBasisClockSample(fetchTimeFromServer: suspend () -> Instant) {
    val clock = FSTimeBasisClock(
        sources = listOf(FSTimeBasisSource.function(id = "my-server", fetch = fetchTimeFromServer)),
    )

    // An event that happens before the first sync is recorded with an uptime reading and the system time.
    val eventUptime = FSTimeBasisUptimeSource.system().uptime()
    val eventSystemTime = Clock.System.now()

    clock.sync()
    val basis = clock.basis.filterNotNull().first()

    // Once a basis exists, the uptime reading gives the true time of the event,
    val eventTime: Instant = basis.timeAtUptime(eventUptime)
    // and the system time is the last resort, for when the uptime reading did not survive a reboot.
    val eventTimeIfRebooted: Instant = basis.timeAtSystemTime(eventSystemTime)

    println("The event happened at $eventTime ($eventTimeIfRebooted by the system clock); it is now ${clock.now()}")
}
