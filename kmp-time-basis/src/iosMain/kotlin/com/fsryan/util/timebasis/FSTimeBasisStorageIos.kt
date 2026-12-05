package com.fsryan.util.timebasis

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringWithContentsOfURL
import platform.Foundation.writeToURL

/**
 * iOS: keeps the basis in a file in the application's `Library/Application Support` directory, marked to be left out
 * of iCloud and computer backups.
 */
actual fun FSTimeBasisStorage.Companion.system(key: String): FSTimeBasisStorage {
    return FSTimeBasisNoBackupFileStorage(storageFileName(key))
}

/**
 * Keeps one value in the file [fileName] of the library's directory. Writes are atomic, so a reader sees the old value
 * or the new one and never part of one.
 */
@OptIn(ExperimentalForeignApi::class)
private class FSTimeBasisNoBackupFileStorage(private val fileName: String): FSTimeBasisStorage {
    private val fileManager: NSFileManager
        get() = NSFileManager.defaultManager

    override suspend fun read(): String? {
        val file = file()
        if (!fileManager.fileExistsAtPath(checkNotNull(file.path))) {
            return null
        }
        return foundationCall("read $file") { error ->
            NSString.stringWithContentsOfURL(file, encoding = NSUTF8StringEncoding, error = error)
        }
    }

    override suspend fun write(value: String) {
        val directory = directory()
        foundationCall("create $directory") { error ->
            fileManager.createDirectoryAtURL(directory, withIntermediateDirectories = true, attributes = null, error)
        }
        excludeFromBackup(directory)
        val file = file()
        foundationCall("write $file") { error ->
            @Suppress("CAST_NEVER_SUCCEEDS") // A Kotlin String is an NSString on Apple platforms.
            (value as NSString).writeToURL(file, atomically = true, encoding = NSUTF8StringEncoding, error = error)
        }
        // The atomic write replaced the file, so the mark goes on the new one. The directory's mark covers it as well.
        excludeFromBackup(file)
    }

    override suspend fun clear() {
        val file = file()
        if (fileManager.fileExistsAtPath(checkNotNull(file.path))) {
            foundationCall("delete $file") { error -> fileManager.removeItemAtURL(file, error) }
        }
    }

    private fun excludeFromBackup(url: NSURL) {
        foundationCall("exclude $url from backups") { error ->
            url.setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = error)
        }
    }

    private fun directory(): NSURL {
        val applicationSupport = foundationCall("find the Application Support directory") { error ->
            fileManager.URLForDirectory(
                directory = NSApplicationSupportDirectory,
                inDomain = NSUserDomainMask,
                appropriateForURL = null,
                create = false,
                error = error,
            )
        }
        return checkNotNull(applicationSupport.URLByAppendingPathComponent(STORAGE_DIRECTORY_NAME, isDirectory = true))
    }

    private fun file(): NSURL = checkNotNull(directory().URLByAppendingPathComponent(fileName, isDirectory = false))
}

/**
 * Calls a Foundation method that reports failure through an `NSError` pointer and returns `false` or `nil` on failure,
 * and returns its result.
 *
 * @throws IllegalStateException if the method fails, with the action that failed and Foundation's description
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun <T : Any> foundationCall(action: String, call: (CPointer<ObjCObjectVar<NSError?>>) -> T?): T {
    return memScoped {
        val reported = alloc<ObjCObjectVar<NSError?>>()
        val result = call(reported.ptr)
        check(result != null && result != false) {
            "Could not $action: ${reported.value?.localizedDescription ?: "no reason given"}"
        }
        result
    }
}
