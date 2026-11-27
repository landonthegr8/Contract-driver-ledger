package com.driverledger.core.calc

import com.driverledger.core.demo.DemoData
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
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
        assertEquals(Money.parse("5.70"), overall.fuelCost)
        assertEquals(Money.parse("19.48"), overall.directCosts)
        assertEquals(Money.parse("46.00"), overall.standingCharges)
        assertEquals(Money.parse("65.48"), overall.totalOverhead)
        assertEquals(Money.parse("9.12"), overall.netProfit)
    }

    @Test
    fun `offered pay was well above what the work actually paid`() {
        // The whole point of the app: 90.20 was dangled, 74.60 arrived, and
        // 9.12 was left after the cost of earning it.
        val overall = ledger.overall()
        assertEquals(Money.parse("90.20"), overall.offeredPay)
        assertEquals(Money.parse("74.60"), overall.grossEarnings)
        assertEquals(Money.parse("9.12"), overall.netProfit)
    }

    @Test
    fun `mileage and the gap between claim and reality`() {
        val overall = ledger.overall()
        assertEquals(Miles.parse("54.1"), overall.actualMiles)
        assertEquals(Miles.parse("49.5"), overall.offerStatedMiles)
        assertEquals(Miles.parse("4.6"), overall.mileageVariance)
    }

    @Test
    fun `the rates a driver would actually look at`() {
        val overall = ledger.overall()
        assertEquals(BigDecimal("0.1223"), overall.netMargin)
        assertEquals(BigDecimal("0.7500"), overall.acceptanceRate)
        assertEquals(Duration.ofHours(8).plusMinutes(45), overall.hourlyWindow)
        assertEquals(HourlyBasis.CLOCKED, overall.hourlyBasis)
        assertEquals(BigDecimal("1.04"), overall.netPerHour!!.toBigDecimal(2))
        assertEquals(BigDecimal("0.1686"), overall.netPerMile!!.toBigDecimal(4))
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
        assertEquals(Money.parse("38.31"), friday.totalOverhead)
        assertEquals(Money.parse("3.79"), friday.netProfit)

        assertEquals(Money.parse("32.50"), saturday.grossEarnings)
        assertEquals(Money.parse("27.17"), saturday.totalOverhead)
        assertEquals(Money.parse("5.33"), saturday.netProfit)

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
