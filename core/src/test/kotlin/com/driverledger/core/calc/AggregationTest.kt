package com.driverledger.core.calc

import com.driverledger.core.demo.DemoData
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.sumOfMoney
import com.driverledger.core.model.TripStatus
import java.math.BigDecimal
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AggregationTest {

    private val ledger = DemoData.snapshot().let { snapshot ->
        Ledger.build(
            trips = snapshot.trips,
            shifts = snapshot.shifts,
            services = snapshot.services,
            vehicles = snapshot.vehicles,
            fuelPurchases = snapshot.fuelPurchases,
            costRules = snapshot.costRules,
            zone = DemoData.ZONE,
        )
    }

    // ---- what is counted ----------------------------------------------------

    @Test
    fun `the deleted trip is invisible everywhere`() {
        assertTrue(ledger.trips.none { it.trip.id == "trip-14" })
        // Its 99.00 and 90 miles would be unmistakable in the totals.
        assertTrue(ledger.overall().grossEarnings < Money.parse("100.00"))
        assertTrue(ledger.overall().actualMiles < Miles.parse("80"))
    }

    @Test
    fun `totals are the sum of the per-trip figures, plus the shift's own costs`() {
        val overall = ledger.overall()

        // Pay is purely a per-trip matter.
        assertEquals(
            ledger.trips.map { it.economics.grossEarnings }.sumOfMoney(),
            overall.grossEarnings,
        )

        // Costs are not. A drive home, and the driving between jobs that was
        // on no trip at all, belong to the night rather than to any one trip,
        // so both are added at this level and neither is ever smeared across
        // the trips. That is what keeps a trip's own profit a property of
        // that trip, unchanged by anything that happened before or after it.
        val shiftCosts = overall.commuteCosts + overall.offTripCosts
        assertEquals(
            ledger.trips.map { it.economics.totalOverhead }.sumOfMoney() + shiftCosts,
            overall.totalOverhead,
        )
        assertEquals(
            ledger.trips.map { it.economics.netProfit }.sumOfMoney() - shiftCosts,
            overall.netProfit,
        )
    }

    @Test
    fun `a drive home is counted only for the shift that recorded one`() {
        val summaries = ledger.shiftSummaries().toMap()
        val friday = summaries.keys.single { it.id == "shift-fri" }
        val saturday = summaries.keys.single { it.id == "shift-sat" }

        // Friday went straight home and counted it.
        assertEquals(Miles.parse("8.4"), summaries[friday]!!.commuteMiles)
        assertTrue(summaries[friday]!!.commuteCosts.isPositive)

        // Saturday stopped for shopping, so nothing was counted — and nothing
        // was invented in its place.
        assertEquals(Miles.ZERO, summaries[saturday]!!.commuteMiles)
        assertEquals(Money.ZERO, summaries[saturday]!!.commuteCosts)

        // The two shifts account for the whole figure.
        assertEquals(
            ledger.overall().commuteCosts,
            summaries.values.map { it.commuteCosts }.sumOfMoney(),
        )
    }

    @Test
    fun `the drive home does not change any trip's own profit`() {
        val withCommute = ledger.trips.associate { it.trip.id to it.economics.netProfit }
        val withoutCommute = Ledger.build(
            trips = DemoData.trips,
            shifts = DemoData.shifts.map { it.copy(homeMiles = null) },
            services = DemoData.services,
            vehicles = DemoData.vehicles,
            fuelPurchases = DemoData.fuelPurchases,
            costRules = DemoData.costRules,
            zone = DemoData.ZONE,
        ).trips.associate { it.trip.id to it.economics.netProfit }

        assertEquals(withCommute, withoutCommute)
    }

    @Test
    fun `net profit is gross less overhead, exactly`() {
        val overall = ledger.overall()
        assertEquals(overall.grossEarnings - overall.totalOverhead, overall.netProfit)
    }

    @Test
    fun `the whole month's insurance is shared out and nothing is lost`() {
        val shares = ledger.trips.map { it.economics.standingCharges }.sumOfMoney()
        assertEquals(Money.parse("46.00"), shares)
    }

    // ---- shifts -------------------------------------------------------------

    @Test
    fun `each shift totals only its own trips`() {
        val summaries = ledger.shiftSummaries().toMap()
        val friday = summaries.keys.single { it.id == "shift-fri" }
        val saturday = summaries.keys.single { it.id == "shift-sat" }

        assertEquals(5, summaries[friday]!!.completedCount)
        assertEquals(1, summaries[friday]!!.cancelledCount)
        assertEquals(2, summaries[friday]!!.declinedCount)

        assertEquals(3, summaries[saturday]!!.completedCount)
        assertEquals(1, summaries[saturday]!!.declinedCount)
        assertEquals(1, summaries[saturday]!!.pendingOffers)
    }

    @Test
    fun `the two shifts together account for every trip`() {
        val summaries = ledger.shiftSummaries().map { it.second }
        val shiftGross = summaries.map { it.grossEarnings }.sumOfMoney()
        assertEquals(ledger.overall().grossEarnings, shiftGross)
    }

    @Test
    fun `an hourly figure uses clocked time, which includes waiting`() {
        val (shift, summary) = ledger.shiftSummaries().single { it.first.id == "shift-fri" }
        assertEquals(HourlyBasis.CLOCKED, summary.hourlyBasis)
        assertEquals(shift.duration, summary.clockedTime)
        // Clocked time is longer than time on trips, so the hourly figure is
        // lower than a trips-only figure would be. That is the honest one.
        assertTrue(summary.clockedTime!! > summary.onTripTime)
        assertNotNull(summary.netPerHour)
    }

    @Test
    fun `a shift still running is measured up to the moment asked about`() {
        val open = DemoData.shifts.first().copy(id = "shift-open", endedAt = null)
        val summary = Aggregator.forShift(
            shift = open,
            trips = ledger.trips,
            upTo = open.startedAt.plus(Duration.ofHours(2)),
        )
        assertEquals(Duration.ofHours(2), summary.clockedTime)
    }

    @Test
    fun `with no shift recorded the hourly figure falls back to time on trips`() {
        val noShifts = Ledger.build(
            trips = DemoData.trips,
            vehicles = DemoData.vehicles,
            fuelPurchases = DemoData.fuelPurchases,
            costRules = DemoData.costRules,
            services = DemoData.services,
            zone = DemoData.ZONE,
        )
        val summary = noShifts.overall()
        assertEquals(HourlyBasis.ON_TRIP, summary.hourlyBasis)
        assertEquals(summary.onTripTime, summary.hourlyWindow)
    }

    @Test
    fun `no time at all means no hourly figure rather than a wrong one`() {
        val timeless = Ledger.build(
            trips = DemoData.trips.map {
                it.copy(startedAt = null, acceptedAt = null, completedAt = null)
            },
            vehicles = DemoData.vehicles,
            zone = DemoData.ZONE,
        )
        val summary = timeless.overall()
        assertEquals(HourlyBasis.NONE, summary.hourlyBasis)
        assertNull(summary.hourlyWindow)
        assertNull(summary.netPerHour)
    }

    // ---- periods ------------------------------------------------------------

    @Test
    fun `the demo falls on two days, newest first`() {
        val days = ledger.byPeriod(PeriodGranularity.DAY)
        assertEquals(2, days.size)
        assertTrue(days[0].key!!.start > days[1].key!!.start)
    }

    @Test
    fun `both demo days fall in the same week and the same month`() {
        assertEquals(1, ledger.byPeriod(PeriodGranularity.WEEK).size)
        assertEquals(1, ledger.byPeriod(PeriodGranularity.MONTH).size)
    }

    @Test
    fun `daily totals add back up to the overall total`() {
        val days = ledger.byPeriod(PeriodGranularity.DAY)
        assertEquals(ledger.overall().grossEarnings, days.map { it.grossEarnings }.sumOfMoney())
        assertEquals(ledger.overall().netProfit, days.map { it.netProfit }.sumOfMoney())
    }

    @Test
    fun `grouping respects the driver's time zone, not UTC`() {
        // The Friday shift starts at 23:00 UTC, which is 16:00 in Denver.
        // In UTC the trips would straddle midnight into Saturday.
        val denver = ledger.byPeriod(PeriodGranularity.DAY)
        val utc = Ledger.build(
            trips = DemoData.trips,
            shifts = DemoData.shifts,
            vehicles = DemoData.vehicles,
            fuelPurchases = DemoData.fuelPurchases,
            costRules = DemoData.costRules,
            zone = java.time.ZoneId.of("UTC"),
        ).byPeriod(PeriodGranularity.DAY)

        assertEquals(2, denver.size)
        assertTrue(utc.size >= 2)
        // Same money however it is sliced.
        assertEquals(
            denver.map { it.grossEarnings }.sumOfMoney(),
            utc.map { it.grossEarnings }.sumOfMoney(),
        )
    }

    // ---- rates and ratios ---------------------------------------------------

    @Test
    fun `the acceptance rate ignores offers not yet decided on`() {
        val overall = ledger.overall()
        // 9 accepted (5 completed + 1 cancelled Friday, 3 completed Saturday),
        // 3 declined, and 1 still undecided which counts on neither side.
        assertEquals(9, overall.acceptedCount)
        assertEquals(3, overall.declinedCount)
        assertEquals(12, overall.decidedOffers)
        assertEquals(1, overall.pendingOffers)
        assertEquals(BigDecimal("0.7500"), overall.acceptanceRate)
    }

    @Test
    fun `an empty period reports no rates instead of zeroes`() {
        val empty = Aggregator.overall(emptyList())
        assertTrue(empty.isEmpty)
        assertNull(empty.acceptanceRate)
        assertNull(empty.netMargin)
        assertNull(empty.netPerMile)
        assertNull(empty.netPerHour)
        assertNull(empty.netPerTrip)
        assertEquals(Money.ZERO, empty.netProfit)
    }

    @Test
    fun `offers claim fewer miles than the trips really take`() {
        val overall = ledger.overall()
        assertTrue(
            overall.mileageVariance.isPositive,
            "demo data is built so actual mileage exceeds the offers' claims",
        )
        assertEquals(overall.actualMiles - overall.offerStatedMiles, overall.mileageVariance)
    }

    @Test
    fun `per-service totals add back up to the overall total`() {
        val services = ledger.byService()
        assertEquals(3, services.size)
        assertEquals(
            ledger.overall().grossEarnings,
            services.values.map { it.grossEarnings }.sumOfMoney(),
        )
    }

    @Test
    fun `declined offers keep their offered pay in the totals for comparison`() {
        val declined = ledger.trips.filter { it.trip.status == TripStatus.DECLINED }
        assertEquals(3, declined.size)
        assertTrue(declined.all { it.economics.grossEarnings.isZero })
        assertTrue(declined.all { it.economics.offeredPay.isPositive })
    }
}
