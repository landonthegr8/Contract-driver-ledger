package com.driverledger.core.calc

import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerHour
import com.driverledger.core.money.MoneyPerMile
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration

/** Which stretch of time an hourly figure is worked out against. */
enum class HourlyBasis {
    /** Time logged on, idle minutes included. The figure that matters. */
    CLOCKED,

    /** Only the time spent on trips, because no shift was recorded. */
    ON_TRIP,

    /** No usable time at all. */
    NONE,
}

/**
 * Totals for a shift, a day, a week, a month, a year or everything.
 *
 * Counts and money are kept apart from the ratios, and every ratio can be
 * null. A dashboard that would otherwise divide by zero shows a dash instead
 * of a number, which is the whole reason these are nullable.
 */
data class Summary(
    val label: String,
    val key: PeriodKey?,

    // --- counts ---
    /** Offers the driver actually decided on: accepted or declined. */
    val decidedOffers: Int,
    val acceptedCount: Int,
    val declinedCount: Int,
    val completedCount: Int,
    val cancelledCount: Int,
    /** Offers recorded but not yet acted on. Excluded from the acceptance rate. */
    val pendingOffers: Int,

    // --- money ---
    val offeredPay: Money,
    val basePay: Money,
    val tips: Money,
    val incentives: Money,
    val grossEarnings: Money,
    val fuelCost: Money,
    val directCosts: Money,
    val standingCharges: Money,

    // --- distance and time ---
    val actualMiles: Miles,
    val offerStatedMiles: Miles,
    val onTripTime: Duration,
    val clockedTime: Duration?,

    val warnings: Set<CalculationWarning>,
) {
    val totalOverhead: Money get() = directCosts + standingCharges
    val netProfit: Money get() = grossEarnings - totalOverhead
    val netProfitBeforeStandingCharges: Money get() = grossEarnings - directCosts

    /** How many miles further the trips turned out to be than advertised. */
    val mileageVariance: Miles get() = actualMiles - offerStatedMiles

    /** Trips that contributed earnings. */
    val earningTrips: Int get() = completedCount + cancelledCount

    val hourlyBasis: HourlyBasis
        get() = when {
            clockedTime != null && !clockedTime.isZero -> HourlyBasis.CLOCKED
            !onTripTime.isZero -> HourlyBasis.ON_TRIP
            else -> HourlyBasis.NONE
        }

    /** The stretch of time the hourly figures use. */
    val hourlyWindow: Duration?
        get() = when (hourlyBasis) {
            HourlyBasis.CLOCKED -> clockedTime
            HourlyBasis.ON_TRIP -> onTripTime
            HourlyBasis.NONE -> null
        }

    val netPerHour: MoneyPerHour?
        get() = hourlyWindow?.let { MoneyPerHour.from(netProfit, it) }

    val grossPerHour: MoneyPerHour?
        get() = hourlyWindow?.let { MoneyPerHour.from(grossEarnings, it) }

    val netPerMile: MoneyPerMile?
        get() = if (actualMiles.isPositive) MoneyPerMile.from(netProfit, actualMiles) else null

    val grossPerMile: MoneyPerMile?
        get() = if (actualMiles.isPositive) MoneyPerMile.from(grossEarnings, actualMiles) else null

    /** Share of the gross left over as profit, from 0 to 1. */
    val netMargin: BigDecimal?
        get() = netProfit.ratioTo(grossEarnings, scale = 4)

    /** Share of decided offers that were accepted, from 0 to 1. */
    val acceptanceRate: BigDecimal?
        get() = if (decidedOffers == 0) {
            null
        } else {
            BigDecimal.valueOf(acceptedCount.toLong())
                .divide(BigDecimal.valueOf(decidedOffers.toLong()), 4, RoundingMode.HALF_UP)
        }

    /** Average profit for each earning trip. */
    val netPerTrip: Money?
        get() = if (earningTrips == 0) null else netProfit.dividedBy(earningTrips.toLong())

    val isEmpty: Boolean
        get() = decidedOffers == 0 && pendingOffers == 0
}
