package com.fsryan.util.timebasis

/** The directory, inside the platform's directory that is never backed up, that holds the files of the stores. */
internal const val STORAGE_DIRECTORY_NAME = "com.fsryan.util.timebasis"

/** The longest file name Android's and iOS's file systems accept, in bytes. */
internal const val MAX_STORAGE_FILE_NAME_LENGTH = 255

/**
 * Returns the name of the file that keeps the value of [key], for the stores that keep one file per key.
 *
 * Letters, digits, `_`, `-` and every `.` but a leading one are kept; every other byte of the UTF-8 encoding of [key]
 * becomes `%` and two hexadecimal digits. Two keys never share a file, and the name is never `.`, `..` or hidden.
 *
 * @throws IllegalArgumentException if [key] is empty, or if its file name would be longer than
 * [MAX_STORAGE_FILE_NAME_LENGTH]
 */
internal fun storageFileName(key: String): String {
    require(key.isNotEmpty()) { "The storage key must not be empty" }
    val name = buildString {
        key.encodeToByteArray().forEachIndexed { index, byte ->
            val char = byte.toInt().toChar()
            val kept = char in 'a'..'z' || char in 'A'..'Z' || char in '0'..'9' || char == '_' || char == '-' ||
                (char == '.' && index > 0)
            if (kept) {
                append(char)
            } else {
                append('%')
                append(byte.toHexString(HexFormat.UpperCase))
            }
        }
    }
    require(name.length <= MAX_STORAGE_FILE_NAME_LENGTH) {
        "The storage key \"$key\" is too long to name a file: its file name would have ${name.length} characters, " +
            "more than $MAX_STORAGE_FILE_NAME_LENGTH"
    }
    return name
}
