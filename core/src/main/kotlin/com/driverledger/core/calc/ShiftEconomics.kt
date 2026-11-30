package com.driverledger.core.calc

import com.driverledger.core.model.Shift
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.sumOfMoney

/**
 * What a shift cost beyond the trips in it.
 *
 * Two things, deliberately kept apart from each other as well as from the
 * trips:
 *
 *  - the drive home at the end, when the driver chose to count it, and
 *  - the miles driven while logged on that no trip accounted for.
 *
 * The first is a judgement the driver makes; the second is not, and mixing
 * them would hide a figure nobody has to decide about inside one they do.
 *
 * Both are kept out of the trip figures on purpose. A trip's profit must stay
 * a property of that trip — it is the number a driver uses to judge the next
 * offer — so a cost that belongs to the night as a whole is never smeared
 * across the individual trips.
 */
data class ShiftEconomics(
    val shiftId: String,

    /** The drive home, as recorded. Null when the driver left it out. */
    val homeMiles: Miles?,

    /** Miles driven while logged on that no trip accounted for. */
    val unassignedMiles: Miles?,

    /** How the fuel figure for those miles was arrived at. */
    val fuelRate: FuelRate,

    /** Fuel, plus any per-mile running costs, for the drive home. */
    val homeCostLines: List<CostLine>,

    /** The same, for the off-trip driving. */
    val unassignedCostLines: List<CostLine>,

    val warnings: Set<CalculationWarning>,
) {
    /** Everything this shift cost beyond its trips, itemised. */
    val costLines: List<CostLine> get() = homeCostLines + unassignedCostLines

    /** What the drive home cost. Zero when there was none, or none counted. */
    val commuteCost: Money
        get() = homeCostLines.map { it.amount }.sumOfMoney()

    /** What the driving that belonged to no trip cost. */
    val offTripCost: Money
        get() = unassignedCostLines.map { it.amount }.sumOfMoney()

    /** Both together: everything the shift cost that was not a trip. */
    val totalCost: Money get() = commuteCost + offTripCost

    val fuelCost: Money
        get() = costLines
            .filter { it.ruleId == null && it.label == TripEconomics.FUEL_LABEL }
            .map { it.amount }
            .sumOfMoney()

    val hasWarnings: Boolean get() = warnings.isNotEmpty()

    companion object {
        /** A shift with nothing recorded beyond its trips costs nothing extra. */
        fun none(shiftId: String): ShiftEconomics = ShiftEconomics(
            shiftId = shiftId,
            homeMiles = null,
            unassignedMiles = null,
            fuelRate = FuelRate.UNAVAILABLE,
            homeCostLines = emptyList(),
            unassignedCostLines = emptyList(),
            warnings = emptySet(),
        )
    }
}

/** A shift and everything worked out about it that is not a trip. */
data class CalculatedShift(
    val shift: Shift,
    val economics: ShiftEconomics,
)
