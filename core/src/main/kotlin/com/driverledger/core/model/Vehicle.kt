package com.driverledger.core.model

import com.driverledger.core.money.FuelEfficiency
import com.driverledger.core.money.Gallons

/** Whether a vehicle's fuel is measured in US gallons or in litres. */
enum class FuelUnit(val label: String, val shortLabel: String) {
    GALLONS("gallons", "gal"),
    LITRES("litres", "L"),
}

/**
 * A vehicle the driver works in.
 *
 * [nominalEfficiency] is the figure the driver believes the vehicle gets, used
 * only until the app has measured a real one from two fill-ups. Nothing
 * identifying the vehicle — plate, VIN, insurance number — is stored or asked
 * for, because none of it is needed to work out cost per mile.
 */
data class Vehicle(
    val id: String,
    val label: String,
    val fuelUnit: FuelUnit = FuelUnit.GALLONS,
    val nominalEfficiency: FuelEfficiency? = null,

    /**
     * How much the fuel tank holds, when the driver knows.
     *
     * This does **not** go into any cost. Fuel cost per mile is the price of a
     * gallon divided by miles per gallon, and measured mpg is miles driven
     * divided by gallons added; the size of the tank appears in neither, and
     * recording it cannot make either figure better.
     *
     * What it does is make an impossible fill-up impossible to save unnoticed.
     * A volume larger than the tank is not a fill-up, it is a typo, and a
     * mis-typed volume silently multiplies or divides the measured economy --
     * and so every profit figure that rests on it -- by a factor of ten. That
     * is the worst failure this app has, because it is wrong rather than
     * missing, and nothing about the screen would look amiss.
     *
     * Null when unknown, which is most of the time. Everything works without
     * it; the check simply does not fire.
     */
    val tankSize: Gallons? = null,

    val isDefault: Boolean = false,
    val active: Boolean = true,
) {
    init {
        require(id.isNotBlank()) { "A vehicle needs an id" }
        require(label.isNotBlank()) { "A vehicle needs a label" }
        require(label.length <= MAX_LABEL_LENGTH) {
            "A vehicle label must be $MAX_LABEL_LENGTH characters or fewer"
        }
        require(nominalEfficiency == null || nominalEfficiency.isPositive) {
            "A vehicle's stated efficiency must be greater than zero"
        }
        require(tankSize == null || tankSize.isPositive) {
            "A fuel tank has to hold more than nothing"
        }
    }

    companion object {
        const val MAX_LABEL_LENGTH: Int = 60
    }
}
