package com.fsryan.util.timebasis

/** Browser: there is no boot identifier, so the identifier is always `null`. */
actual fun FSTimeBasisBootIdentifierSource.Companion.system(): FSTimeBasisBootIdentifierSource = none()
