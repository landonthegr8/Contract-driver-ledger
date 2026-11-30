package com.driverledger.core.calc

import com.driverledger.core.demo.DemoData
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import kotlin.test.assertTrue
import java.math.BigDecimal
import java.time.Duration
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/**
 * Locks down the figures the sample records produce.
 *
 * These numbers were worked through by hand and then checked a second time by
 * reading the exported spreadsheet back with an unrelated library (see
 * `tools/verify_export.py`). If a change to the arithmetic moves any of them,
 * that change needs explaining — which is the point of a test like this.
 */
class DemoFiguresTest {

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

    @Test
    fun `gross earnings are the three pay parts added up`() {
        val overall = ledger.overall()
        assertEquals(Money.parse("26.35"), overall.basePay)
        assertEquals(Money.parse("44.75"), overall.tips)
        assertEquals(Money.parse("3.50"), overall.incentives)
        assertEquals(Money.parse("74.60"), overall.grossEarnings)
        assertEquals(
            overall.basePay + overall.tips + overall.incentives,
            overall.grossEarnings,
        )
    }

    @Test
    fun `overhead and net profit hold their exact values`() {
        val overall = ledger.overall()
        assertEquals(Money.parse("10.78"), overall.fuelCost)
        assertEquals(Money.parse("34.54"), overall.directCosts)
        assertEquals(Money.parse("46.00"), overall.standingCharges)
        assertEquals(Money.parse("2.60"), overall.commuteCosts)
        assertEquals(Money.parse("85.94"), overall.totalOverhead)
        assertEquals(Money.parse("-11.34"), overall.netProfit)
    }

    @Test
    fun `counting the unpaid legs is what turns this weekend from a profit into a loss`() {
        // The whole reason the app exists, pinned as a test.
        //
        // Costed on the delivery legs alone, the sample weekend clears 9.05.
        // Counted honestly — including the drive to each pickup and the drive
        // away afterwards — it loses 8.54. Same pay, same offers; the
        // difference is 48.4 miles of fuel and wear that nobody paid for.
        val honest = ledger.overall()
        assertEquals(Money.parse("-11.34"), honest.netProfit)
        assertTrue(honest.netProfit.isNegative)

        val paidLegsOnly = Ledger.build(
            trips = DemoData.trips.map { it.copy(pickupMiles = null, returnMiles = null) },
            shifts = DemoData.shifts.map {
                it.copy(homeMiles = null, unassignedMiles = null)
            },
            services = DemoData.services,
            vehicles = DemoData.vehicles,
            fuelPurchases = DemoData.fuelPurchases,
            costRules = DemoData.costRules,
            zone = DemoData.ZONE,
        ).overall()

        assertEquals(Money.parse("9.05"), paidLegsOnly.netProfit)
        assertEquals(
            Money.parse("20.39"),
            paidLegsOnly.netProfit - honest.netProfit,
        )
        // Gross pay is identical; only the cost of earning it changed.
        assertEquals(paidLegsOnly.grossEarnings, honest.grossEarnings)
    }

    @Test
    fun `offered pay was well above what the work actually paid`() {
        // The whole point of the app: 90.20 was dangled, 74.60 arrived, and
        // 8.54 was lost after the cost of earning it.
        val overall = ledger.overall()
        assertEquals(Money.parse("90.20"), overall.offeredPay)
        assertEquals(Money.parse("74.60"), overall.grossEarnings)
        assertEquals(Money.parse("-11.34"), overall.netProfit)
    }

    @Test
    fun `mileage and the gap between claim and reality`() {
        val overall = ledger.overall()
        assertEquals(Miles.parse("54.1"), overall.actualMiles)
        assertEquals(Miles.parse("49.5"), overall.offerStatedMiles)
        assertEquals(Miles.parse("4.6"), overall.mileageVariance)
    }

    @Test
    fun `the three legs, and how much of the driving went unpaid`() {
        val overall = ledger.overall()
        assertEquals(Miles.parse("22.1"), overall.pickupMiles)
        assertEquals(Miles.parse("54.1"), overall.actualMiles)
        assertEquals(Miles.parse("26.3"), overall.returnMiles)
        assertEquals(Miles.parse("8.4"), overall.commuteMiles)
        // Driven on shift and on no trip: out to where the work was, and
        // repositioning afterwards.
        assertEquals(Miles.parse("9.0"), overall.offTripMiles)
        assertEquals(Miles.parse("119.9"), overall.totalMiles)
        assertEquals(Miles.parse("65.8"), overall.unpaidMiles)

        // Well over half of every mile driven was unpaid. The offers mentioned
        // 49.5 miles; the car did 119.9.
        assertEquals(BigDecimal("0.5488"), overall.unpaidMileageShare)
        assertTrue(overall.totalMiles > overall.offerStatedMiles + overall.offerStatedMiles)

        // The legs add up, and so do the per-trip figures.
        assertEquals(
            overall.pickupMiles + overall.actualMiles + overall.returnMiles +
                overall.commuteMiles + overall.offTripMiles,
            overall.totalMiles,
        )
        // Only trips that were actually driven contribute miles. A declined
        // offer keeps its claimed mileage for the acceptance rate but has no
        // billable miles at all.
        assertEquals(
            Miles.sum(ledger.trips.mapNotNull { it.economics.billableMiles }) +
                overall.commuteMiles + overall.offTripMiles,
            overall.totalMiles,
        )
        assertTrue(
            ledger.trips
                .filter { !it.trip.status.countsInEarnings }
                .all { it.economics.billableMiles == null },
            "a trip that was never driven must report no miles driven",
        )
    }

    @Test
    fun `the rates a driver would actually look at`() {
        val overall = ledger.overall()
        assertEquals(BigDecimal("-0.1520"), overall.netMargin)
        assertEquals(BigDecimal("0.7500"), overall.acceptanceRate)
        assertEquals(Duration.ofHours(8).plusMinutes(45), overall.hourlyWindow)
        assertEquals(HourlyBasis.CLOCKED, overall.hourlyBasis)
        assertEquals(BigDecimal("-1.30"), overall.netPerHour!!.toBigDecimal(2))
        // Divided by all 119.9 miles, not just the 54.1 that were paid for.
        assertEquals(BigDecimal("-0.0946"), overall.netPerMile!!.toBigDecimal(4))
    }

    @Test
    fun `each day holds its own exact figures and they add up`() {
        val days = ledger.byPeriod(PeriodGranularity.DAY)
        assertEquals(2, days.size)

        val saturday = days[0]
        val friday = days[1]
        assertEquals("Sat 14 Nov 2026", saturday.label)
        assertEquals("Fri 13 Nov 2026", friday.label)

        assertEquals(Money.parse("42.10"), friday.grossEarnings)
        // Friday carries the 2.60 cost of its drive home; Saturday has none.
        assertEquals(Money.parse("50.64"), friday.totalOverhead)
        assertEquals(Money.parse("-8.54"), friday.netProfit)

        assertEquals(Money.parse("32.50"), saturday.grossEarnings)
        // Saturday's trip-9 is the shop-and-deliver order. Recording the
        // twenty-two minutes in the store adds ten minutes to the job, and ten
        // minutes of the phone-and-data rate is seven cents -- which is the
        // whole of the difference between this and the figures before the
        // shopping could be written down. It also takes Saturday from seven
        // cents of profit to nothing at all, which is the honest answer.
        // Saturday also carries nine miles driven on shift and on no trip,
        // which cost 2.80 in fuel and per-mile wear and take the day from
        // breaking even to a small loss. They were always being driven; this
        // is the first version of the app with anywhere to put them.
        assertEquals(Money.parse("35.30"), saturday.totalOverhead)
        assertEquals(Money.parse("-2.80"), saturday.netProfit)

        assertEquals(ledger.overall().netProfit, friday.netProfit + saturday.netProfit)
    }

    @Test
    fun `measured fuel economy and the rolling figure`() {
        val model = ledger.fuelModels.getValue(DemoData.vehicle.id)
        assertEquals(2, model.intervals.size)

        assertEquals(Miles.parse("311.5"), model.intervals[0].distance)
        assertEquals(BigDecimal("30.527"), model.intervals[0].efficiency.toBigDecimal())
        assertEquals(Miles.parse("352.3"), model.intervals[1].distance)
        assertEquals(BigDecimal("31.917"), model.intervals[1].efficiency.toBigDecimal())

        // 663.8 miles on 21.242 gallons, not the mean of 30.527 and 31.917.
        val rolling = model.rollingEfficiency
        assertNotNull(rolling)
        assertEquals(BigDecimal("31.249"), rolling.toBigDecimal())
    }

    @Test
    fun `only the one genuinely incomplete trip carries a warning`() {
        val warned = ledger.trips.filter { it.economics.hasWarnings }
        assertEquals(listOf("trip-8"), warned.map { it.trip.id })
        assertEquals(
            setOf(CalculationWarning.EARNINGS_MISSING),
            warned.single().economics.warnings,
        )
    }

    @Test
    fun `the figures do not depend on the order records are stored in`() {
        val shuffled = Ledger.build(
            trips = DemoData.trips.reversed(),
            shifts = DemoData.shifts.reversed(),
            services = DemoData.services,
            vehicles = DemoData.vehicles,
            fuelPurchases = DemoData.fuelPurchases.reversed(),
            costRules = DemoData.costRules.reversed(),
            zone = DemoData.ZONE,
        )
        assertEquals(ledger.overall().netProfit, shuffled.overall().netProfit)
        assertEquals(ledger.overall().totalOverhead, shuffled.overall().totalOverhead)
        assertEquals(
            ledger.trips.map { it.trip.id },
            shuffled.trips.map { it.trip.id },
        )
    }
}
