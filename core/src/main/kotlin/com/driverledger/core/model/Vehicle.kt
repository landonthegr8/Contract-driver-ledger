package com.driverledger.core.model

import com.driverledger.core.money.FuelEfficiency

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
    }

    companion object {
        const val MAX_LABEL_LENGTH: Int = 60
    }
}
