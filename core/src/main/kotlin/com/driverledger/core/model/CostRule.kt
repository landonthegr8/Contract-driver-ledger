package com.driverledger.core.model

import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerHour
import com.driverledger.core.money.MoneyPerMile
import java.time.LocalDate

/** What a cost is charged against. */
enum class CostBasis {
    /** Charged for every mile driven: tyres, maintenance, depreciation. */
    PER_MILE,

    /** Charged for every hour worked. */
    PER_HOUR,

    /** Charged once for every trip: bags, a hot pouch, a parking habit. */
    PER_TRIP,

    /** A standing charge for a whole period: insurance, a phone plan. */
    FIXED_PER_PERIOD,
}

/** The length of a standing charge. */
enum class CostPeriod { DAY, WEEK, MONTH, YEAR }

/**
 * How a standing charge is shared out across the trips in its period.
 *
 * There is no single right answer, so the driver chooses. By miles is the
 * default because most standing costs of running a car track distance more
 * closely than they track time or order count.
 */
enum class FixedCostAllocation {
    BY_MILES,
    BY_TIME,
    BY_TRIP_COUNT,
}

/**
 * One configurable operating cost.
 *
 * Rules carry dates so that history stays true. When insurance goes up in
 * March, the driver ends the old rule in February and starts a new one — and
 * January's profit does not silently change. A rule with no dates applies to
 * everything.
 *
 * Exactly one amount field matches the basis; the constructor refuses any
 * other combination rather than quietly ignoring a value the driver typed.
 */
data class CostRule(
    val id: String,
    val label: String,
    val basis: CostBasis,

    val perMile: MoneyPerMile? = null,
    val perHour: MoneyPerHour? = null,
    val perTrip: Money? = null,
    val fixedAmount: Money? = null,
    val period: CostPeriod? = null,
    val allocation: FixedCostAllocation = FixedCostAllocation.BY_MILES,

    /** Null means "since the beginning". */
    val effectiveFrom: LocalDate? = null,

    /** Null means "still in force". Inclusive. */
    val effectiveTo: LocalDate? = null,

    /** Null means every vehicle. */
    val vehicleId: String? = null,

    val active: Boolean = true,
) {
    init {
        require(id.isNotBlank()) { "A cost rule needs an id" }
        require(label.isNotBlank()) { "A cost rule needs a label" }
        require(label.length <= MAX_LABEL_LENGTH) {
            "A cost rule label must be $MAX_LABEL_LENGTH characters or fewer"
        }
        when (basis) {
            CostBasis.PER_MILE -> {
                requireNotNull(perMile) { "A per-mile cost needs a rate per mile" }
                require(perHour == null && perTrip == null && fixedAmount == null) {
                    "A per-mile cost must carry only a per-mile rate"
                }
            }
            CostBasis.PER_HOUR -> {
                requireNotNull(perHour) { "A per-hour cost needs a rate per hour" }
                require(perMile == null && perTrip == null && fixedAmount == null) {
                    "A per-hour cost must carry only a per-hour rate"
                }
            }
            CostBasis.PER_TRIP -> {
                requireNotNull(perTrip) { "A per-trip cost needs an amount" }
                require(perTrip.cents >= 0L) { "A per-trip cost cannot be negative" }
                require(perMile == null && perHour == null && fixedAmount == null) {
                    "A per-trip cost must carry only a per-trip amount"
                }
            }
            CostBasis.FIXED_PER_PERIOD -> {
                requireNotNull(fixedAmount) { "A standing charge needs an amount" }
                require(fixedAmount.cents >= 0L) { "A standing charge cannot be negative" }
                requireNotNull(period) { "A standing charge needs a period" }
                require(perMile == null && perHour == null && perTrip == null) {
                    "A standing charge must carry only its amount and period"
                }
            }
        }
        if (effectiveFrom != null && effectiveTo != null) {
            require(!effectiveTo.isBefore(effectiveFrom)) {
                "A cost rule cannot end before it starts"
            }
        }
    }

    /** Whether this rule is in force on [date] for [vehicle]. */
    fun appliesOn(date: LocalDate, vehicle: String?): Boolean {
        if (!active) return false
        if (vehicleId != null && vehicleId != vehicle) return false
        if (effectiveFrom != null && date.isBefore(effectiveFrom)) return false
        if (effectiveTo != null && date.isAfter(effectiveTo)) return false
        return true
    }

    companion object {
        const val MAX_LABEL_LENGTH: Int = 60

        fun perMile(id: String, label: String, rate: MoneyPerMile): CostRule =
            CostRule(id = id, label = label, basis = CostBasis.PER_MILE, perMile = rate)

        fun perHour(id: String, label: String, rate: MoneyPerHour): CostRule =
            CostRule(id = id, label = label, basis = CostBasis.PER_HOUR, perHour = rate)

        fun perTrip(id: String, label: String, amount: Money): CostRule =
            CostRule(id = id, label = label, basis = CostBasis.PER_TRIP, perTrip = amount)

        fun standing(
            id: String,
            label: String,
            amount: Money,
            period: CostPeriod,
            allocation: FixedCostAllocation = FixedCostAllocation.BY_MILES,
        ): CostRule = CostRule(
            id = id,
            label = label,
            basis = CostBasis.FIXED_PER_PERIOD,
            fixedAmount = amount,
            period = period,
            allocation = allocation,
        )
    }
}
