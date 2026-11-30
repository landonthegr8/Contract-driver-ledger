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
    /**
     * What the drives home cost, for the shifts where the driver chose to
     * count them. Zero when none were recorded.
     */
    val commuteCosts: Money,
    /**
     * What the driving that belonged to no trip cost: the run out to where
     * the work is, repositioning between jobs, cruising while waiting.
     *
     * Kept apart from [commuteCosts] because the drive home is a judgement
     * the driver makes and this is not — these miles were driven because of
     * the work, during working time the driver marked themselves.
     */
    val offTripCosts: Money,

    // --- distance and time ---
    /** The unpaid drives to pickups. */
    val pickupMiles: Miles,
    /** The paid legs: pickup to customer. */
    val actualMiles: Miles,
    /** The unpaid drives away afterwards — to a store or a waiting zone. */
    val returnMiles: Miles,
    /** The drives home at the end of a shift, where they were counted. */
    val commuteMiles: Miles,
    /** Miles driven on shift that no trip accounted for. */
    val offTripMiles: Miles,
    val offerStatedMiles: Miles,
    val onTripTime: Duration,
    val clockedTime: Duration?,

    val warnings: Set<CalculationWarning>,
) {
    /**
     * Everything it cost to earn this period's money.
     *
     * Note that this is **not** simply the sum of the per-trip overheads: it
     * also carries the drives home, which belong to a shift rather than to any
     * one trip. The identity is
     *
     *     netProfit = sum(each trip's netProfit) − commuteCosts − offTripCosts
     *
     * which is why a trip's own profit stays a property of that trip and never
     * shifts because of something that happened between deliveries or after
     * the last one.
     */
    val totalOverhead: Money
        get() = directCosts + standingCharges + commuteCosts + offTripCosts
    val netProfit: Money get() = grossEarnings - totalOverhead
    val netProfitBeforeStandingCharges: Money get() = grossEarnings - directCosts

    /**
     * Every mile driven: the paid legs plus the unpaid ones.
     *
     * This is the figure the per-mile rates divide by, and the one that
     * matches an odometer.
     */
    val totalMiles: Miles
        get() = pickupMiles + actualMiles + returnMiles + commuteMiles + offTripMiles

    /**
     * Every mile nobody paid for: to the pickups, away again, home, and all
     * the driving between jobs that was on no trip at all.
     */
    val unpaidMiles: Miles
        get() = pickupMiles + returnMiles + commuteMiles + offTripMiles

    /**
     * How many miles further the paid legs turned out to be than advertised.
     *
     * The return legs are excluded: no offer ever claimed to cover them, so
     * counting them here would overstate the platforms' understatement.
     */
    val mileageVariance: Miles get() = actualMiles - offerStatedMiles

    /**
     * The share of all driving that nobody paid for, from 0 to 1.
     *
     * Null until some return mileage has been recorded, because a zero here
     * would otherwise read as "no unpaid driving" when it really means
     * "not recorded yet".
     */
    val unpaidMileageShare: BigDecimal?
        get() {
            val unpaid = unpaidMiles
            if (unpaid.isZero) return null
            val total = totalMiles
            if (!total.isPositive) return null
            return unpaid.toBigDecimal()
                .divide(total.toBigDecimal(), 4, RoundingMode.HALF_UP)
        }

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
        get() = totalMiles.takeIf { it.isPositive }?.let { MoneyPerMile.from(netProfit, it) }

    val grossPerMile: MoneyPerMile?
        get() = totalMiles.takeIf { it.isPositive }?.let { MoneyPerMile.from(grossEarnings, it) }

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
