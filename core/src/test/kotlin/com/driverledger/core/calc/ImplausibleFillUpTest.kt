package com.driverledger.core.calc

import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.FuelEfficiency
import com.driverledger.core.money.Gallons
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerGallon
import java.math.BigDecimal
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The fill-up that is wrong rather than missing.
 *
 * Every other gap in this app shows up as a dash. A mis-typed fill-up volume
 * does not: it multiplies or divides the measured economy by ten, divides or
 * multiplies the fuel cost of every trip that followed by ten, and reports the
 * result as fact. Nothing on any screen looks amiss. It is the worst failure
 * the app is capable of, and until these checks existed nothing looked for it.
 *
 * Two checks. One needs nothing from the driver: an economy no car achieves
 * means a number was mis-typed. The other needs the tank's size, and catches
 * the same typo the instant it is entered rather than one fill-up later.
 */
class ImplausibleFillUpTest {

    private val start = Instant.parse("2026-11-01T12:00:00Z")

    private fun vehicle(tank: String? = null) = Vehicle(
        id = "veh-1",
        label = "The hatchback",
        nominalEfficiency = FuelEfficiency.fromBigDecimal(BigDecimal("31.0")),
        tankSize = tank?.let { Gallons.parse(it) },
        isDefault = true,
    )

    private fun fill(
        id: String,
        minutes: Long,
        odometer: String,
        volume: String,
        price: String = "3.359",
    ) = FuelPurchase(
        id = id,
        vehicleId = "veh-1",
        purchasedAt = start.plusSeconds(minutes * 60),
        pricePerUnit = MoneyPerGallon.parse(price),
        volume = Gallons.parse(volume),
        odometer = Miles.parse(odometer),
        filledTank = true,
    )

    private fun model(vehicle: Vehicle, vararg fills: FuelPurchase): FuelModel =
        FuelModels.build(listOf(vehicle), fills.toList()).getValue("veh-1")

    private fun reasonFor(model: FuelModel, id: String): FuelModel.SkippedPurchase.Reason? =
        model.skipped.firstOrNull { it.purchaseId == id }?.reason

    @Test
    fun `an ordinary pair of fill-ups still measures, and is not flagged`() {
        // 310 miles on 10 gallons is 31 mpg. Nothing to complain about.
        val model = model(
            vehicle("13.2"),
            fill("f1", 0, "100000.0", "9.500"),
            fill("f2", 10_000, "100310.0", "10.000"),
        )
        assertEquals(1, model.intervals.size)
        assertNotNull(model.rollingEfficiency)
        assertEquals(
            BigDecimal("31.00"),
            model.rollingEfficiency!!.displayMpg(2),
        )
        assertNull(reasonFor(model, "f2"))
    }

    @Test
    fun `a decimal point in the wrong place is caught instead of believed`() {
        // The driver put in 18.8 gallons and typed 1.88. That is 165 mpg, and
        // it would have divided the fuel cost of every later trip by ten.
        val model = model(
            vehicle(),
            fill("f1", 0, "100000.0", "18.000"),
            fill("f2", 10_000, "100310.0", "1.880"),
        )
        assertEquals(
            FuelModel.SkippedPurchase.Reason.IMPLAUSIBLE_ECONOMY,
            reasonFor(model, "f2"),
        )
        assertEquals(0, model.intervals.size, "no interval may be built from it")
        assertNull(
            model.rollingEfficiency,
            "and no rolling figure either -- a dash is right, a wrong number is not",
        )
    }

    @Test
    fun `a decimal point wrong the other way is caught too`() {
        // 188 gallons instead of 18.8: 1.6 mpg, which would multiply the fuel
        // cost of every later trip by ten.
        val model = model(
            vehicle(),
            fill("f1", 0, "100000.0", "18.000"),
            fill("f2", 10_000, "100310.0", "188.000"),
        )
        assertEquals(
            FuelModel.SkippedPurchase.Reason.IMPLAUSIBLE_ECONOMY,
            reasonFor(model, "f2"),
        )
        assertNull(model.rollingEfficiency)
    }

    @Test
    fun `a mis-typed odometer is caught by the same check`() {
        // 100,031 instead of 100,310: 3.1 miles a gallon. The check does not
        // know or care which of the two numbers was wrong.
        val model = model(
            vehicle(),
            fill("f1", 0, "100000.0", "10.000"),
            fill("f2", 10_000, "100031.0", "10.000"),
        )
        assertEquals(
            FuelModel.SkippedPurchase.Reason.IMPLAUSIBLE_ECONOMY,
            reasonFor(model, "f2"),
        )
    }

    @Test
    fun `a truck crawling in traffic is left alone`() {
        // 8 miles a gallon is a real figure for a loaded truck in city
        // traffic. Narrowing the bounds to flag this would be throwing away a
        // real driver's real fill-up, which is worse than letting an odd one
        // through.
        val model = model(
            vehicle(),
            fill("f1", 0, "100000.0", "18.000"),
            fill("f2", 10_000, "100160.0", "20.000"),
        )
        assertEquals(1, model.intervals.size)
        assertNull(reasonFor(model, "f2"))
    }

    @Test
    fun `an unusually economical car is left alone`() {
        // 58 mpg. A hybrid does this.
        val model = model(
            vehicle(),
            fill("f1", 0, "100000.0", "9.000"),
            fill("f2", 10_000, "100580.0", "10.000"),
        )
        assertEquals(1, model.intervals.size)
        assertNull(reasonFor(model, "f2"))
    }

    @Test
    fun `more fuel than the tank holds is refused before the economy is even worked out`() {
        // 88 gallons into an 18.8-gallon tank. This is the same typo as above
        // but caught by a different route, and the reason given says so --
        // which is the one a driver can actually act on, because it names the
        // number to go and check.
        val model = model(
            vehicle("18.800"),
            fill("f1", 0, "100000.0", "18.000"),
            fill("f2", 10_000, "100310.0", "88.000"),
        )
        assertEquals(
            FuelModel.SkippedPurchase.Reason.VOLUME_EXCEEDS_TANK,
            reasonFor(model, "f2"),
        )
        assertEquals(0, model.intervals.size)
    }

    @Test
    fun `a tank filled right to the brim is not refused`() {
        // Exactly the tank's size has to be allowed. Pumps round, tanks vary
        // from the book figure, and refusing this would make the check a
        // nuisance rather than a help.
        val model = model(
            vehicle("10.000"),
            fill("f1", 0, "100000.0", "9.000"),
            fill("f2", 10_000, "100310.0", "10.000"),
        )
        assertEquals(1, model.intervals.size)
        assertNull(reasonFor(model, "f2"))
    }

    @Test
    fun `without a tank size recorded, nothing about the tank is claimed`() {
        // 88 gallons, no tank size. The economy check still catches it; the
        // tank check cannot, and must not invent a size to check against.
        val model = model(
            vehicle(null),
            fill("f1", 0, "100000.0", "18.000"),
            fill("f2", 10_000, "100310.0", "88.000"),
        )
        assertEquals(
            FuelModel.SkippedPurchase.Reason.IMPLAUSIBLE_ECONOMY,
            reasonFor(model, "f2"),
        )
    }

    @Test
    fun `one bad fill-up does not take the good ones with it`() {
        val model = model(
            vehicle("13.200"),
            fill("f1", 0, "100000.0", "9.500"),
            fill("f2", 10_000, "100310.0", "10.000"),
            fill("f3", 20_000, "100620.0", "1.000"),
            fill("f4", 30_000, "100930.0", "10.000"),
        )
        assertEquals(2, model.intervals.size, "two good intervals survive")
        assertEquals(
            FuelModel.SkippedPurchase.Reason.IMPLAUSIBLE_ECONOMY,
            reasonFor(model, "f3"),
        )
        assertEquals(
            BigDecimal("31.00"),
            model.rollingEfficiency!!.displayMpg(2),
            "the rolling figure is built from the good ones only",
        )
    }

    @Test
    fun `every reason a fill-up can be skipped says something a driver can act on`() {
        // The app has always worked these out and never shown them to anybody.
        // Now that they are in the spreadsheet and on the screen, each one has
        // to be a sentence, not an enum name.
        FuelModel.SkippedPurchase.Reason.entries.forEach { reason ->
            val message = FuelModel.SkippedPurchase("f1", reason).message
            assertTrue(message.length > 30, "$reason says too little: \"$message\"")
            assertTrue(
                !message.contains('_') && message.first().isUpperCase(),
                "$reason reads like code, not words: \"$message\"",
            )
            assertTrue(message.trim().endsWith("."), "$reason is not a sentence: \"$message\"")
        }
    }

    @Test
    fun `the first fill-up of a vehicle is explained rather than left a mystery`() {
        val model = model(vehicle(), fill("f1", 0, "100000.0", "9.500"))
        assertEquals(
            FuelModel.SkippedPurchase.Reason.NO_PRECEDING_FILL,
            reasonFor(model, "f1"),
        )
        assertTrue(
            model.skipped.single().message.contains("first fill-up"),
            model.skipped.single().message,
        )
    }

    @Test
    fun `a vehicle may not claim a tank that holds nothing`() {
        val refused = try {
            Vehicle(id = "v", label = "x", tankSize = Gallons.parse("0"))
            false
        } catch (expected: IllegalArgumentException) {
            true
        }
        assertTrue(refused, "a zero-gallon tank is not a tank")
    }

    @Test
    fun `money is not involved in any of this`() {
        // Guarding against a future shortcut: none of these checks may look at
        // the price, because a cheap tank and an expensive one are equally
        // capable of being mis-typed, and a driver who filled up somewhere
        // unusually dear should not have their records questioned for it.
        val cheap = model(
            vehicle("13.200"),
            fill("f1", 0, "100000.0", "9.500", price = "1.999"),
            fill("f2", 10_000, "100310.0", "10.000", price = "1.999"),
        )
        val dear = model(
            vehicle("13.200"),
            fill("f1", 0, "100000.0", "9.500", price = "6.499"),
            fill("f2", 10_000, "100310.0", "10.000", price = "6.499"),
        )
        assertEquals(cheap.intervals.size, dear.intervals.size)
        assertEquals(cheap.rollingEfficiency, dear.rollingEfficiency)
        assertTrue(cheap.skipped.map { it.reason } == dear.skipped.map { it.reason })
        // The cost per mile does differ, of course, which is the point of it.
        assertTrue(
            cheap.intervals.single().costPerMile < dear.intervals.single().costPerMile,
        )
    }

    @Test
    fun `a skipped fill-up is still a receipt that was paid for`() {
        // Skipping affects the economy figure only. The money went out of the
        // driver's pocket either way, and nothing here may quietly drop a
        // receipt from their records.
        val first = fill("f1", 0, "100000.0", "18.000")
        val second = fill("f2", 10_000, "100310.0", "1.880")
        val model = model(vehicle(), first, second)

        assertEquals(0, model.intervals.size, "neither fill-up can measure economy")
        assertTrue(first.total.cents > 0L && second.total.cents > 0L)
        assertEquals(
            Money.ofCents(first.total.cents + second.total.cents),
            first.total + second.total,
            "both receipts still carry what they cost",
        )
    }
}
