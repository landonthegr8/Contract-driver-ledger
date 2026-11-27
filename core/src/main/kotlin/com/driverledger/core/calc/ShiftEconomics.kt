package com.driverledger.core.calc

import com.driverledger.core.model.Shift
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.sumOfMoney

/**
 * What a shift cost beyond the trips in it.
 *
 * Today that is one thing: the drive home at the end, when the driver chose to
 * count it. It is kept apart from the trip figures on purpose. A trip's
 * profit must stay a property of that trip — it is the number a driver uses to
 * judge the next offer — so a cost that belongs to the night as a whole is
 * never smeared across the individual trips.
 */
data class ShiftEconomics(
    val shiftId: String,

    /** The drive home, as recorded. Null when the driver left it out. */
    val homeMiles: Miles?,

    /** How the fuel figure for those miles was arrived at. */
    val fuelRate: FuelRate,

    /** Fuel, plus any per-mile running costs, for the drive home. */
    val costLines: List<CostLine>,

    val warnings: Set<CalculationWarning>,
) {
    /** What the drive home cost. Zero when there was none, or none counted. */
    val commuteCost: Money
        get() = costLines.map { it.amount }.sumOfMoney()

    val fuelCost: Money
        get() = costLines.firstOrNull { it.ruleId == null && it.label == TripEconomics.FUEL_LABEL }
            ?.amount ?: Money.ZERO

    val hasWarnings: Boolean get() = warnings.isNotEmpty()

    companion object {
        /** A shift with no drive home recorded costs nothing extra. */
        fun none(shiftId: String): ShiftEconomics = ShiftEconomics(
            shiftId = shiftId,
            homeMiles = null,
            fuelRate = FuelRate.UNAVAILABLE,
            costLines = emptyList(),
            warnings = emptySet(),
        )
    }
}

/** A shift and everything worked out about it that is not a trip. */
data class CalculatedShift(
    val shift: Shift,
    val economics: ShiftEconomics,
)
