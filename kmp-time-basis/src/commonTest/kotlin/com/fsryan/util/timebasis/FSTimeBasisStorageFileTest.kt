package com.fsryan.util.timebasis

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class FSTimeBasisStorageFileTest {

    @Test
    fun shouldKeepLettersDigitsUnderscoresHyphensAndInnerDots() {
        assertEquals("com.fsryan.util.timebasis.basis_2-b", storageFileName("com.fsryan.util.timebasis.basis_2-b"))
    }

    @Test
    fun shouldEncodeALeadingDotSoThatTheFileIsNeitherHiddenNorADirectoryName() {
        assertEquals(listOf("%2E", "%2E.", "%2Ehidden"), listOf(".", "..", ".hidden").map(::storageFileName))
    }

    @Test
    fun shouldEncodeEveryOtherByteAsAPercentAndTwoHexadecimalDigits() {
        assertEquals("a%2Fb%25c%20d%7C", storageFileName("a/b%c d|"))
    }

    @Test
    fun shouldEncodeEveryUtf8ByteOfANonAsciiCharacter() {
        assertEquals("%C3%A9%F0%9F%95%90", storageFileName("é🕐"))
    }

    @Test
    fun shouldGiveTwoKeysThatDifferOnlyByAnEncodedCharacterTwoFiles() {
        assertNotEquals(storageFileName("a/b"), storageFileName("a%2Fb"))
    }

    @Test
    fun shouldAcceptAKeyWhoseFileNameIsAsLongAsAFileNameCanBe() {
        val key = "k".repeat(MAX_STORAGE_FILE_NAME_LENGTH)

        assertEquals(key, storageFileName(key))
    }

    @Test
    fun shouldRejectAKeyWhoseFileNameWouldBeTooLong() {
        assertFailsWith<IllegalArgumentException> { storageFileName("/".repeat(MAX_STORAGE_FILE_NAME_LENGTH / 3 + 1)) }
    }

    @Test
    fun shouldRejectAnEmptyKey() {
        assertFailsWith<IllegalArgumentException> { storageFileName("") }
    }
}
