package com.driverledger.core.model

import com.driverledger.core.money.MoneyPerGallon

/**
 * The values a new entry form should open with.
 *
 * Typing is the real cost of an app like this. A driver at a red light has a
 * few seconds, and most of what a form asks for is the same as last time: the
 * same platform, the same car, the same card at the same pump price. So the
 * form opens pre-filled from the most recent record and the driver changes
 * only what differs.
 *
 * Nothing here is ever a guess at a *figure* that affects profit. Pay, tips
 * and mileage are never pre-filled, because a wrong number that looks right is
 * worse than an empty field.
 */
data class EntryDefaults(
    val serviceId: String? = null,
    val vehicleId: String? = null,
    val shiftId: String? = null,
    val fuelPaymentLabel: String? = null,
    val lastFuelPrice: MoneyPerGallon? = null,
    val lastOdometer: com.driverledger.core.money.Miles? = null,
) {
    companion object {

        /**
         * Works out sensible defaults from what is already stored.
         *
         * @param openShiftId the shift currently running, when there is one.
         */
        fun from(
            trips: List<Trip>,
            fuelPurchases: List<FuelPurchase>,
            vehicles: List<Vehicle>,
            openShiftId: String? = null,
        ): EntryDefaults {
            val latestTrip = trips
                .asSequence()
                .filter { !it.isDeleted }
                .maxByOrNull { it.offeredAt }

            val latestFuel = fuelPurchases
                .asSequence()
                .filter { !it.isDeleted }
                .maxByOrNull { it.purchasedAt }

            val defaultVehicle = vehicles.firstOrNull { it.isDefault && it.active }
                ?: vehicles.singleOrNull { it.active }

            return EntryDefaults(
                serviceId = latestTrip?.serviceId,
                vehicleId = latestTrip?.vehicleId ?: defaultVehicle?.id ?: latestFuel?.vehicleId,
                shiftId = openShiftId,
                fuelPaymentLabel = latestFuel?.cleanPaymentLabel,
                lastFuelPrice = latestFuel?.pricePerUnit,
                lastOdometer = latestFuel?.odometer,
            )
        }
    }
}
