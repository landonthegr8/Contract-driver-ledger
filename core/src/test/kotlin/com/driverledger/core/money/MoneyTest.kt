package com.driverledger.core.money

import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MoneyTest {

    // ---- reading what a person typed ---------------------------------------

    @Test
    fun `reads plain and decorated amounts`() {
        assertEquals(1234L, Money.parse("12.34").cents)
        assertEquals(1234L, Money.parse("$12.34").cents)
        assertEquals(1234L, Money.parse(" 12.34 ").cents)
        assertEquals(1200L, Money.parse("12").cents)
        assertEquals(50L, Money.parse(".50").cents)
        assertEquals(123456789L, Money.parse("$1,234,567.89").cents)
        assertEquals(0L, Money.parse("0").cents)
        assertEquals(0L, Money.parse("0.00").cents)
    }

    @Test
    fun `reads the three ways people write a negative`() {
        assertEquals(-1234L, Money.parse("-12.34").cents)
        assertEquals(-1234L, Money.parse("12.34-").cents)
        assertEquals(-1234L, Money.parse("(12.34)").cents)
        assertEquals(-1234L, Money.parse("-$12.34").cents)
    }

    @Test
    fun `rounds a third decimal place half up`() {
        assertEquals(1235L, Money.parse("12.345").cents)
        assertEquals(1234L, Money.parse("12.344").cents)
        assertEquals(1L, Money.parse("0.005").cents)
        assertEquals(0L, Money.parse("0.004").cents)
    }

    @Test
    fun `rounds once, not once per decimal place`() {
        // 12.3449999 is below 12.345, so it must become 12.34. Rounding to
        // three places first and then to two would give 12.35, which is the
        // classic double-rounding error. The amount is rounded exactly once.
        assertEquals(1234L, Money.parse("12.3449999").cents)
        assertEquals(1234L, Money.parse("12.344999999999999").cents)
        assertEquals(1235L, Money.parse("12.3450001").cents)
    }

    @Test
    fun `refuses things that are not amounts`() {
        listOf("", "   ", "abc", "12.3.4", "--12", "12 34 56.7.8", "$", "1e5", "12,,34.5x")
            .forEach { bad ->
                assertNull(Money.parseOrNull(bad), "should refuse \"$bad\"")
            }
        assertFailsWith<IllegalArgumentException> { Money.parse("not money") }
    }

    // ---- arithmetic ---------------------------------------------------------

    @Test
    fun `adds subtracts and scales exactly`() {
        val a = Money.parse("0.10")
        val b = Money.parse("0.20")
        // The sum a floating-point implementation gets wrong.
        assertEquals(Money.parse("0.30"), a + b)
        assertEquals(Money.parse("0.10"), b - a)
        assertEquals(Money.parse("-0.10"), a - b)
        assertEquals(Money.parse("1.00"), a * 10)
        assertEquals(Money.parse("-0.10"), -a)
        assertEquals(Money.parse("0.10"), (-a).abs())
    }

    @Test
    fun `a hundred dimes make exactly ten dollars`() {
        val total = (1..100).fold(Money.ZERO) { acc, _ -> acc + Money.parse("0.10") }
        assertEquals(Money.parse("10.00"), total)
        assertEquals(1000L, total.cents)
    }

    @Test
    fun `sums an empty list to zero`() {
        assertEquals(Money.ZERO, Money.sum(emptyList()))
        assertEquals(Money.ZERO, emptyList<Money>().sumOfMoney())
    }

    @Test
    fun `refuses to divide by zero`() {
        assertFailsWith<IllegalArgumentException> { Money.parse("10.00").dividedBy(0) }
    }

    @Test
    fun `reports no ratio against zero instead of infinity`() {
        assertNull(Money.parse("5.00").ratioTo(Money.ZERO))
        assertEquals(
            BigDecimal("0.500000"),
            Money.parse("5.00").ratioTo(Money.parse("10.00")),
        )
    }

    @Test
    fun `overflow throws rather than wrapping round`() {
        val huge = Money.ofCents(Long.MAX_VALUE)
        assertFailsWith<ArithmeticException> { huge + Money.ofCents(1) }
        assertFailsWith<ArithmeticException> { huge * 2 }
    }

    // ---- splitting ----------------------------------------------------------

    @Test
    fun `splitting keeps every cent`() {
        val shares = Money.parse("10.00").splitEvenly(3)
        assertEquals(3, shares.size)
        assertEquals(Money.parse("10.00"), Money.sum(shares))
        // The extra cent goes to the earliest parts, deterministically.
        assertEquals(listOf(334L, 333L, 333L), shares.map { it.cents })
    }

    @Test
    fun `allocating by weight keeps every cent`() {
        // 46.00 insurance over three trips of 5.8, 9.4 and 3.4 miles.
        val shares = Money.parse("46.00").allocate(listOf(5_800L, 9_400L, 3_400L))
        assertEquals(Money.parse("46.00"), Money.sum(shares))
        assertEquals(3, shares.size)
        // Largest share to the longest trip.
        assertTrue(shares[1] > shares[0])
        assertTrue(shares[0] > shares[2])
    }

    @Test
    fun `allocating an amount that cannot divide cleanly still adds up`() {
        // One cent across three equal parts: someone has to get it.
        val shares = Money.ofCents(1).allocate(listOf(1L, 1L, 1L))
        assertEquals(Money.ofCents(1), Money.sum(shares))
        assertEquals(listOf(1L, 0L, 0L), shares.map { it.cents })
    }

    @Test
    fun `allocating across many parts never loses a cent`() {
        // A prime number of cents over a prime number of parts, repeatedly.
        for (parts in 1..40) {
            for (cents in listOf(1L, 7L, 99L, 4_600L, 100_003L)) {
                val weights = (1..parts).map { it.toLong() }
                val shares = Money.ofCents(cents).allocate(weights)
                assertEquals(
                    cents,
                    shares.sumOf { it.cents },
                    "lost money splitting $cents cents into $parts parts",
                )
            }
        }
    }

    @Test
    fun `allocating a negative amount keeps every cent too`() {
        val shares = Money.parse("-10.00").allocate(listOf(1L, 1L, 1L))
        assertEquals(Money.parse("-10.00"), Money.sum(shares))
    }

    @Test
    fun `all-zero weights fall back to an even split`() {
        val shares = Money.parse("1.00").allocate(listOf(0L, 0L, 0L))
        assertEquals(Money.parse("1.00"), Money.sum(shares))
        assertEquals(listOf(34L, 33L, 33L), shares.map { it.cents })
    }

    @Test
    fun `zero amount allocates zero to everyone`() {
        val shares = Money.ZERO.allocate(listOf(5L, 3L, 2L))
        assertTrue(shares.all { it.isZero })
        assertEquals(Money.ZERO, Money.sum(shares))
    }

    @Test
    fun `an empty weight list allocates nothing`() {
        assertEquals(emptyList(), Money.parse("10.00").allocate(emptyList()))
    }

    @Test
    fun `negative weights are refused`() {
        assertFailsWith<IllegalArgumentException> {
            Money.parse("10.00").allocate(listOf(5L, -1L))
        }
    }

    @Test
    fun `splitting into no parts is refused`() {
        assertFailsWith<IllegalArgumentException> { Money.parse("10.00").splitEvenly(0) }
    }

    // ---- display ------------------------------------------------------------

    @Test
    fun `always shows two decimal places`() {
        assertEquals("12.30", Money.parse("12.3").toPlainString())
        assertEquals("0.00", Money.ZERO.toPlainString())
        assertEquals("-1.05", Money.parse("-1.05").toPlainString())
        assertEquals("1234567.89", Money.parse("1234567.89").toPlainString())
    }

    @Test
    fun `rounding mode is honoured when asked for`() {
        assertEquals(
            1234L,
            Money.fromBigDecimal(BigDecimal("12.349"), RoundingMode.DOWN).cents,
        )
        assertFailsWith<ArithmeticException> {
            Money.fromBigDecimal(BigDecimal("12.349"), RoundingMode.UNNECESSARY)
        }
    }
}
