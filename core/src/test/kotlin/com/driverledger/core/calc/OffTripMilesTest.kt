package com.driverledger.core.calc

import com.driverledger.core.model.CostBasis
import com.driverledger.core.model.CostPeriod
import com.driverledger.core.model.CostRule
import com.driverledger.core.model.FixedCostAllocation
import com.driverledger.core.model.Shift
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.FuelEfficiency
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerHour
import com.driverledger.core.money.MoneyPerMile
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The miles driven while logged on that no trip accounted for.
 *
 * The run out to where the work is, repositioning between jobs, cruising while
 * waiting for an offer. Every one of them burns fuel and wears the car out,
 * and until this existed there was nowhere to record them: a driver could only
 * bury them inside the first trip's mileage to the pickup, which overstates
 * that one trip and leaves the rest looking better than they were.
 *
 * They are costed like the drive home and reported apart from it, because
 * whether the drive home is work at all is a judgement the driver makes and
 * this is not: this driving happened because of the job, inside working time
 * the driver marked themselves.
 */
class OffTripMilesTest {

    private val zone = ZoneId.of("America/Denver")
    private val start = Instant.parse("2026-11-14T22:00:00Z")

    private val vehicle = Vehicle(
        id = "veh-1",
        label = "The Sorento",
        // Stated rather than measured, so the fuel rate is a figure this test
        // sets rather than one it has to derive from fill-ups.
        nominalEfficiency = FuelEfficiency.fromBigDecimal(BigDecimal("20.0")),
        isDefault = true,
    )

    private val perMileRule = CostRule.perMile(
        id = "cost-wear",
        label = "Wear",
        rate = MoneyPerMile.fromBigDecimal(BigDecimal("0.1000")),
    )
    private val perHourRule = CostRule.perHour(
        id = "cost-phone",
        label = "Phone",
        rate = MoneyPerHour.fromBigDecimal(BigDecimal("1.00")),
    )
    private val perTripRule = CostRule.perTrip(
        id = "cost-bags",
        label = "Bags",
        amount = Money.parse("0.50"),
    )
    private val standingRule = CostRule.standing(
        id = "cost-ins",
        label = "Insurance",
        amount = Money.parse("30.00"),
        period = CostPeriod.MONTH,
        allocation = FixedCostAllocation.BY_MILES,
    )

    private fun shift(
        home: String? = null,
        offTrip: String? = null,
    ) = Shift(
        id = "shift-1",
        startedAt = start,
        endedAt = start.plusSeconds(4 * 3600),
        label = "Saturday",
        homeMiles = home?.let { Miles.parse(it) },
        unassignedMiles = offTrip?.let { Miles.parse(it) },
        vehicleId = "veh-1",
    )

    private fun economicsFor(shift: Shift, rules: List<CostRule>): ShiftEconomics =
        Ledger.build(
            trips = emptyList(),
            shifts = listOf(shift),
            services = emptyList(),
            vehicles = listOf(vehicle),
            fuelPurchases = emptyList(),
            costRules = rules,
            zone = zone,
        ).shifts.single().economics

    @Test
    fun `a shift with nothing recorded beyond its trips costs nothing extra`() {
        val economics = economicsFor(shift(), listOf(perMileRule))
        assertEquals(Money.ZERO, economics.commuteCost)
        assertEquals(Money.ZERO, economics.offTripCost)
        assertEquals(Money.ZERO, economics.totalCost)
        assertTrue(economics.costLines.isEmpty())
    }

    @Test
    fun `off-trip miles are costed at fuel and per-mile rules`() {
        // No fuel receipts, so the stated 20 mpg is used. The test sets no
        // price, so the fuel rate is unavailable and only the per-mile rule
        // applies: 10 miles at 10 cents.
        val economics = economicsFor(shift(offTrip = "10.0"), listOf(perMileRule))
        assertEquals(Money.parse("1.00"), economics.offTripCost)
        assertEquals(Money.ZERO, economics.commuteCost)
    }

    @Test
    fun `per-trip, per-hour and standing costs do not touch them`() {
        // No trip was being done, so a per-trip charge is meaningless; the
        // shift's own duration already counts the time, so a per-hour one
        // would be charging for it twice; and a standing charge is shared
        // across trips, not across the driving between them.
        val economics = economicsFor(
            shift(offTrip = "10.0"),
            listOf(perMileRule, perHourRule, perTripRule, standingRule),
        )
        assertEquals(Money.parse("1.00"), economics.offTripCost)
        assertTrue(
            economics.unassignedCostLines.all { it.basis == CostBasis.PER_MILE },
            economics.unassignedCostLines.toString(),
        )
    }

    @Test
    fun `the drive home and the off-trip driving stay separate figures`() {
        val economics = economicsFor(
            shift(home = "8.0", offTrip = "10.0"),
            listOf(perMileRule),
        )
        assertEquals(Money.parse("0.80"), economics.commuteCost, "the drive home alone")
        assertEquals(Money.parse("1.00"), economics.offTripCost, "the off-trip driving alone")
        assertEquals(Money.parse("1.80"), economics.totalCost)
        assertEquals(Miles.parse("8.0"), economics.homeMiles)
        assertEquals(Miles.parse("10.0"), economics.unassignedMiles)
    }

    @Test
    fun `a shift with only off-trip miles still gets costed`() {
        // The early return used to bail out whenever there was no drive home,
        // which would have thrown this away entirely.
        val economics = economicsFor(shift(offTrip = "12.0"), listOf(perMileRule))
        assertEquals(Money.parse("1.20"), economics.offTripCost)
        assertEquals(Money.ZERO, economics.commuteCost)
    }

    @Test
    fun `zero is treated as nothing recorded, not as a cost of zero`() {
        val economics = economicsFor(shift(offTrip = "0"), listOf(perMileRule))
        assertEquals(Money.ZERO, economics.offTripCost)
        assertTrue(economics.unassignedCostLines.isEmpty())
    }

    @Test
    fun `they reach the period totals, the mileage and the net profit`() {
        val ledger = Ledger.build(
            trips = emptyList(),
            shifts = listOf(shift(home = "8.0", offTrip = "10.0")),
            services = emptyList(),
            vehicles = listOf(vehicle),
            fuelPurchases = emptyList(),
            costRules = listOf(perMileRule),
            zone = zone,
        )
        val overall = ledger.overall()

        assertEquals(Money.parse("1.00"), overall.offTripCosts)
        assertEquals(Money.parse("0.80"), overall.commuteCosts)
        assertEquals(Miles.parse("10.0"), overall.offTripMiles)
        assertEquals(Miles.parse("8.0"), overall.commuteMiles)

        // Both are overhead, and with no trips at all they are the whole of it.
        assertEquals(Money.parse("1.80"), overall.totalOverhead)
        assertEquals(Money.parse("-1.80"), overall.netProfit)

        // And both count as miles driven, and as miles nobody paid for.
        assertEquals(Miles.parse("18.0"), overall.totalMiles)
        assertEquals(Miles.parse("18.0"), overall.unpaidMiles)
    }

    @Test
    fun `a negative figure is refused rather than stored`() {
        val refused = try {
            Shift(id = "s", startedAt = start, unassignedMiles = Miles.parse("-1"))
            false
        } catch (expected: IllegalArgumentException) {
            true
        }
        assertTrue(refused, "a negative number of miles is not a number of miles")
    }
}
