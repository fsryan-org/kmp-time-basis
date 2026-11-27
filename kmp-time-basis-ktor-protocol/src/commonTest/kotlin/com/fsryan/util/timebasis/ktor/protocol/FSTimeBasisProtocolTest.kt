package com.fsryan.util.timebasis.ktor.protocol

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.time.Instant

class FSTimeBasisProtocolTest {

    // Between 2001 and 2033, with nanosecond precision.
    private val testTime = Instant.fromEpochSeconds(
        epochSeconds = Random.nextLong(1_000_000_000L, 2_000_000_000L),
        nanosecondAdjustment = Random.nextInt(0, 1_000_000_000),
    )
    private val testHeaderName = "X-Time-${Random.nextInt(0, Int.MAX_VALUE)}"

    @Test
    fun shouldUseTheDefaultHeaderNameWhenNoneIsChosen() {
        assertEquals("X-Time-Basis", FSTimeBasisProtocol().headerName)
    }

    @Test
    fun shouldUseTheHeaderNameThatWasChosen() {
        assertEquals(testHeaderName, FSTimeBasisProtocol(testHeaderName).headerName)
    }

    @Test
    fun shouldAcceptEveryPunctuationCharacterAHeaderNameMayHave() {
        val headerName = "!#$%&'*+-.^_`|~"

        assertEquals(headerName, FSTimeBasisProtocol(headerName).headerName)
    }

    @Test
    fun shouldRejectAnEmptyHeaderName() {
        assertFailsWith<IllegalArgumentException> { FSTimeBasisProtocol("") }
    }

    @Test
    fun shouldRejectAHeaderNameWithACharacterHttpDoesNotAllow() {
        // One of the separators and controls a header name may not contain, somewhere inside a valid name.
        val forbidden = " :()<>@,;\\\"/[]?={}\t\n".random()

        assertFailsWith<IllegalArgumentException> { FSTimeBasisProtocol("X-Time${forbidden}Basis") }
    }

    @Test
    fun shouldBeEqualWhenTheHeaderNamesAreEqual() {
        assertEquals(FSTimeBasisProtocol(testHeaderName), FSTimeBasisProtocol(testHeaderName))
    }

    @Test
    fun shouldParseWhatItFormattedToTheNanosecond() {
        val protocol = FSTimeBasisProtocol()

        assertEquals(testTime, protocol.parse(protocol.format(testTime)))
    }

    @Test
    fun shouldWriteNineFractionalDigitsWhenTheTimeIsOnTheSecond() {
        val onTheSecond = Instant.parse("2026-11-27T10:15:30Z")

        assertEquals("2026-11-27T10:15:30.000000000Z", FSTimeBasisProtocol().format(onTheSecond))
    }

    @Test
    fun shouldWriteNineFractionalDigitsWhenTheFractionIsShort() {
        val withMilliseconds = Instant.parse("2026-11-27T10:15:30.007Z")

        assertEquals("2026-11-27T10:15:30.007000000Z", FSTimeBasisProtocol().format(withMilliseconds))
    }

    @Test
    fun shouldParseATimeWithAnOffsetAndNoFraction() {
        assertEquals(Instant.parse("2026-11-27T09:15:30Z"), FSTimeBasisProtocol().parse(" 2026-11-27T10:15:30+01:00 "))
    }

    @Test
    fun shouldRejectATimeWithoutAnOffset() {
        assertFailsWith<IllegalArgumentException> { FSTimeBasisProtocol().parse("2026-11-27T10:15:30.123") }
    }
}
