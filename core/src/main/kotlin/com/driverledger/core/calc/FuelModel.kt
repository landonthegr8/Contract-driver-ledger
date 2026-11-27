package com.driverledger.core.calc

import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.FuelEfficiency
import com.driverledger.core.money.Gallons
import com.driverledger.core.money.Miles
import com.driverledger.core.money.MoneyPerGallon
import com.driverledger.core.money.MoneyPerMile
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant

/**
 * Where a trip's fuel cost per mile came from.
 *
 * This is carried through every calculation and into the export, because a
 * figure measured from two real fill-ups and a figure guessed from a number
 * the driver typed once deserve different amounts of trust, and the app should
 * never present them as if they were the same.
 */
enum class FuelCostSource {
    /** Measured from the two fill-ups that bracket the trip. Most reliable. */
    MEASURED_INTERVAL,

    /** The vehicle's own average across every measured interval. */
    ROLLING_AVERAGE,

    /** The efficiency the driver stated, at the latest known pump price. */
    STATED_EFFICIENCY,

    /** Not enough information. Fuel cost is reported as zero and flagged. */
    UNAVAILABLE,
}

/** A fuel cost per mile, and how it was arrived at. */
data class FuelRate(
    val costPerMile: MoneyPerMile,
    val source: FuelCostSource,
    val efficiency: FuelEfficiency?,
    val price: MoneyPerGallon?,
) {
    companion object {
        val UNAVAILABLE: FuelRate = FuelRate(
            costPerMile = MoneyPerMile.ZERO,
            source = FuelCostSource.UNAVAILABLE,
            efficiency = null,
            price = null,
        )
    }
}

/**
 * One tank-to-tank measurement.
 *
 * The distance is the difference between two odometer readings; the volume is
 * the fuel bought at the *end* of that distance. That is the standard
 * tank-to-tank method: the fuel that fills the tank back up is exactly the
 * fuel that was burned getting there, provided both stops filled the tank
 * right up. An interval where either stop was a part-fill is not used, because
 * its distance and its volume would not describe the same fuel.
 */
data class TankInterval(
    val fromPurchaseId: String,
    val toPurchaseId: String,
    val from: Instant,
    val to: Instant,
    val distance: Miles,
    val volume: Gallons,
    val efficiency: FuelEfficiency,
    val price: MoneyPerGallon,
    val costPerMile: MoneyPerMile,
)

/**
 * Everything known about one vehicle's fuel use, prepared once and then asked
 * for a rate at a point in time.
 *
 * The lookup order is fixed and documented in `docs/CALCULATIONS.md`:
 *
 *  1. the measured interval whose window contains the moment;
 *  2. the vehicle's rolling average efficiency, at the latest price known at
 *     or before the moment;
 *  3. the efficiency the driver stated for the vehicle, at that same price;
 *  4. nothing — reported as [FuelCostSource.UNAVAILABLE], never invented.
 */
class FuelModel internal constructor(
    val vehicleId: String,
    val intervals: List<TankInterval>,
    val rollingEfficiency: FuelEfficiency?,
    val statedEfficiency: FuelEfficiency?,
    private val pricesByTime: List<Pair<Instant, MoneyPerGallon>>,
    /** Purchases that could not be used, with the reason, for the diagnostics screen. */
    val skipped: List<SkippedPurchase>,
) {
    data class SkippedPurchase(val purchaseId: String, val reason: Reason) {
        enum class Reason {
            /** The first fill-up of a vehicle has no distance behind it. */
            NO_PRECEDING_FILL,

            /** This stop or the one before it was not a full tank. */
            PART_FILL,

            /** The odometer reading was lower than the one before it. */
            ODOMETER_WENT_BACKWARDS,

            /** The odometer did not move between two fill-ups. */
            NO_DISTANCE,
        }
    }

    /** The fuel cost per mile that applies at [moment]. */
    fun rateAt(moment: Instant): FuelRate {
        intervals.firstOrNull { !moment.isBefore(it.from) && !moment.isAfter(it.to) }
            ?.let { interval ->
                return FuelRate(
                    costPerMile = interval.costPerMile,
                    source = FuelCostSource.MEASURED_INTERVAL,
                    efficiency = interval.efficiency,
                    price = interval.price,
                )
            }

        val price = priceAt(moment) ?: return FuelRate.UNAVAILABLE

        rollingEfficiency?.let { efficiency ->
            efficiency.fuelCostPerMile(price)?.let { perMile ->
                return FuelRate(perMile, FuelCostSource.ROLLING_AVERAGE, efficiency, price)
            }
        }
        statedEfficiency?.let { efficiency ->
            efficiency.fuelCostPerMile(price)?.let { perMile ->
                return FuelRate(perMile, FuelCostSource.STATED_EFFICIENCY, efficiency, price)
            }
        }
        return FuelRate.UNAVAILABLE
    }

    /**
     * The most recent pump price at or before [moment]. When the moment is
     * earlier than every fill-up — a trip entered before the first receipt —
     * the earliest known price is used instead, because it is far closer to the
     * truth than nothing.
     */
    private fun priceAt(moment: Instant): MoneyPerGallon? {
        if (pricesByTime.isEmpty()) return null
        var chosen: MoneyPerGallon? = null
        for ((time, price) in pricesByTime) {
            if (time.isAfter(moment)) break
            chosen = price
        }
        return chosen ?: pricesByTime.first().second
    }

    companion object {

        /** An empty model, for a vehicle with no usable receipts at all. */
        fun empty(vehicle: Vehicle): FuelModel = FuelModel(
            vehicleId = vehicle.id,
            intervals = emptyList(),
            rollingEfficiency = null,
            statedEfficiency = vehicle.nominalEfficiency,
            pricesByTime = emptyList(),
            skipped = emptyList(),
        )

        /**
         * Builds the model for one vehicle from its fuel purchases.
         *
         * Deleted purchases are ignored. Purchases are ordered by time, and
         * ties are broken by odometer and then by id so that the result is the
         * same every time regardless of the order rows came out of storage.
         */
        fun build(vehicle: Vehicle, purchases: List<FuelPurchase>): FuelModel {
            val usable = purchases
                .asSequence()
                .filter { it.vehicleId == vehicle.id && !it.isDeleted }
                .sortedWith(
                    compareBy<FuelPurchase> { it.purchasedAt }
                        .thenBy { it.odometer.milliMiles }
                        .thenBy { it.id }
                )
                .toList()

            if (usable.isEmpty()) return empty(vehicle)

            val intervals = mutableListOf<TankInterval>()
            val skipped = mutableListOf<SkippedPurchase>()

            skipped.add(
                SkippedPurchase(usable.first().id, SkippedPurchase.Reason.NO_PRECEDING_FILL)
            )

            for (index in 1 until usable.size) {
                val previous = usable[index - 1]
                val current = usable[index]

                if (!previous.filledTank || !current.filledTank) {
                    skipped.add(SkippedPurchase(current.id, SkippedPurchase.Reason.PART_FILL))
                    continue
                }
                val distance = Miles.between(previous.odometer, current.odometer)
                if (distance == null) {
                    skipped.add(
                        SkippedPurchase(current.id, SkippedPurchase.Reason.ODOMETER_WENT_BACKWARDS)
                    )
                    continue
                }
                if (distance.isZero) {
                    skipped.add(SkippedPurchase(current.id, SkippedPurchase.Reason.NO_DISTANCE))
                    continue
                }
                val efficiency = FuelEfficiency.measured(distance, current.volume)
                if (efficiency == null) {
                    skipped.add(SkippedPurchase(current.id, SkippedPurchase.Reason.NO_DISTANCE))
                    continue
                }
                val costPerMile = efficiency.fuelCostPerMile(current.pricePerUnit)
                if (costPerMile == null) {
                    skipped.add(SkippedPurchase(current.id, SkippedPurchase.Reason.NO_DISTANCE))
                    continue
                }
                intervals.add(
                    TankInterval(
                        fromPurchaseId = previous.id,
                        toPurchaseId = current.id,
                        from = previous.purchasedAt,
                        to = current.purchasedAt,
                        distance = distance,
                        volume = current.volume,
                        efficiency = efficiency,
                        price = current.pricePerUnit,
                        costPerMile = costPerMile,
                    )
                )
            }

            return FuelModel(
                vehicleId = vehicle.id,
                intervals = intervals,
                rollingEfficiency = rollingEfficiency(intervals),
                statedEfficiency = vehicle.nominalEfficiency,
                pricesByTime = usable.map { it.purchasedAt to it.pricePerUnit },
                skipped = skipped,
            )
        }

        /**
         * The vehicle's overall efficiency: total distance over total fuel.
         *
         * This is deliberately *not* the average of the per-interval mpg
         * figures. Averaging mpg values over-weights short tanks and gives a
         * number the vehicle never achieved; totalling the miles and the
         * gallons gives the real figure. See `docs/CALCULATIONS.md`.
         */
        private fun rollingEfficiency(intervals: List<TankInterval>): FuelEfficiency? {
            if (intervals.isEmpty()) return null
            val totalDistance = Miles.sum(intervals.map { it.distance })
            val totalVolume = Gallons.sum(intervals.map { it.volume })
            return FuelEfficiency.measured(totalDistance, totalVolume)
        }
    }
}

/** Builds a fuel model for every vehicle in one pass. */
object FuelModels {
    fun build(
        vehicles: List<Vehicle>,
        purchases: List<FuelPurchase>,
    ): Map<String, FuelModel> {
        val byVehicle = purchases.groupBy { it.vehicleId }
        return vehicles.associate { vehicle ->
            vehicle.id to FuelModel.build(vehicle, byVehicle[vehicle.id].orEmpty())
        }
    }
}

/** Rounds a measured mpg for display without touching the stored value. */
fun FuelEfficiency.displayMpg(scale: Int = 1): BigDecimal =
    toBigDecimal().setScale(scale, RoundingMode.HALF_UP)
