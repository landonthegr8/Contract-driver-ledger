package com.driverledger.core.track

import com.driverledger.core.money.Miles
import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Holding the phone's measuring against the car's own odometer.
 *
 * This is the one thing about the GPS work that no test can establish on its
 * own: whether it reads like a real road. What these tests can do is make sure
 * that when somebody finally does drive with it, the comparison is read the
 * right way round and the dangerous direction is the one that raises a flag.
 *
 * Short is expected and safe. Long is the problem, because it inflates a
 * mileage deduction with distance nobody drove.
 */
class MeasurementCheckTest {

    private fun check(measured: String, actual: String) =
        MeasurementCheck(Miles.parse(measured), Miles.parse(actual))

    @Test
    fun `a perfect reading is neither short nor long`() {
        val perfect = check("10.000", "10.000")
        assertEquals(BigDecimal("1.0000"), perfect.ratio)
        assertEquals(BigDecimal("0.0"), perfect.percentOut)
        assertFalse(perfect.readsShort)
        assertFalse(perfect.readsLong)
        assertFalse(perfect.isConcerning)
    }

    @Test
    fun `reading a little short is expected and is not a worry`() {
        // Cutting a curved road into straight lines under-reads, and throwing
        // away doubtful positions under-reads again. A few per cent is the
        // design working.
        val short = check("9.600", "10.000")
        assertEquals(BigDecimal("-4.0"), short.percentOut)
        assertTrue(short.readsShort)
        assertFalse(short.isConcerning)
    }

    @Test
    fun `reading very short is worth acting on, because it costs real money`() {
        // Over a year, a tenth of the miles is a great deal of deduction.
        val tooShort = check("8.500", "10.000")
        assertEquals(BigDecimal("-15.0"), tooShort.percentOut)
        assertTrue(tooShort.isConcerning)
    }

    @Test
    fun `reading long is always a worry, however slightly`() {
        // This is the direction the whole design exists to prevent. Claiming
        // miles nobody drove is worse than losing miles that were.
        val slightlyLong = check("10.100", "10.000")
        assertEquals(BigDecimal("1.0"), slightlyLong.percentOut)
        assertTrue(slightlyLong.readsLong)
        assertTrue(
            slightlyLong.isConcerning,
            "even one per cent over must raise a flag, because over is the wrong way",
        )
    }

    @Test
    fun `the boundary is where it says it is`() {
        assertFalse(check("9.000", "10.000").isConcerning, "ten per cent under is the edge")
        assertTrue(check("8.990", "10.000").isConcerning, "just past it is not")
    }

    @Test
    fun `a measurement of nothing against a real drive is reported, not hidden`() {
        // The phone never got a fix. That is a total failure and must read as
        // one, not as a missing value.
        val nothing = check("0", "10.000")
        assertEquals(BigDecimal("-100.0"), nothing.percentOut)
        assertTrue(nothing.isConcerning)
    }

    @Test
    fun `there is nothing to compare against without a real figure`() {
        listOf("0", "-1.000").forEach { actual ->
            val refused = try {
                check("5.000", actual)
                false
            } catch (expected: IllegalArgumentException) {
                true
            }
            assertTrue(refused, "an actual distance of $actual is not something to compare with")
        }
    }

    @Test
    fun `several checks combine by totalling both sides, not by averaging ratios`() {
        // A short hop where a few hundred feet is a big percentage must not
        // outweigh a long drive where it is nothing. Same reasoning as the
        // rolling fuel economy.
        val checks = listOf(
            check("0.400", "0.500"),    // 80%: a tiny drive, badly out
            check("48.000", "50.000"),  // 96%: a long one, barely out
        )
        val combined = MeasurementCheck.combined(checks)!!

        // Totalled: 48.4 against 50.5, which is 95.8%.
        assertEquals(BigDecimal("0.9584"), combined.ratio)
        assertEquals(BigDecimal("-4.2"), combined.percentOut)

        // Averaging the two ratios would have said 88%, which no drive did.
        val averaged = checks.map { it.ratio }
            .fold(BigDecimal.ZERO) { acc, r -> acc.add(r) }
            .divide(BigDecimal(checks.size), 4, java.math.RoundingMode.HALF_UP)
        assertTrue(
            combined.ratio > averaged,
            "the short hop must not drag the overall figure down with it",
        )
    }

    @Test
    fun `combining nothing gives nothing rather than a false reading`() {
        assertNull(MeasurementCheck.combined(emptyList()))
    }

    @Test
    fun `one check combines to itself`() {
        val single = check("9.600", "10.000")
        assertEquals(single, MeasurementCheck.combined(listOf(single)))
    }

    @Test
    fun `a long drive is where the answer actually is`() {
        // Worth stating as a test because it is the advice the screen gives:
        // the same hundred feet of error is twenty per cent of half a mile and
        // nothing at all of twenty miles.
        val tiny = check("0.400", "0.500")
        val long = check("19.900", "20.000")
        assertTrue(tiny.isConcerning)
        assertFalse(long.isConcerning)
        assertTrue(
            tiny.percentOut < long.percentOut,
            "a short drive exaggerates whatever error there is",
        )
    }
}
