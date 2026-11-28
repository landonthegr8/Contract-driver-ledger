package com.driverledger.data

import com.driverledger.core.calc.Ledger
import com.driverledger.core.model.CostRule
import com.driverledger.core.model.DeliveryService
import com.driverledger.core.model.EntryDefaults
import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.Ids
import com.driverledger.core.model.Shift
import com.driverledger.core.model.Trip
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.Miles
import com.driverledger.core.store.LedgerSnapshot
import com.driverledger.core.store.LoadOutcome
import com.driverledger.core.store.StorageFailure
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId

/**
 * What came of a write.
 *
 * Every write returns one of these rather than throwing, because a failed save
 * has to be shown to the driver on the screen they are standing on, in words,
 * and an [undo] has to be offered where one makes sense.
 */
sealed interface WriteOutcome {
    /** Saved. [undo] puts things back, where that is possible. */
    data class Saved(val message: String, val undo: (suspend () -> Unit)? = null) : WriteOutcome

    /** Refused before anything was written, because the input was not valid. */
    data class Refused(val message: String) : WriteOutcome

    /** The write was attempted and storage failed. Nothing was changed. */
    data class Failed(val message: String, val cause: Throwable?) : WriteOutcome
}

/**
 * The one way the app reaches its records.
 *
 * Reads come out as a [Flow] of a finished [Ledger], so a screen never sees
 * raw rows and never does arithmetic of its own. Writes are single calls that
 * validate, save and report.
 */
class LedgerRepository(
    private val database: DriverLedgerDatabase,
    private val zone: () -> ZoneId = { ZoneId.systemDefault() },
    private val clock: () -> Instant = { Instant.now() },
    private val newId: () -> String = { Ids.newId() },
) {

    // ---- reading ------------------------------------------------------------

    /** The records, as stored. Grouped because `combine` takes at most five flows. */
    private data class RecordRows(
        val trips: List<TripEntity>,
        val fuel: List<FuelPurchaseEntity>,
        val shifts: List<ShiftEntity>,
    )

    private data class ConfigRows(
        val services: List<ServiceEntity>,
        val vehicles: List<VehicleEntity>,
        val rules: List<CostRuleEntity>,
    )

    /**
     * The whole calculated picture, recalculated whenever anything changes.
     *
     * A read that fails arrives as [LoadOutcome.Failed] rather than as an
     * exception thrown into a composable, and never as an empty ledger: an
     * empty dashboard reads as "you earned nothing", which is a far worse lie
     * than an error message.
     */
    fun observeLedger(): Flow<LoadOutcome> {
        val records = combine(
            database.trips().observeAll(),
            database.fuelPurchases().observeAll(),
            database.shifts().observeAll(),
        ) { trips, fuel, shifts -> RecordRows(trips, fuel, shifts) }

        val configuration = combine(
            database.services().observeAll(),
            database.vehicles().observeAll(),
            database.costRules().observeAll(),
        ) { services, vehicles, rules -> ConfigRows(services, vehicles, rules) }

        return combine(records, configuration) { rows, config ->
            try {
                LoadOutcome.Loaded(
                    Ledger.build(
                        trips = rows.trips.map { it.toModel() },
                        shifts = rows.shifts.map { it.toModel() },
                        services = config.services.map { it.toModel() },
                        vehicles = config.vehicles.map { it.toModel() },
                        fuelPurchases = rows.fuel.map { it.toModel() },
                        costRules = config.rules.map { it.toModel() },
                        zone = zone(),
                    )
                )
            } catch (failure: StorageFailure) {
                LoadOutcome.Failed(
                    failure.message?.takeIf { it.isNotBlank() }
                        ?: "Your records could not be read.",
                    failure,
                )
            } catch (problem: RuntimeException) {
                LoadOutcome.Failed(
                    "Some of your records could not be read. Nothing has been changed. " +
                        "Details: " + (problem.message?.takeIf { it.isNotBlank() }
                        ?: problem::class.simpleName ?: "unknown error"),
                    problem,
                )
            }
        }
    }

    fun observeOpenShift(): Flow<Shift?> =
        database.shifts().observeOpen().map { it?.toModel() }

    /** Everything, read once. Used by the export, which needs a fixed picture. */
    suspend fun snapshot(): LedgerSnapshot = try {
        LedgerSnapshot(
            trips = database.trips().all().map { it.toModel() },
            shifts = database.shifts().all().map { it.toModel() },
            services = database.services().all().map { it.toModel() },
            vehicles = database.vehicles().all().map { it.toModel() },
            fuelPurchases = database.fuelPurchases().all().map { it.toModel() },
            costRules = database.costRules().all().map { it.toModel() },
        )
    } catch (failure: StorageFailure) {
        throw failure
    } catch (problem: RuntimeException) {
        throw StorageFailure("Your records could not be read: ${problem.message}", problem)
    }

    suspend fun ledgerForExport(): Ledger = snapshot().let { snapshot ->
        Ledger.build(
            trips = snapshot.trips,
            shifts = snapshot.shifts,
            services = snapshot.services,
            vehicles = snapshot.vehicles,
            fuelPurchases = snapshot.fuelPurchases,
            costRules = snapshot.costRules,
            zone = zone(),
        )
    }

    /** What a new entry form should open with. */
    suspend fun entryDefaults(): EntryDefaults = EntryDefaults.from(
        trips = database.trips().all().map { it.toModel() },
        fuelPurchases = database.fuelPurchases().all().map { it.toModel() },
        vehicles = database.vehicles().all().map { it.toModel() },
        openShiftId = database.shifts().openShift()?.id,
    )

    suspend fun trip(id: String): Trip? = database.trips().byId(id)?.toModel()

    suspend fun fuelPurchase(id: String): FuelPurchase? =
        database.fuelPurchases().byId(id)?.toModel()

    suspend fun services(): List<DeliveryService> =
        database.services().all().map { it.toModel() }

    suspend fun vehicles(): List<Vehicle> = database.vehicles().all().map { it.toModel() }

    suspend fun costRules(): List<CostRule> = database.costRules().all().map { it.toModel() }

    // ---- writing ------------------------------------------------------------

    suspend fun saveTrip(trip: Trip): WriteOutcome = write("trip") {
        database.trips().upsert(trip.copy(updatedAt = clock()).toEntity())
        WriteOutcome.Saved("Trip saved.")
    }

    suspend fun saveTrips(trips: List<Trip>): WriteOutcome = write("trips") {
        val stamped = trips.map { it.copy(updatedAt = clock()).toEntity() }
        database.trips().upsertAll(stamped)
        WriteOutcome.Saved(
            if (trips.size == 1) "1 trip saved." else "${trips.size} trips saved."
        )
    }

    /**
     * Marks a trip deleted and offers to put it back.
     *
     * The row stays, so undo is exact: the same record, the same id, the same
     * place in every total. [purgeTrip] is the second step, reached only from
     * a separate confirmation.
     */
    suspend fun deleteTrip(id: String): WriteOutcome = write("trip") {
        val existing = database.trips().byId(id)
            ?: return@write WriteOutcome.Refused("That trip is no longer there.")
        val stamp = clock()
        database.trips().markDeleted(id, stamp.toEpochMilli())
        WriteOutcome.Saved(
            message = "Trip deleted.",
            undo = {
                database.trips().restore(existing.id, clock().toEpochMilli())
            },
        )
    }

    suspend fun purgeTrip(id: String): WriteOutcome = write("trip") {
        database.trips().purge(id)
        WriteOutcome.Saved("Trip removed for good.")
    }

    suspend fun saveFuelPurchase(purchase: FuelPurchase): WriteOutcome = write("fuel purchase") {
        database.fuelPurchases().upsert(purchase.copy(updatedAt = clock()).toEntity())
        WriteOutcome.Saved("Fuel purchase saved.")
    }

    suspend fun deleteFuelPurchase(id: String): WriteOutcome = write("fuel purchase") {
        val existing = database.fuelPurchases().byId(id)
            ?: return@write WriteOutcome.Refused("That fuel purchase is no longer there.")
        database.fuelPurchases().markDeleted(id, clock().toEpochMilli())
        WriteOutcome.Saved(
            message = "Fuel purchase deleted. Fuel costs have been worked out again.",
            undo = { database.fuelPurchases().restore(existing.id, clock().toEpochMilli()) },
        )
    }

    suspend fun purgeFuelPurchase(id: String): WriteOutcome = write("fuel purchase") {
        database.fuelPurchases().purge(id)
        WriteOutcome.Saved("Fuel purchase removed for good.")
    }

    /** Starts a shift, closing any that was left running. */
    suspend fun startShift(label: String?, vehicleId: String?): WriteOutcome = write("shift") {
        val now = clock()
        database.shifts().openShift()?.let { stale ->
            database.shifts().close(stale.id, now.toEpochMilli())
        }
        val shift = Shift(
            id = newId(),
            startedAt = now,
            label = label?.takeIf { it.isNotBlank() },
            vehicleId = vehicleId,
        )
        database.shifts().upsert(shift.toEntity())
        WriteOutcome.Saved("Shift started.")
    }

    /**
     * Ends the running shift, optionally recording the drive home.
     *
     * [homeMiles] of null means the driver chose not to count the run home —
     * they were not going straight back, or they do not treat commuting as
     * business mileage. Null is stored as null, never as zero, so the
     * difference between "none" and "not counted" survives into the export.
     */
    suspend fun endOpenShift(homeMiles: Miles? = null): WriteOutcome = write("shift") {
        val open = database.shifts().openShift()
            ?: return@write WriteOutcome.Refused("No shift is running.")
        val now = clock()
        val ended = open.toModel().copy(
            endedAt = now,
            homeMiles = homeMiles,
            updatedAt = now,
        )
        database.shifts().upsert(ended.toEntity())
        WriteOutcome.Saved(
            if (homeMiles != null) {
                "Shift ended, with ${homeMiles.toBigDecimal().stripTrailingZeros().toPlainString()} " +
                    "miles home counted."
            } else {
                "Shift ended."
            }
        )
    }

    /** Changes the recorded drive home for a shift after the fact. */
    suspend fun setShiftHomeMiles(shiftId: String, homeMiles: Miles?): WriteOutcome =
        write("shift") {
            val existing = database.shifts().all().firstOrNull { it.id == shiftId }
                ?: return@write WriteOutcome.Refused("That shift is no longer there.")
            val now = clock()
            database.shifts().upsert(
                existing.toModel().copy(homeMiles = homeMiles, updatedAt = now).toEntity()
            )
            WriteOutcome.Saved(
                if (homeMiles == null) "Drive home no longer counted." else "Drive home saved."
            )
        }

    suspend fun saveShift(shift: Shift): WriteOutcome = write("shift") {
        database.shifts().upsert(shift.copy(updatedAt = clock()).toEntity())
        WriteOutcome.Saved("Shift saved.")
    }

    suspend fun deleteShift(id: String): WriteOutcome = write("shift") {
        database.shifts().markDeleted(id, clock().toEpochMilli())
        WriteOutcome.Saved("Shift deleted.")
    }

    suspend fun saveService(service: DeliveryService): WriteOutcome = write("service") {
        database.services().upsert(service.toEntity())
        WriteOutcome.Saved("Service saved.")
    }

    /**
     * Names service ids for an import, without suspending and without writing.
     *
     * The CSV importer in :core is a plain synchronous parse on purpose: it
     * touches no database, so its result depends only on its input and can be
     * checked by a test with no Android around it. That is why it takes a
     * `(String) -> String` for naming services, and why it cannot call
     * [serviceIdFor], which suspends because it may insert a row.
     *
     * So the names are resolved against a snapshot taken before the parse. A
     * name the driver already uses resolves to its existing id. A name that is
     * new gets an id minted here and is handed back by [newServices], for the
     * caller to save only if the driver goes ahead.
     *
     * That also fixes a smaller problem. Reading a file used to create service
     * rows during the preview, before the driver had agreed to anything, so
     * cancelling still left new services behind. Nothing is written now until
     * the import is confirmed.
     *
     * Matching ignores case and surrounding spaces, which is what the
     * `COLLATE NOCASE` lookup in [serviceIdFor] does.
     */
    class ServiceNaming internal constructor(
        existing: Map<String, String>,
        private val newId: () -> String,
    ) {
        private val known: MutableMap<String, String> = existing.toMutableMap()
        private val minted: MutableMap<String, DeliveryService> = LinkedHashMap()

        /** The names that were not already in use, in the order they appeared. */
        val newServices: List<DeliveryService> get() = minted.values.toList()

        fun idFor(name: String): String {
            val trimmed = name.trim()
            val key = trimmed.lowercase()
            known[key]?.let { return it }
            return minted.getOrPut(key) { DeliveryService(id = newId(), name = trimmed) }.id
        }
    }

    /** Takes the snapshot [ServiceNaming] needs. */
    suspend fun serviceNaming(): ServiceNaming = ServiceNaming(
        existing = services().associate { it.name.trim().lowercase() to it.id },
        newId = newId,
    )

    /**
     * Saves an import in one step: first the service names the file
     * introduced, then the trips that point at them.
     *
     * The order matters. A trip naming a service that was never written would
     * be a record pointing at nothing, so the services go first, and both
     * happen under the same error handling: if either fails, the message says
     * so and says that nothing has been changed.
     */
    suspend fun saveImport(
        newServices: List<DeliveryService>,
        trips: List<Trip>,
    ): WriteOutcome = write("import") {
        newServices.forEach { database.services().upsert(it.toEntity(sortOrder = 100)) }
        val stamped = trips.map { it.copy(updatedAt = clock()).toEntity() }
        database.trips().upsertAll(stamped)
        WriteOutcome.Saved(
            if (trips.size == 1) "1 trip saved." else "${trips.size} trips saved."
        )
    }

    /** Finds a service by name, adding it if the driver has not used it before. */
    suspend fun serviceIdFor(name: String): String {
        val trimmed = name.trim()
        database.services().byName(trimmed)?.let { return it.id }
        val created = DeliveryService(id = newId(), name = trimmed)
        database.services().upsert(created.toEntity(sortOrder = 100))
        return created.id
    }

    suspend fun saveVehicle(vehicle: Vehicle): WriteOutcome = write("vehicle") {
        if (vehicle.isDefault) database.vehicles().clearDefault()
        database.vehicles().upsert(vehicle.toEntity())
        WriteOutcome.Saved("Vehicle saved.")
    }

    suspend fun saveCostRule(rule: CostRule): WriteOutcome = write("operating cost") {
        database.costRules().upsert(rule.toEntity())
        WriteOutcome.Saved("Operating cost saved.")
    }

    suspend fun deleteCostRule(id: String): WriteOutcome = write("operating cost") {
        database.costRules().purge(id)
        WriteOutcome.Saved("Operating cost removed.")
    }

    /** Wipes every record. Reached only from a typed confirmation in settings. */
    suspend fun deleteAllRecords(): WriteOutcome = write("records") {
        database.trips().deleteEverything()
        database.fuelPurchases().deleteEverything()
        database.shifts().deleteEverything()
        WriteOutcome.Saved("Every trip, fuel purchase and shift has been deleted.")
    }

    /**
     * Runs a write, turning anything it throws into a [WriteOutcome].
     *
     * Validation problems come back as [WriteOutcome.Refused] with the message
     * the model wrote — which is why those messages are written for a driver to
     * read, not for a log file.
     */
    private suspend inline fun write(
        kind: String,
        block: () -> WriteOutcome,
    ): WriteOutcome = try {
        block()
    } catch (invalid: IllegalArgumentException) {
        WriteOutcome.Refused(invalid.message ?: "That $kind could not be saved.")
    } catch (failure: StorageFailure) {
        WriteOutcome.Failed(
            failure.message ?: "The $kind could not be saved. Nothing has been changed.",
            failure,
        )
    } catch (problem: RuntimeException) {
        WriteOutcome.Failed(
            "The $kind could not be saved. Nothing has been changed. " +
                "Details: ${problem.message ?: problem::class.simpleName}",
            problem,
        )
    }
}
