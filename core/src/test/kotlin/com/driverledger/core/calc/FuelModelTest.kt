package com.driverledger.core.calc

import com.driverledger.core.money.FuelEfficiency
import com.driverledger.core.money.Gallons
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerGallon
import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.Vehicle
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FuelModelTest {

    private val start = Instant.parse("2026-11-01T12:00:00Z")

    private fun vehicle(mpg: String? = null) = Vehicle(
        id = "veh-1",
        label = "Car",
        nominalEfficiency = mpg?.let { FuelEfficiency.fromBigDecimal(BigDecimal(it)) },
    )

    private fun fill(
        id: String,
        day: Long,
        odometer: String,
        gallons: String,
        price: String,
        full: Boolean = true,
    ) = FuelPurchase(
        id = id,
        vehicleId = "veh-1",
        purchasedAt = start.plus(Duration.ofDays(day)),
        pricePerUnit = MoneyPerGallon.parse(price),
        volume = Gallons.parse(gallons),
        odometer = Miles.parse(odometer),
        filledTank = full,
    )

    @Test
    fun `no receipts means no fuel figure, never a guess`() {
        val model = FuelModel.build(vehicle(), emptyList())
        assertTrue(model.intervals.isEmpty())
        assertNull(model.rollingEfficiency)
        assertEquals(FuelCostSource.UNAVAILABLE, model.rateAt(start).source)
        assertEquals(Money.ZERO, model.rateAt(start).costPerMile.costOf(Miles.parse("10")))
    }

    @Test
    fun `a single receipt sets a price but cannot measure economy`() {
        val model = FuelModel.build(vehicle("31.0"), listOf(fill("f1", 0, "1000", "10", "3.00")))
        assertTrue(model.intervals.isEmpty())
        assertNull(model.rollingEfficiency)
        // It can still price the stated efficiency.
        val rate = model.rateAt(start.plus(Duration.ofDays(1)))
        assertEquals(FuelCostSource.STATED_EFFICIENCY, rate.source)
        assertEquals(BigDecimal("0.0968"), rate.costPerMile.toBigDecimal(4))
        assertEquals(
            FuelModel.SkippedPurchase.Reason.NO_PRECEDING_FILL,
            model.skipped.single().reason,
        )
    }

    @Test
    fun `two full fill-ups measure economy tank to tank`() {
        val model = FuelModel.build(
            vehicle(),
            listOf(
                fill("f1", 0, "1000.0", "9.000", "3.000"),
                fill("f2", 7, "1310.0", "10.000", "3.200"),
            ),
        )
        val interval = model.intervals.single()
        // 310 miles on the 10 gallons that refilled the tank = 31.0 mpg
        assertEquals(Miles.parse("310"), interval.distance)
        assertEquals(BigDecimal("31.000"), interval.efficiency.toBigDecimal())
        // 3.200 / 31.0 = 0.103225... a mile
        assertEquals(BigDecimal("0.1032"), interval.costPerMile.toBigDecimal(4))
    }

    @Test
    fun `the measured rate applies to trips inside its window`() {
        val model = FuelModel.build(
            vehicle("20.0"),
            listOf(
                fill("f1", 0, "1000.0", "9.000", "3.000"),
                fill("f2", 7, "1310.0", "10.000", "3.200"),
            ),
        )
        val inside = model.rateAt(start.plus(Duration.ofDays(3)))
        assertEquals(FuelCostSource.MEASURED_INTERVAL, inside.source)
        assertEquals(BigDecimal("31.000"), inside.efficiency!!.toBigDecimal())

        // After the last fill-up there is no measured window, so the rolling
        // average is used rather than the much worse stated figure.
        val after = model.rateAt(start.plus(Duration.ofDays(20)))
        assertEquals(FuelCostSource.ROLLING_AVERAGE, after.source)
        assertEquals(BigDecimal("31.000"), after.efficiency!!.toBigDecimal())
    }

    @Test
    fun `a part fill is not used for measurement`() {
        val model = FuelModel.build(
            vehicle(),
            listOf(
                fill("f1", 0, "1000.0", "9.000", "3.000"),
                fill("f2", 3, "1150.0", "5.000", "3.100", full = false),
                fill("f3", 7, "1310.0", "10.000", "3.200"),
            ),
        )
        // Neither f1->f2 (f2 part) nor f2->f3 (f2 part) can be measured.
        assertTrue(model.intervals.isEmpty())
        assertEquals(
            setOf(FuelModel.SkippedPurchase.Reason.PART_FILL),
            model.skipped.filter { it.purchaseId != "f1" }.map { it.reason }.toSet(),
        )
    }

    @Test
    fun `an odometer typed backwards is reported, not treated as negative miles`() {
        val model = FuelModel.build(
            vehicle(),
            listOf(
                fill("f1", 0, "1310.0", "9.000", "3.000"),
                fill("f2", 7, "1000.0", "10.000", "3.200"),
            ),
        )
        assertTrue(model.intervals.isEmpty())
        assertTrue(
            model.skipped.any {
                it.reason == FuelModel.SkippedPurchase.Reason.ODOMETER_WENT_BACKWARDS
            }
        )
    }

    @Test
    fun `two fill-ups at the same odometer are reported as no distance`() {
        val model = FuelModel.build(
            vehicle(),
            listOf(
                fill("f1", 0, "1000.0", "9.000", "3.000"),
                fill("f2", 1, "1000.0", "2.000", "3.200"),
            ),
        )
        assertTrue(model.intervals.isEmpty())
        assertTrue(
            model.skipped.any { it.reason == FuelModel.SkippedPurchase.Reason.NO_DISTANCE }
        )
    }

    @Test
    fun `rolling economy totals the miles and the fuel, it does not average the mpg`() {
        val model = FuelModel.build(
            vehicle(),
            listOf(
                fill("f1", 0, "0.0", "1.000", "3.000"),
                // 400 miles on 10 gallons = 40 mpg
                fill("f2", 7, "400.0", "10.000", "3.000"),
                // 20 miles on 1 gallon = 20 mpg
                fill("f3", 14, "420.0", "1.000", "3.000"),
            ),
        )
        assertEquals(2, model.intervals.size)
        // Averaging the two mpg figures would give 30. The real answer is
        // 420 miles on 11 gallons = 38.181 mpg.
        val rolling = model.rollingEfficiency
        assertNotNull(rolling)
        assertEquals(BigDecimal("38.182"), rolling.toBigDecimal())
    }

    @Test
    fun `deleted receipts are ignored`() {
        val deleted = fill("f2", 7, "1310.0", "10.000", "3.200")
            .copy(deletedAt = start.plus(Duration.ofDays(8)))
        val model = FuelModel.build(
            vehicle(),
            listOf(fill("f1", 0, "1000.0", "9.000", "3.000"), deleted),
        )
        assertTrue(model.intervals.isEmpty())
    }

    @Test
    fun `receipts for another vehicle are ignored`() {
        val other = fill("f2", 7, "1310.0", "10.000", "3.200").copy(vehicleId = "veh-2")
        val model = FuelModel.build(
            vehicle(),
            listOf(fill("f1", 0, "1000.0", "9.000", "3.000"), other),
        )
        assertTrue(model.intervals.isEmpty())
    }

    @Test
    fun `a trip before the first receipt uses the earliest known price`() {
        val model = FuelModel.build(
            vehicle("31.0"),
            listOf(fill("f1", 10, "1000", "10", "3.259")),
        )
        val rate = model.rateAt(start)
        assertEquals(FuelCostSource.STATED_EFFICIENCY, rate.source)
        assertEquals(BigDecimal("3.259"), rate.price!!.toBigDecimal(3))
    }

    @Test
    fun `the model is the same whatever order the rows arrive in`() {
        val rows = listOf(
            fill("f1", 0, "1000.0", "9.000", "3.000"),
            fill("f2", 7, "1310.0", "10.000", "3.200"),
            fill("f3", 14, "1600.0", "9.500", "3.100"),
        )
        val forwards = FuelModel.build(vehicle(), rows)
        val backwards = FuelModel.build(vehicle(), rows.reversed())
        assertEquals(forwards.intervals, backwards.intervals)
        assertEquals(forwards.rollingEfficiency, backwards.rollingEfficiency)
    }
}
