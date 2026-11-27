package com.driverledger.core.calc

import com.driverledger.core.model.CostBasis
import com.driverledger.core.model.TripStatus
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerHour
import com.driverledger.core.money.MoneyPerMile
import com.driverledger.core.money.sumOfMoney
import java.time.Duration

/** Which distance a trip's costs were worked out from. */
enum class MileageSource {
    /** The distance the driver actually recorded. */
    ACTUAL,

    /** The platform's claim, used because no actual distance was recorded. */
    OFFER_STATED,

    /** No distance at all. */
    NONE,
}

/**
 * Something the app could not work out, said plainly.
 *
 * Warnings exist so that a missing figure is visible instead of being quietly
 * treated as a zero. A driver looking at a thin-looking profit needs to know
 * whether the trip was bad or whether they have not entered the mileage yet.
 */
enum class CalculationWarning(val message: String) {
    MILEAGE_MISSING("No mileage recorded, so distance costs are not included."),
    USING_OFFER_MILEAGE("Actual mileage not recorded, so the offer's figure was used."),
    FUEL_COST_UNAVAILABLE("Not enough fuel receipts yet to work out a fuel cost."),
    EARNINGS_MISSING("Pay has not been entered for this trip yet."),
    DURATION_MISSING("No start and finish time, so hourly costs are not included."),
    NO_VEHICLE("No vehicle on this trip, so fuel and vehicle costs are not included."),
}

/** One named amount making up a trip's overhead. */
data class CostLine(
    val label: String,
    val amount: Money,
    val basis: CostBasis,
    /** The rule this came from, or null for fuel, which is computed. */
    val ruleId: String? = null,
)

/**
 * Everything worked out for a single trip.
 *
 * Both net figures are kept on purpose. [netProfitBeforeStandingCharges] is
 * entirely local to the trip: the same trip always produces the same number.
 * [netProfit] additionally carries this trip's share of standing charges such
 * as insurance, and that share depends on what else happened in the same
 * period — so it moves as the week fills up. The dashboard shows both, with
 * the local one first, because a driver deciding whether to take the next
 * offer needs the figure that does not change under them.
 */
data class TripEconomics(
    val tripId: String,
    val serviceId: String,
    val status: TripStatus,

    val offeredPay: Money,
    val basePay: Money,
    val tips: Money,
    val incentives: Money,
    val grossEarnings: Money,

    /** The unpaid drive to the pickup. */
    val pickupMiles: Miles?,
    /** The paid leg: pickup to customer. */
    val earningMiles: Miles?,
    /** The unpaid drive away afterwards. */
    val returnMiles: Miles?,
    /** Both unpaid legs together. */
    val unpaidMiles: Miles?,
    /** Every mile the trip put on the car. What the costs are worked out from. */
    val billableMiles: Miles?,
    val mileageSource: MileageSource,
    val offeredMiles: Miles?,
    val mileageVariance: Miles?,
    val duration: Duration?,

    val fuelRate: FuelRate,
    val costLines: List<CostLine>,
    val standingChargeLines: List<CostLine>,
    val warnings: Set<CalculationWarning>,
) {
    /** The fuel part of the overhead. */
    val fuelCost: Money
        get() = costLines.firstOrNull { it.ruleId == null && it.label == FUEL_LABEL }?.amount
            ?: Money.ZERO

    /** Costs that belong to this trip alone: fuel, per-mile, per-hour, per-trip. */
    val directCosts: Money
        get() = costLines.map { it.amount }.sumOfMoney()

    /** This trip's share of standing charges for its period. */
    val standingCharges: Money
        get() = standingChargeLines.map { it.amount }.sumOfMoney()

    /** Everything it cost to do this trip. */
    val totalOverhead: Money
        get() = directCosts + standingCharges

    /** Gross earnings less this trip's own costs. Never moves. */
    val netProfitBeforeStandingCharges: Money
        get() = grossEarnings - directCosts

    /** Gross earnings less every cost, standing charges included. */
    val netProfit: Money
        get() = grossEarnings - totalOverhead

    /** How much of the gross is left as profit, or null when nothing was earned. */
    val netMargin: java.math.BigDecimal?
        get() = netProfit.ratioTo(grossEarnings, scale = 4)

    /**
     * Profit for every mile driven, or null with no mileage.
     *
     * Divided by **every** mile, the unpaid return leg included, because those
     * miles cost the same to drive as the paid ones.
     */
    val netPerMile: MoneyPerMile?
        get() = billableMiles?.let { MoneyPerMile.from(netProfit, it) }

    /**
     * What share of this trip's driving was unpaid.
     *
     * Null when either leg is unknown. A high figure means a lot of the fuel
     * went on miles nobody paid for.
     */
    val unpaidMileageShare: java.math.BigDecimal?
        get() {
            val unpaid = unpaidMiles ?: return null
            val total = billableMiles ?: return null
            if (!total.isPositive) return null
            return unpaid.toBigDecimal()
                .divide(total.toBigDecimal(), 4, java.math.RoundingMode.HALF_UP)
        }

    /** Profit for every hour worked, or null with no times recorded. */
    val netPerHour: MoneyPerHour?
        get() = duration?.let { MoneyPerHour.from(netProfit, it) }

    /**
     * How much the offer's pay differed from what was really received.
     * Positive means the trip paid better than advertised, usually a tip.
     */
    val payVersusOffer: Money
        get() = grossEarnings - offeredPay

    val hasWarnings: Boolean get() = warnings.isNotEmpty()

    companion object {
        const val FUEL_LABEL: String = "Fuel"
    }
}
