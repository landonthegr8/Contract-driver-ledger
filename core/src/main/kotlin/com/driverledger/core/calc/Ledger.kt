package com.driverledger.core.calc

import com.driverledger.core.model.CostRule
import com.driverledger.core.model.DeliveryService
import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.Shift
import com.driverledger.core.model.Trip
import com.driverledger.core.model.Vehicle
import java.time.Instant
import java.time.ZoneId

/**
 * A complete, calculated picture of the driver's records.
 *
 * This is the single thing the app's screens and the spreadsheet export both
 * read, which is what guarantees that the number on the dashboard and the
 * number in the exported workbook can never disagree: there is only one
 * calculation, performed once.
 *
 * Building a ledger does no input and output of any kind. It is handed plain
 * lists and returns plain values, so it can be built on a background thread,
 * in a test, or in a command-line tool without change.
 */
class Ledger(
    val trips: List<CalculatedTrip>,
    val shifts: List<CalculatedShift>,
    val services: List<DeliveryService>,
    val vehicles: List<Vehicle>,
    val fuelPurchases: List<FuelPurchase>,
    val costRules: List<CostRule>,
    val fuelModels: Map<String, FuelModel>,
    val zone: ZoneId,
) {

    /** Totals across everything. */
    fun overall(): Summary = Aggregator.overall(trips, shifts)

    /** Totals grouped by [granularity], newest first. */
    fun byPeriod(granularity: PeriodGranularity): List<Summary> =
        Aggregator.byPeriod(trips, granularity, zone, shifts)

    /** Totals for every recorded shift, newest first. */
    fun shiftSummaries(now: Instant? = null): List<Pair<Shift, Summary>> =
        shifts
            .filter { !it.shift.isDeleted }
            .sortedByDescending { it.shift.startedAt }
            .map { calculated ->
                calculated.shift to Aggregator.forShift(
                    shift = calculated.shift,
                    trips = trips,
                    shiftEconomics = calculated.economics,
                    upTo = now,
                )
            }

    /** The bare shift records, for screens that only need the list. */
    val shiftRecords: List<Shift> get() = shifts.map { it.shift }

    fun economicsForShift(shiftId: String): ShiftEconomics? =
        shifts.firstOrNull { it.shift.id == shiftId }?.economics

    /** Totals for each platform, keyed by service id. */
    fun byService(): Map<String, Summary> = Aggregator.byService(trips)

    /** The service name for an id, or the id itself when the service is gone. */
    fun serviceName(serviceId: String): String =
        services.firstOrNull { it.id == serviceId }?.name ?: serviceId

    /** The vehicle label for an id, or null. */
    fun vehicleLabel(vehicleId: String?): String? =
        vehicleId?.let { id -> vehicles.firstOrNull { it.id == id }?.label }

    fun economicsFor(tripId: String): TripEconomics? =
        trips.firstOrNull { it.trip.id == tripId }?.economics

    companion object {

        /**
         * Builds the ledger from stored records.
         *
         * Deleted records are dropped here, once, rather than being filtered
         * again in every screen. [includeDeleted] exists for the undo preview.
         */
        fun build(
            trips: List<Trip>,
            shifts: List<Shift> = emptyList(),
            services: List<DeliveryService> = emptyList(),
            vehicles: List<Vehicle> = emptyList(),
            fuelPurchases: List<FuelPurchase> = emptyList(),
            costRules: List<CostRule> = emptyList(),
            zone: ZoneId = ZoneId.systemDefault(),
            includeDeleted: Boolean = false,
        ): Ledger {
            // Fuel models are built for every vehicle, retired ones included,
            // because old trips still point at the car they were driven in.
            val fuelModels = FuelModels.build(vehicles, fuelPurchases)
            val defaultVehicleId = vehicles.firstOrNull { it.isDefault }?.id
                ?: vehicles.singleOrNull()?.id

            val calculator = ProfitCalculator(
                rules = costRules,
                fuelModels = fuelModels,
                zone = zone,
                defaultVehicleId = defaultVehicleId,
            )
            val considered = trips.filter { includeDeleted || !it.isDeleted }
            val economics = calculator.compute(considered, includeDeleted = includeDeleted)
            val byId = economics.associateBy { it.tripId }

            // Shifts carry one cost of their own: the drive home, when the
            // driver chose to count it.
            val consideredShifts = shifts.filter { includeDeleted || !it.isDeleted }
            val shiftEconomics = calculator.computeShifts(consideredShifts)
            val calculatedShifts = consideredShifts
                .zip(shiftEconomics) { shift, figures -> CalculatedShift(shift, figures) }
                .sortedByDescending { it.shift.startedAt }

            val calculated = considered
                .mapNotNull { trip -> byId[trip.id]?.let { CalculatedTrip(trip, it) } }
                .sortedWith(compareByDescending<CalculatedTrip> { it.costingMoment }.thenBy { it.trip.id })

            return Ledger(
                trips = calculated,
                shifts = calculatedShifts,
                services = services,
                vehicles = vehicles,
                fuelPurchases = fuelPurchases.filter { includeDeleted || !it.isDeleted },
                costRules = costRules,
                fuelModels = fuelModels,
                zone = zone,
            )
        }
    }
}
