package com.fsryan.util.timebasis

import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.value
import platform.darwin.sysctlbyname
import platform.posix.size_tVar

private const val BOOT_SESSION_UUID_SYSCTL = "kern.bootsessionuuid"

/** iOS: reads the kernel's boot session UUID, `kern.bootsessionuuid`. */
actual fun FSTimeBasisBootIdentifierSource.Companion.system(): FSTimeBasisBootIdentifierSource {
    return FSTimeBasisBootIdentifierSource { bootSessionUuid() }
}

/** Reads `kern.bootsessionuuid`, or returns `null` if the kernel does not report one. */
@OptIn(ExperimentalForeignApi::class)
private fun bootSessionUuid(): String? {
    return memScoped {
        val size = alloc<size_tVar>()
        if (sysctlbyname(BOOT_SESSION_UUID_SYSCTL, null, size.ptr, null, 0u) != 0 || size.value == 0uL) {
            return null
        }
        val buffer = allocArray<ByteVar>(size.value.toInt())
        val status = sysctlbyname(BOOT_SESSION_UUID_SYSCTL, buffer, size.ptr, null, 0u)
        if (status == 0) buffer.toKString().ifEmpty { null } else null
    }
}
