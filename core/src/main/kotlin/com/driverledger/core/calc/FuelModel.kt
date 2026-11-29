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

            /**
             * More fuel went in than the tank holds, so one of the numbers is
             * wrong. Only possible when the driver recorded the tank's size.
             */
            VOLUME_EXCEEDS_TANK,

            /**
             * The economy this interval implies is not a figure any car gets,
             * so the volume or the odometer was mis-typed.
             *
             * This is the one that matters most, because the alternative is
             * not a missing figure but a confidently wrong one: a volume typed
             * with the decimal point in the wrong place multiplies the measured
             * economy by ten and divides the fuel cost of every trip by ten,
             * and nothing on the screen would look amiss.
             */
            IMPLAUSIBLE_ECONOMY,
        }

        /** What to tell the driver, in words they can act on. */
        val message: String
            get() = when (reason) {
                Reason.NO_PRECEDING_FILL ->
                    "No mileage from this one: it is the first fill-up for this vehicle, " +
                        "so there is no distance behind it yet. The next one will measure."
                Reason.PART_FILL ->
                    "No mileage from this one: measuring needs a full tank at both ends."
                Reason.ODOMETER_WENT_BACKWARDS ->
                    "No mileage from this one: the odometer reading is lower than the " +
                        "one before it. Check the reading."
                Reason.NO_DISTANCE ->
                    "No mileage from this one: the odometer did not move since the last " +
                        "fill-up."
                Reason.VOLUME_EXCEEDS_TANK ->
                    "More fuel than the tank holds. Check the quantity on the receipt " +
                        "against the pump."
                Reason.IMPLAUSIBLE_ECONOMY ->
                    "Not counted: this works out to an economy no car gets, so the " +
                        "quantity or the odometer is probably mis-typed. Check them and " +
                        "this will start counting."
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
                // More fuel than the tank holds is not a fill-up, it is a
                // typo, and the figure it would produce is wrong rather than
                // missing. Only checkable when the tank's size is known.
                val tank = vehicle.tankSize
                if (tank != null && current.volume > tank) {
                    skipped.add(
                        SkippedPurchase(current.id, SkippedPurchase.Reason.VOLUME_EXCEEDS_TANK)
                    )
                    continue
                }
                val efficiency = FuelEfficiency.measured(distance, current.volume)
                if (efficiency == null) {
                    skipped.add(SkippedPurchase(current.id, SkippedPurchase.Reason.NO_DISTANCE))
                    continue
                }
                if (!isPlausible(efficiency)) {
                    skipped.add(
                        SkippedPurchase(current.id, SkippedPurchase.Reason.IMPLAUSIBLE_ECONOMY)
                    )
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
        /**
         * The range outside which a measured economy is certainly a typo.
         *
         * Deliberately wide. The job is to catch an error of a factor of ten --
         * a decimal point in the wrong place, the commonest way a fill-up is
         * mis-typed -- and nothing else. A thirty-mile-a-gallon car mis-typed
         * by ten reads as 3 or as 300, and both are caught. A heavily loaded
         * truck crawling in traffic can genuinely manage 8, and no judgement is
         * passed on it.
         *
         * Narrowing these would start throwing away real fill-ups from real
         * cars, which is a worse fault than letting an unusual one through.
         */
        private val LEAST_PLAUSIBLE_MPG: FuelEfficiency =
            FuelEfficiency.ofMilliMpg(4_000L)
        private val MOST_PLAUSIBLE_MPG: FuelEfficiency =
            FuelEfficiency.ofMilliMpg(120_000L)

        private fun isPlausible(efficiency: FuelEfficiency): Boolean =
            efficiency >= LEAST_PLAUSIBLE_MPG && efficiency <= MOST_PLAUSIBLE_MPG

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
