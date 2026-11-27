package com.driverledger.core.calc

import com.driverledger.core.money.FuelEfficiency
import com.driverledger.core.money.Gallons
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerGallon
import com.driverledger.core.money.MoneyPerHour
import com.driverledger.core.money.MoneyPerMile
import com.driverledger.core.model.CostPeriod
import com.driverledger.core.model.CostRule
import com.driverledger.core.model.FixedCostAllocation
import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.Trip
import com.driverledger.core.model.TripStatus
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.sumOfMoney
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfitCalculatorTest {

    private val zone: ZoneId = ZoneId.of("America/Denver")
    private val day1 = Instant.parse("2026-11-10T19:00:00Z")

    private val car = Vehicle(
        id = "veh-1",
        label = "Car",
        nominalEfficiency = FuelEfficiency.fromBigDecimal(BigDecimal("30.0")),
        isDefault = true,
    )

    /** A clean 30 mpg at exactly $3.00, so fuel is 10 cents a mile. */
    private val receipts = listOf(
        FuelPurchase(
            id = "f1",
            vehicleId = car.id,
            purchasedAt = day1.minus(Duration.ofDays(10)),
            pricePerUnit = MoneyPerGallon.parse("3.000"),
            volume = Gallons.parse("10.000"),
            odometer = Miles.parse("1000.0"),
        ),
        FuelPurchase(
            id = "f2",
            vehicleId = car.id,
            purchasedAt = day1.minus(Duration.ofDays(5)),
            pricePerUnit = MoneyPerGallon.parse("3.000"),
            volume = Gallons.parse("10.000"),
            odometer = Miles.parse("1300.0"),
        ),
    )

    private fun calculator(rules: List<CostRule> = emptyList()) = ProfitCalculator(
        rules = rules,
        fuelModels = FuelModels.build(listOf(car), receipts),
        zone = zone,
        defaultVehicleId = car.id,
    )

    private fun trip(
        id: String,
        status: TripStatus = TripStatus.COMPLETED,
        minutesIn: Long = 0,
        minutes: Long = 30,
        base: String? = "4.00",
        tips: String? = "6.00",
        incentives: String? = null,
        offeredPay: String = "8.00",
        offeredMiles: String? = "9.0",
        actualMiles: String? = "10.0",
        vehicleId: String? = "veh-1",
        shiftId: String? = null,
    ): Trip {
        val offered = day1.plus(Duration.ofMinutes(minutesIn))
        return Trip(
            id = id,
            serviceId = "svc",
            status = status,
            offeredAt = offered,
            offeredPay = Money.parse(offeredPay),
            offeredMiles = offeredMiles?.let { Miles.parse(it) },
            acceptedAt = if (status == TripStatus.DECLINED || status == TripStatus.OFFERED) {
                null
            } else {
                offered.plus(Duration.ofMinutes(1))
            },
            startedAt = if (status == TripStatus.DECLINED || status == TripStatus.OFFERED) {
                null
            } else {
                offered.plus(Duration.ofMinutes(2))
            },
            completedAt = if (status == TripStatus.COMPLETED || status == TripStatus.CANCELLED) {
                offered.plus(Duration.ofMinutes(2 + minutes))
            } else {
                null
            },
            basePay = base?.let { Money.parse(it) },
            tips = tips?.let { Money.parse(it) },
            incentives = incentives?.let { Money.parse(it) },
            actualMiles = actualMiles?.let { Miles.parse(it) },
            vehicleId = vehicleId,
            shiftId = shiftId,
        )
    }

    // ---- the ordinary case --------------------------------------------------

    @Test
    fun `a complete trip adds up the way a person would on paper`() {
        val rules = listOf(
            CostRule.perMile("r1", "Maintenance", MoneyPerMile.fromBigDecimal(BigDecimal("0.10"))),
            CostRule.perTrip("r2", "Bags", Money.parse("0.15")),
        )
        val result = calculator(rules).compute(listOf(trip("t1"))).single()

        assertEquals(Money.parse("10.00"), result.grossEarnings)   // 4.00 + 6.00
        assertEquals(Miles.parse("10.0"), result.billableMiles)
        assertEquals(MileageSource.ACTUAL, result.mileageSource)
        assertEquals(Money.parse("1.00"), result.fuelCost)         // 10 miles at 0.10
        assertEquals(Money.parse("2.15"), result.directCosts)      // 1.00 + 1.00 + 0.15
        assertEquals(Money.parse("7.85"), result.netProfit)
        assertEquals(Money.parse("2.00"), result.payVersusOffer)   // 10.00 earned vs 8.00 offered
        assertEquals(Miles.parse("1.0"), result.mileageVariance)   // a mile further than claimed
        assertTrue(result.warnings.isEmpty())
    }

    @Test
    fun `a trip after the last fill-up uses the rolling average, and says so`() {
        // The two receipts bracket days -10 to -5; this trip is later than
        // both, so there is no measured window around it.
        val result = calculator().compute(listOf(trip("t1"))).single()
        assertEquals(FuelCostSource.ROLLING_AVERAGE, result.fuelRate.source)
        assertEquals(BigDecimal("30.000"), result.fuelRate.efficiency!!.toBigDecimal())
    }

    @Test
    fun `a trip between two fill-ups uses the measured figure`() {
        // Seven days back falls inside the window between the two receipts.
        val between = trip("t1", minutesIn = -7 * 24 * 60)
        val result = calculator().compute(listOf(between)).single()
        assertEquals(FuelCostSource.MEASURED_INTERVAL, result.fuelRate.source)
        assertEquals(BigDecimal("30.000"), result.fuelRate.efficiency!!.toBigDecimal())
        assertEquals(Money.parse("1.00"), result.fuelCost)
    }

    // ---- zero and missing values -------------------------------------------

    @Test
    fun `zero mileage costs nothing per mile and does not divide by zero`() {
        val rules = listOf(
            CostRule.perMile("r1", "Maintenance", MoneyPerMile.fromBigDecimal(BigDecimal("0.10")))
        )
        val result = calculator(rules)
            .compute(listOf(trip("t1", offeredMiles = "0", actualMiles = "0")))
            .single()

        assertEquals(Miles.ZERO, result.billableMiles)
        assertEquals(Money.ZERO, result.fuelCost)
        assertEquals(Money.ZERO, result.directCosts)
        assertEquals(Money.parse("10.00"), result.netProfit)
        // No per-mile figure rather than an infinity.
        assertNull(result.netPerMile)
    }

    @Test
    fun `no mileage at all is flagged rather than counted as zero cost`() {
        val result = calculator()
            .compute(listOf(trip("t1", offeredMiles = null, actualMiles = null)))
            .single()

        assertNull(result.billableMiles)
        assertEquals(MileageSource.NONE, result.mileageSource)
        assertEquals(Money.ZERO, result.fuelCost)
        assertTrue(CalculationWarning.MILEAGE_MISSING in result.warnings)
    }

    @Test
    fun `the offer's mileage is used when the real one is missing, and said so`() {
        val result = calculator()
            .compute(listOf(trip("t1", actualMiles = null)))
            .single()

        assertEquals(Miles.parse("9.0"), result.billableMiles)
        assertEquals(MileageSource.OFFER_STATED, result.mileageSource)
        assertTrue(CalculationWarning.USING_OFFER_MILEAGE in result.warnings)
        assertEquals(Money.parse("0.90"), result.fuelCost)
        // Nothing to compare, so no variance is invented.
        assertNull(result.mileageVariance)
    }

    @Test
    fun `zero earnings give a loss equal to the costs, not a crash`() {
        val result = calculator()
            .compute(listOf(trip("t1", base = "0.00", tips = "0.00")))
            .single()

        assertEquals(Money.ZERO, result.grossEarnings)
        assertEquals(Money.parse("1.00"), result.directCosts)
        assertEquals(Money.parse("-1.00"), result.netProfit)
        assertTrue(result.netProfit.isNegative)
        // A margin against zero earnings is undefined, not 0% and not infinite.
        assertNull(result.netMargin)
    }

    @Test
    fun `pay not entered yet is flagged and treated as nothing earned`() {
        val result = calculator()
            .compute(listOf(trip("t1", base = null, tips = null, incentives = null)))
            .single()

        assertEquals(Money.ZERO, result.grossEarnings)
        assertTrue(CalculationWarning.EARNINGS_MISSING in result.warnings)
    }

    @Test
    fun `a tip on its own still produces a usable figure`() {
        val result = calculator()
            .compute(listOf(trip("t1", base = null, tips = "6.00")))
            .single()

        assertEquals(Money.parse("6.00"), result.grossEarnings)
        assertTrue(CalculationWarning.EARNINGS_MISSING !in result.warnings)
    }

    @Test
    fun `missing times mean no hourly cost and no hourly figure`() {
        val rules = listOf(
            CostRule.perHour("r1", "Phone", MoneyPerHour.fromBigDecimal(BigDecimal("1.20")))
        )
        val incomplete = trip("t1").copy(startedAt = null, acceptedAt = null, completedAt = null)
        val result = calculator(rules).compute(listOf(incomplete)).single()

        assertNull(result.duration)
        assertNull(result.netPerHour)
        assertTrue(CalculationWarning.DURATION_MISSING in result.warnings)
        assertTrue(result.costLines.none { it.ruleId == "r1" })
    }

    @Test
    fun `a trip with no vehicle and no default gets no fuel cost, and says why`() {
        val lonely = ProfitCalculator(
            rules = emptyList(),
            fuelModels = FuelModels.build(listOf(car), receipts),
            zone = zone,
            defaultVehicleId = null,
        )
        val result = lonely.compute(listOf(trip("t1", vehicleId = null))).single()
        assertEquals(Money.ZERO, result.fuelCost)
        assertTrue(CalculationWarning.NO_VEHICLE in result.warnings)
    }

    // ---- the four legs ------------------------------------------------------

    @Test
    fun `fuel and per-mile costs are charged on all three trip legs`() {
        val rules = listOf(
            CostRule.perMile("r1", "Maintenance", MoneyPerMile.fromBigDecimal(BigDecimal("0.10")))
        )
        // 3 to the pickup, 10 delivering, 4 away again = 17 miles.
        // Fuel is 0.10 a mile and maintenance another 0.10, so 17 * 0.20 = 3.40.
        val result = calculator(rules).compute(
            listOf(trip("t1").copy(pickupMiles = Miles.parse("3.0"), returnMiles = Miles.parse("4.0")))
        ).single()

        assertEquals(Miles.parse("17.0"), result.billableMiles)
        assertEquals(Miles.parse("7.0"), result.unpaidMiles)
        assertEquals(Money.parse("1.70"), result.fuelCost)
        assertEquals(Money.parse("3.40"), result.directCosts)
        assertEquals(Money.parse("6.60"), result.netProfit)
    }

    @Test
    fun `the unpaid legs do not change what the offer is compared against`() {
        val result = calculator().compute(
            listOf(trip("t1").copy(pickupMiles = Miles.parse("3.0"), returnMiles = Miles.parse("4.0")))
        ).single()

        // The offer claimed 9 and the delivery was 10, so it understated by 1.
        // The 7 unpaid miles are not part of that comparison: the offer never
        // claimed to cover them.
        assertEquals(Miles.parse("1.0"), result.mileageVariance)
        assertEquals(Miles.parse("10.0"), result.earningMiles)
    }

    @Test
    fun `the unpaid share is worked out across every mile`() {
        val result = calculator().compute(
            listOf(trip("t1").copy(pickupMiles = Miles.parse("5.0"), returnMiles = Miles.parse("5.0")))
        ).single()
        // 10 unpaid out of 20 driven.
        assertEquals(BigDecimal("0.5000"), result.unpaidMileageShare)
    }

    @Test
    fun `a leg left out stays out instead of becoming a zero`() {
        val onlyDelivery = calculator().compute(listOf(trip("t1"))).single()
        assertNull(onlyDelivery.pickupMiles)
        assertNull(onlyDelivery.returnMiles)
        assertNull(onlyDelivery.unpaidMiles)
        // No unpaid mileage recorded means the share is unknown, not zero: a
        // 0% would read as "none of my driving was unpaid", which is a claim.
        assertNull(onlyDelivery.unpaidMileageShare)
        assertEquals(Miles.parse("10.0"), onlyDelivery.billableMiles)
    }

    @Test
    fun `a trip with only an unpaid leg recorded still costs fuel`() {
        val result = calculator().compute(
            listOf(
                trip("t1", offeredMiles = null, actualMiles = null)
                    .copy(returnMiles = Miles.parse("6.0"))
            )
        ).single()
        assertEquals(Miles.parse("6.0"), result.billableMiles)
        assertEquals(Money.parse("0.60"), result.fuelCost)
    }

    @Test
    fun `a negative leg is refused`() {
        assertFailsWith<IllegalArgumentException> {
            trip("t1").copy(pickupMiles = Miles.parse("-1"))
        }
        assertFailsWith<IllegalArgumentException> {
            trip("t1").copy(returnMiles = Miles.parse("-1"))
        }
    }

    @Test
    fun `a declined offer reports no miles driven, whatever it claimed`() {
        val declined = trip("t1", status = TripStatus.DECLINED)
            .copy(pickupMiles = Miles.parse("3.0"))
        val result = calculator().compute(listOf(declined)).single()

        // The offer's 9 claimed miles are kept for the acceptance rate, but no
        // car moved, so nothing is reported as driven and nothing is costed.
        assertNull(result.billableMiles)
        assertEquals(Money.ZERO, result.totalOverhead)
        assertEquals(Miles.parse("9.0"), result.offeredMiles)
    }

    // ---- the drive home, which belongs to the shift -------------------------

    @Test
    fun `a recorded drive home is costed on fuel and per-mile rules only`() {
        val rules = listOf(
            CostRule.perMile("r1", "Maintenance", MoneyPerMile.fromBigDecimal(BigDecimal("0.10"))),
            CostRule.perTrip("r2", "Bags", Money.parse("5.00")),
            CostRule.perHour("r3", "Phone", MoneyPerHour.fromBigDecimal(BigDecimal("9.00"))),
            insurance,
        )
        val shift = com.driverledger.core.model.Shift(
            id = "s1",
            startedAt = day1,
            endedAt = day1.plus(Duration.ofHours(4)),
            homeMiles = Miles.parse("10.0"),
            vehicleId = car.id,
        )
        val figures = calculator(rules).computeShifts(listOf(shift)).single()

        // 10 miles at 0.10 fuel + 0.10 maintenance. The per-trip, per-hour and
        // standing charges are deliberately absent: no trip was being done,
        // the clock had stopped, and the standing charge is already shared
        // across the trips.
        assertEquals(Money.parse("2.00"), figures.commuteCost)
        assertEquals(Money.parse("1.00"), figures.fuelCost)
        assertEquals(setOf("r1"), figures.costLines.mapNotNull { it.ruleId }.toSet())
    }

    @Test
    fun `a shift with no drive home recorded costs nothing extra`() {
        val shift = com.driverledger.core.model.Shift(
            id = "s1",
            startedAt = day1,
            endedAt = day1.plus(Duration.ofHours(4)),
            homeMiles = null,
            vehicleId = car.id,
        )
        val figures = calculator().computeShifts(listOf(shift)).single()
        assertEquals(Money.ZERO, figures.commuteCost)
        assertNull(figures.homeMiles)
        assertTrue(figures.costLines.isEmpty())
    }

    @Test
    fun `a zero drive home is treated the same as none`() {
        val shift = com.driverledger.core.model.Shift(
            id = "s1",
            startedAt = day1,
            homeMiles = Miles.ZERO,
            vehicleId = car.id,
        )
        assertEquals(Money.ZERO, calculator().computeShifts(listOf(shift)).single().commuteCost)
    }

    @Test
    fun `computeShifts returns one result per shift, in order`() {
        val shifts = (1..3).map { index ->
            com.driverledger.core.model.Shift(
                id = "s$index",
                startedAt = day1.plus(Duration.ofDays(index.toLong())),
                homeMiles = if (index == 2) Miles.parse("5.0") else null,
                vehicleId = car.id,
            )
        }
        val figures = calculator().computeShifts(shifts)
        assertEquals(listOf("s1", "s2", "s3"), figures.map { it.shiftId })
        assertEquals(listOf(false, true, false), figures.map { it.commuteCost.isPositive })
    }

    // ---- which records count ------------------------------------------------

    @Test
    fun `a declined offer earns nothing and costs nothing`() {
        val result = calculator(
            listOf(CostRule.perTrip("r2", "Bags", Money.parse("0.15")))
        ).compute(listOf(trip("t1", status = TripStatus.DECLINED))).single()

        assertEquals(Money.ZERO, result.grossEarnings)
        assertEquals(Money.ZERO, result.totalOverhead)
        assertEquals(Money.ZERO, result.netProfit)
        // The offer is still remembered for the acceptance rate.
        assertEquals(Money.parse("8.00"), result.offeredPay)
    }

    @Test
    fun `a cancelled trip still counts its part pay and its real miles`() {
        val result = calculator().compute(
            listOf(trip("t1", status = TripStatus.CANCELLED, base = "3.00", tips = "0.00", actualMiles = "2.7"))
        ).single()

        assertEquals(Money.parse("3.00"), result.grossEarnings)
        assertEquals(Money.parse("0.27"), result.fuelCost)
        assertEquals(Money.parse("2.73"), result.netProfit)
    }

    @Test
    fun `a deleted trip is left out entirely`() {
        val live = trip("t1")
        val gone = trip("t2").copy(deletedAt = day1.plus(Duration.ofHours(2)))
        val results = calculator().compute(listOf(live, gone))

        assertEquals(listOf("t1"), results.map { it.tripId })
    }

    @Test
    fun `a deleted trip can still be costed for an undo preview`() {
        val gone = trip("t2").copy(deletedAt = day1.plus(Duration.ofHours(2)))
        val results = calculator().compute(listOf(gone), includeDeleted = true)
        assertEquals(1, results.size)
        assertEquals(Money.parse("10.00"), results.single().grossEarnings)
    }

    // ---- editing ------------------------------------------------------------

    @Test
    fun `correcting the mileage changes the costs and nothing else`() {
        val before = calculator().compute(listOf(trip("t1", actualMiles = "10.0"))).single()
        val after = calculator().compute(listOf(trip("t1", actualMiles = "20.0"))).single()

        assertEquals(before.grossEarnings, after.grossEarnings)
        assertEquals(Money.parse("1.00"), before.fuelCost)
        assertEquals(Money.parse("2.00"), after.fuelCost)
        assertEquals(Money.parse("9.00"), before.netProfit)
        assertEquals(Money.parse("8.00"), after.netProfit)
    }

    @Test
    fun `adding a tip after the fact raises the profit by exactly the tip`() {
        val before = calculator().compute(listOf(trip("t1", tips = "6.00"))).single()
        val after = calculator().compute(listOf(trip("t1", tips = "9.50"))).single()
        assertEquals(Money.parse("3.50"), after.netProfit - before.netProfit)
    }

    // ---- standing charges ---------------------------------------------------

    private val insurance = CostRule.standing(
        id = "ins",
        label = "Insurance",
        amount = Money.parse("46.00"),
        period = CostPeriod.MONTH,
        allocation = FixedCostAllocation.BY_MILES,
    )

    @Test
    fun `a standing charge is shared out and the shares add up exactly`() {
        val trips = listOf(
            trip("t1", minutesIn = 0, actualMiles = "5.8"),
            trip("t2", minutesIn = 60, actualMiles = "9.4"),
            trip("t3", minutesIn = 120, actualMiles = "3.4"),
        )
        val results = calculator(listOf(insurance)).compute(trips)

        val shares = results.map { it.standingCharges }
        assertEquals(Money.parse("46.00"), shares.sumOfMoney())
        // Shared by miles, so the longest trip carries the most.
        assertTrue(shares[1] > shares[0])
        assertTrue(shares[0] > shares[2])
    }

    @Test
    fun `the figure excluding standing charges never moves when other trips appear`() {
        val alone = calculator(listOf(insurance)).compute(listOf(trip("t1"))).single()
        val crowded = calculator(listOf(insurance))
            .compute(listOf(trip("t1"), trip("t2", minutesIn = 60), trip("t3", minutesIn = 120)))
            .first { it.tripId == "t1" }

        assertEquals(alone.netProfitBeforeStandingCharges, crowded.netProfitBeforeStandingCharges)
        // The whole-period figure does move, which is why both are reported.
        assertTrue(crowded.standingCharges < alone.standingCharges)
    }

    @Test
    fun `deleting a trip gives its share of a standing charge back to the others`() {
        val all = listOf(trip("t1"), trip("t2", minutesIn = 60), trip("t3", minutesIn = 120))
        val afterDelete = listOf(all[0], all[1], all[2].copy(deletedAt = day1.plus(Duration.ofDays(1))))

        val before = calculator(listOf(insurance)).compute(all)
        val after = calculator(listOf(insurance)).compute(afterDelete)

        assertEquals(Money.parse("46.00"), before.map { it.standingCharges }.sumOfMoney())
        assertEquals(Money.parse("46.00"), after.map { it.standingCharges }.sumOfMoney())
        assertEquals(2, after.size)
    }

    @Test
    fun `a standing charge shared by trip count splits evenly`() {
        val byCount = insurance.copy(
            allocation = FixedCostAllocation.BY_TRIP_COUNT,
            fixedAmount = Money.parse("10.00"),
        )
        val results = calculator(listOf(byCount))
            .compute(listOf(trip("t1"), trip("t2", minutesIn = 60), trip("t3", minutesIn = 120)))

        assertEquals(Money.parse("10.00"), results.map { it.standingCharges }.sumOfMoney())
        assertEquals(listOf(334L, 333L, 333L), results.map { it.standingCharges.cents })
    }

    @Test
    fun `trips in different months do not share each other's standing charge`() {
        val november = trip("t1")
        val december = trip("t2").copy(
            offeredAt = Instant.parse("2026-12-10T19:00:00Z"),
            acceptedAt = Instant.parse("2026-12-10T19:01:00Z"),
            startedAt = Instant.parse("2026-12-10T19:02:00Z"),
            completedAt = Instant.parse("2026-12-10T19:32:00Z"),
        )
        val results = calculator(listOf(insurance)).compute(listOf(november, december))

        // Each month carries its own full charge.
        assertEquals(Money.parse("46.00"), results[0].standingCharges)
        assertEquals(Money.parse("46.00"), results[1].standingCharges)
    }

    @Test
    fun `a standing charge with no earning trips in the period is not charged to anyone`() {
        val declinedOnly = listOf(trip("t1", status = TripStatus.DECLINED))
        val results = calculator(listOf(insurance)).compute(declinedOnly)
        assertEquals(Money.ZERO, results.single().standingCharges)
    }

    // ---- rules and dates ----------------------------------------------------

    @Test
    fun `a rule that has been superseded does not change old trips`() {
        val old = CostRule.perMile(
            "r1", "Maintenance", MoneyPerMile.fromBigDecimal(BigDecimal("0.10"))
        ).copy(effectiveTo = java.time.LocalDate.of(2026, 11, 9))
        val new = CostRule.perMile(
            "r2", "Maintenance", MoneyPerMile.fromBigDecimal(BigDecimal("0.20"))
        ).copy(effectiveFrom = java.time.LocalDate.of(2026, 11, 10))

        // The trip is on 2026-11-10 local, so only the new rule applies.
        val result = calculator(listOf(old, new)).compute(listOf(trip("t1"))).single()
        assertEquals(listOf("r2"), result.costLines.mapNotNull { it.ruleId })
        assertEquals(Money.parse("2.00"), result.costLines.single { it.ruleId == "r2" }.amount)
    }

    @Test
    fun `an inactive rule is ignored`() {
        val off = CostRule.perTrip("r1", "Bags", Money.parse("5.00")).copy(active = false)
        val result = calculator(listOf(off)).compute(listOf(trip("t1"))).single()
        assertTrue(result.costLines.none { it.ruleId == "r1" })
    }

    @Test
    fun `a rule for another vehicle is ignored`() {
        val other = CostRule.perTrip("r1", "Van tolls", Money.parse("5.00"))
            .copy(vehicleId = "veh-2")
        val result = calculator(listOf(other)).compute(listOf(trip("t1"))).single()
        assertTrue(result.costLines.none { it.ruleId == "r1" })
    }

    // ---- determinism --------------------------------------------------------

    @Test
    fun `the same input always gives the same output, in the same order`() {
        val rules = listOf(
            insurance,
            CostRule.perMile("r1", "Maintenance", MoneyPerMile.fromBigDecimal(BigDecimal("0.085"))),
            CostRule.perHour("r3", "Phone", MoneyPerHour.fromBigDecimal(BigDecimal("0.40"))),
        )
        val trips = listOf(
            trip("t3", minutesIn = 120),
            trip("t1", minutesIn = 0),
            trip("t2", minutesIn = 60),
        )
        val first = calculator(rules).compute(trips)
        val second = calculator(rules).compute(trips.reversed())

        assertEquals(listOf("t1", "t2", "t3"), first.map { it.tripId })
        assertEquals(first, second)
    }

    @Test
    fun `no trips produce no results rather than an error`() {
        assertEquals(emptyList(), calculator(listOf(insurance)).compute(emptyList()))
    }
}
