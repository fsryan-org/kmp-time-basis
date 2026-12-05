package com.fsryan.util.timebasis

import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.io.IOException

/**
 * Android: keeps the basis in a file in the application's `noBackupFilesDir`, which is left out of Auto Backup and of
 * device-to-device transfers, with the application context that [FSTimeBasisAndroidStartupInitializer] captures.
 */
actual fun FSTimeBasisStorage.Companion.system(key: String): FSTimeBasisStorage {
    val fileName = storageFileName(key)
    val directory = File(requireApplicationContext().noBackupFilesDir, STORAGE_DIRECTORY_NAME)
    return FSTimeBasisNoBackupFileStorage(File(directory, fileName))
}

/**
 * Keeps one value in [file]. A write goes to a new file in the same directory that then replaces [file], so a reader,
 * in this process or another, sees the old value or the new one and never part of one.
 */
private class FSTimeBasisNoBackupFileStorage(private val file: File): FSTimeBasisStorage {
    override suspend fun read(): String? {
        return try {
            file.readText()
        } catch (_: FileNotFoundException) {
            null
        }
    }

    override suspend fun write(value: String) {
        val directory = checkNotNull(file.parentFile)
        if (!directory.isDirectory && !directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Could not create $directory")
        }
        // A "%" that two hexadecimal digits do not follow begins no key's file name, so the two never collide.
        val written = File.createTempFile("%write-", ".tmp", directory)
        try {
            FileOutputStream(written).use { output ->
                output.write(value.encodeToByteArray())
                output.fd.sync()
            }
            if (!written.renameTo(file)) {
                throw IOException("Could not replace $file")
            }
        } finally {
            written.delete()
        }
    }

    override suspend fun clear() {
        if (!file.delete() && file.exists()) {
            throw IOException("Could not delete $file")
        }
    }
}
