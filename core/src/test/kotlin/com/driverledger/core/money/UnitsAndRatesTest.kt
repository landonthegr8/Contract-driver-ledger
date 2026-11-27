package com.driverledger.core.money

import java.math.BigDecimal
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UnitsAndRatesTest {

    // ---- distance -----------------------------------------------------------

    @Test
    fun `reads distances with and without units`() {
        assertEquals(5_800L, Miles.parse("5.8").milliMiles)
        assertEquals(5_800L, Miles.parse("5.8 mi").milliMiles)
        assertEquals(5_800L, Miles.parse("5.8 miles").milliMiles)
        assertEquals(104_210_400L, Miles.parse("104,210.4").milliMiles)
        assertEquals(0L, Miles.parse("0").milliMiles)
    }

    @Test
    fun `keeps thousandths of a mile`() {
        assertEquals(1_234L, Miles.parse("1.234").milliMiles)
        // A fourth decimal place is finer than any odometer; rounded half up.
        assertEquals(1_235L, Miles.parse("1.2345").milliMiles)
    }

    @Test
    fun `refuses distances that are not numbers`() {
        listOf("", "abc", "5..8", "5.8.1", "mi").forEach {
            assertNull(Miles.parseOrNull(it), "should refuse \"$it\"")
        }
        assertFailsWith<IllegalArgumentException> { Miles.parse("nope") }
    }

    @Test
    fun `always shows three decimal places`() {
        assertEquals("5.800", Miles.parse("5.8").toPlainString())
        assertEquals("0.000", Miles.ZERO.toPlainString())
    }

    @Test
    fun `an odometer that runs backwards gives no distance`() {
        val earlier = Miles.parse("104521.9")
        val later = Miles.parse("104210.4")
        assertNull(Miles.between(earlier, later))
        assertEquals(Miles.parse("311.5"), Miles.between(later, earlier))
        assertEquals(Miles.ZERO, Miles.between(earlier, earlier))
    }

    // ---- fuel ---------------------------------------------------------------

    @Test
    fun `reads quantities of fuel in either unit`() {
        assertEquals(10_204L, Gallons.parse("10.204").milliGallons)
        assertEquals(10_204L, Gallons.parse("10.204 gal").milliGallons)
        assertEquals(40_000L, Gallons.parse("40 litres").milliGallons)
    }

    @Test
    fun `reads a pump price carrying tenths of a cent`() {
        val price = MoneyPerGallon.parse("3.459")
        assertEquals(BigDecimal("3.459"), price.toBigDecimal(3))
        // Tenths of a cent survive: 3.459 is not 3.46.
        assertTrue(price.toBigDecimal(3) != BigDecimal("3.460"))
    }

    @Test
    fun `prices a fill-up to the cent`() {
        // 10.204 gallons at 3.199 = 32.642596, which is 32.64.
        val total = MoneyPerGallon.parse("3.199").costOf(Gallons.parse("10.204"))
        assertEquals(Money.parse("32.64"), total)
    }

    @Test
    fun `works out a price from a receipt`() {
        val price = MoneyPerGallon.from(Money.parse("30.99"), Gallons.parse("9.512"))
        assertNotNull(price)
        assertEquals(BigDecimal("3.258"), price.toBigDecimal(3))
    }

    @Test
    fun `a receipt with no fuel on it gives no price`() {
        assertNull(MoneyPerGallon.from(Money.parse("30.99"), Gallons.ZERO))
    }

    // ---- efficiency ---------------------------------------------------------

    @Test
    fun `measures fuel economy from a distance and a quantity`() {
        // 311.5 miles on 10.204 gallons = 30.5272... mpg
        val efficiency = FuelEfficiency.measured(Miles.parse("311.5"), Gallons.parse("10.204"))
        assertNotNull(efficiency)
        assertEquals(BigDecimal("30.527"), efficiency.toBigDecimal())
    }

    @Test
    fun `will not invent fuel economy from nothing`() {
        assertNull(FuelEfficiency.measured(Miles.parse("100"), Gallons.ZERO))
        assertNull(FuelEfficiency.measured(Miles.ZERO, Gallons.parse("10")))
        assertNull(FuelEfficiency.measured(Miles.parse("-5"), Gallons.parse("10")))
    }

    @Test
    fun `turns fuel economy and a price into a cost per mile`() {
        // 31 mpg at 3.259 a gallon = 0.105129... a mile
        val efficiency = FuelEfficiency.fromBigDecimal(BigDecimal("31.0"))
        val perMile = efficiency.fuelCostPerMile(MoneyPerGallon.parse("3.259"))
        assertNotNull(perMile)
        assertEquals(BigDecimal("0.1051"), perMile.toBigDecimal(4))
    }

    @Test
    fun `a vehicle that does no miles to the gallon has no cost per mile`() {
        val zero = FuelEfficiency.ofMilliMpg(0L)
        assertNull(zero.fuelCostPerMile(MoneyPerGallon.parse("3.259")))
    }

    // ---- rates --------------------------------------------------------------

    @Test
    fun `charges a per-mile rate to the cent`() {
        val rate = MoneyPerMile.fromBigDecimal(BigDecimal("0.085"))
        // 8.5 cents over 5.8 miles = 49.3 cents, which is 49.
        assertEquals(Money.parse("0.49"), rate.costOf(Miles.parse("5.8")))
        // Over 100 miles it is exactly 8.50, with no drift from the 5.8 case.
        assertEquals(Money.parse("8.50"), rate.costOf(Miles.parse("100")))
    }

    @Test
    fun `a per-mile rate over no miles costs nothing`() {
        val rate = MoneyPerMile.fromBigDecimal(BigDecimal("0.085"))
        assertEquals(Money.ZERO, rate.costOf(Miles.ZERO))
    }

    @Test
    fun `a sub-cent per-mile rate is not rounded away in storage`() {
        // A tenth of a cent a mile would vanish if rates were held in cents.
        val rate = MoneyPerMile.fromBigDecimal(BigDecimal("0.001"))
        assertEquals(Money.ZERO, rate.costOf(Miles.parse("4")))   // 0.4 cents
        assertEquals(Money.parse("0.01"), rate.costOf(Miles.parse("5")))  // 0.5 rounds up
        assertEquals(Money.parse("1.00"), rate.costOf(Miles.parse("1000")))
    }

    @Test
    fun `charges an hourly rate by the second`() {
        val rate = MoneyPerHour.fromBigDecimal(BigDecimal("0.40"))
        assertEquals(Money.parse("0.40"), rate.costOf(Duration.ofHours(1)))
        assertEquals(Money.parse("0.20"), rate.costOf(Duration.ofMinutes(30)))
        assertEquals(Money.parse("0.15"), rate.costOf(Duration.ofMinutes(22)))
        assertEquals(Money.ZERO, rate.costOf(Duration.ZERO))
        assertEquals(Money.ZERO, rate.costOf(Duration.ofMinutes(-10)))
    }

    @Test
    fun `works out an hourly figure from earnings and time`() {
        val perHour = MoneyPerHour.from(Money.parse("45.00"), Duration.ofMinutes(285))
        assertNotNull(perHour)
        // 45.00 over 4h45m = 9.47 an hour
        assertEquals(BigDecimal("9.47"), perHour.toBigDecimal(2))
    }

    @Test
    fun `no time worked means no hourly figure, not a division by zero`() {
        assertNull(MoneyPerHour.from(Money.parse("45.00"), Duration.ZERO))
        assertNull(MoneyPerHour.from(Money.parse("45.00"), Duration.ofSeconds(-1)))
    }

    @Test
    fun `no miles driven means no per-mile figure`() {
        assertNull(MoneyPerMile.from(Money.parse("45.00"), Miles.ZERO))
        val perMile = MoneyPerMile.from(Money.parse("45.00"), Miles.parse("30"))
        assertNotNull(perMile)
        assertEquals(BigDecimal("1.5000"), perMile.toBigDecimal(4))
    }
}
