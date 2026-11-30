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
import com.driverledger.core.track.DriveLeg
import com.driverledger.core.track.DriveMeasurement
import com.driverledger.core.track.MeasurementCheck
import com.driverledger.core.track.ShiftRecording
import androidx.room.withTransaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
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
    /**
     * Saved. [undo] puts things back, where that is possible.
     *
     * The undo returns its own [WriteOutcome], because putting a record back
     * can fail too -- the database can be full, or the row can have been
     * purged in between -- and a driver who taps Undo and is told nothing has
     * to assume it worked. It did not used to return anything, and anything it
     * threw was raised inside the snackbar's coroutine, which crashes the app.
     */
    data class Saved(
        val message: String,
        val undo: (suspend () -> WriteOutcome)? = null,
    ) : WriteOutcome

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
            } catch (cancelled: CancellationException) {
                // Not a failure. CancellationException is an
                // IllegalStateException and therefore a RuntimeException, so
                // the catch below would otherwise swallow it and break
                // structured concurrency.
                throw cancelled
            } catch (problem: RuntimeException) {
                LoadOutcome.Failed(
                    "Some of your records could not be read. Nothing has been changed. " +
                        "Details: " + (problem.message?.takeIf { it.isNotBlank() }
                        ?: problem::class.simpleName ?: "unknown error"),
                    problem,
                )
            }
        }.catch { problem ->
            // The try above only covers turning rows into a ledger. If a query
            // itself fails, the exception arrives from upstream and would be
            // thrown into the composable collecting it, which crashes the app.
            if (problem is CancellationException) throw problem
            emit(
                LoadOutcome.Failed(
                    "Your records could not be read. Nothing has been changed. " +
                        "Details: " + (problem.message?.takeIf { it.isNotBlank() }
                        ?: problem::class.simpleName ?: "unknown error"),
                    problem,
                )
            )
        }
    }

    /**
     * The id of the shift running right now, read rather than observed.
     *
     * Observing would be a race straight after starting one: the flow may not
     * have caught up, and the caller would get the shift that just ended.
     */
    suspend fun openShiftId(): String? = database.shifts().openShift()?.id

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
    } catch (cancelled: CancellationException) {
        throw cancelled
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
                write("trip") {
                    if (database.trips().byId(existing.id) == null) {
                        WriteOutcome.Refused("That trip has since been removed for good.")
                    } else {
                        database.trips().restore(existing.id, clock().toEpochMilli())
                        WriteOutcome.Saved("Trip put back.")
                    }
                }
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
            undo = {
                write("fuel purchase") {
                    if (database.fuelPurchases().byId(existing.id) == null) {
                        WriteOutcome.Refused(
                            "That fuel purchase has since been removed for good."
                        )
                    } else {
                        database.fuelPurchases().restore(existing.id, clock().toEpochMilli())
                        WriteOutcome.Saved("Fuel purchase put back. Fuel costs recalculated.")
                    }
                }
            },
        )
    }

    suspend fun purgeFuelPurchase(id: String): WriteOutcome = write("fuel purchase") {
        database.fuelPurchases().purge(id)
        WriteOutcome.Saved("Fuel purchase removed for good.")
    }

    /** Starts a shift, closing any that was left running. */
    suspend fun startShift(label: String?, vehicleId: String?): WriteOutcome = write("shift") {
        val now = clock()
        // One transaction: closing the old shift and opening the new one
        // either both happen or neither does. Two separate writes could leave
        // no shift open at all if the second failed.
        database.withTransaction {
            val stale = database.shifts().openShift()
            if (stale != null) {
                database.shifts().close(stale.id, now.toEpochMilli())
            }
            val shift = Shift(
                id = newId(),
                startedAt = now,
                label = label?.takeIf { it.isNotBlank() },
                vehicleId = vehicleId,
            )
            database.shifts().upsert(shift.toEntity())
            // Said out loud. A shift left running since yesterday has just been
            // closed as of now, which changes that shift's hours, and a driver
            // who is not told will not know to correct it.
            if (stale == null) {
                WriteOutcome.Saved("Shift started.")
            } else {
                WriteOutcome.Saved(
                    "Shift started. A previous shift was still running and has " +
                        "been ended now -- check its hours if that is wrong."
                )
            }
        }
    }

    /**
     * Ends the running shift, optionally recording the drive home.
     *
     * [homeMiles] of null means the driver chose not to count the run home —
     * they were not going straight back, or they do not treat commuting as
     * business mileage. Null is stored as null, never as zero, so the
     * difference between "none" and "not counted" survives into the export.
     */
    suspend fun endOpenShift(
        homeMiles: Miles? = null,
        unassignedMiles: Miles? = null,
    ): WriteOutcome = write("shift") {
        val open = database.shifts().openShift()
            ?: return@write WriteOutcome.Refused("No shift is running.")
        val now = clock()
        val ended = open.toModel().copy(
            endedAt = now,
            homeMiles = homeMiles,
            unassignedMiles = unassignedMiles,
            updatedAt = now,
        )
        database.shifts().upsert(ended.toEntity())

        fun plain(miles: Miles) = miles.toBigDecimal().stripTrailingZeros().toPlainString()
        val counted = buildList {
            if (homeMiles != null) add("${plain(homeMiles)} miles home")
            if (unassignedMiles != null) add("${plain(unassignedMiles)} miles on no trip")
        }
        WriteOutcome.Saved(
            if (counted.isEmpty()) {
                "Shift ended."
            } else {
                "Shift ended, counting " + counted.joinToString(" and ") + "."
            }
        )
    }

    /** Changes the recorded drive home for a shift after the fact. */
    suspend fun setShiftHomeMiles(shiftId: String, homeMiles: Miles?): WriteOutcome =
        write("shift") {
            val existing = database.shifts().byId(shiftId)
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

    /**
     * Marks a shift deleted and offers to put it back.
     *
     * This used to write the stamp and say "Shift deleted." with no undo and
     * no check that the shift existed -- and ShiftDao had no restore query at
     * all, so a shift deleted by mistake could not be recovered from inside
     * the app even though its row was still there. Trips and fuel purchases
     * always had both.
     */
    suspend fun deleteShift(id: String): WriteOutcome = write("shift") {
        val existing = database.shifts().byId(id)
            ?: return@write WriteOutcome.Refused("That shift is no longer there.")
        database.shifts().markDeleted(id, clock().toEpochMilli())
        WriteOutcome.Saved(
            message = "Shift deleted.",
            undo = {
                write("shift") {
                    if (database.shifts().byId(existing.id) == null) {
                        WriteOutcome.Refused("That shift has since been removed for good.")
                    } else {
                        database.shifts().restore(existing.id, clock().toEpochMilli())
                        WriteOutcome.Saved("Shift put back.")
                    }
                }
            },
        )
    }

    suspend fun purgeShift(id: String): WriteOutcome = write("shift") {
        database.shifts().purge(id)
        WriteOutcome.Saved("Shift removed for good.")
    }

    /**
     * Adds a platform, renames one, or turns one off.
     *
     * Renaming is safe for history. A trip stores the platform's id and never
     * its name, so correcting a name typed wrong -- or one an imported file
     * misspelled -- fixes every past trip and the next export at once, without
     * moving a single figure.
     *
     * Turning one off is how a platform stops appearing when recording a trip
     * while its history stays exactly as it is. That is what [active] is for,
     * and it is why there is no way to delete a platform: deleting would leave
     * old trips naming an id with nothing behind it.
     *
     * A name already used by a DIFFERENT platform is refused. Two rows with
     * the same name are indistinguishable in a picker and would split one
     * platform's history for no reason.
     */
    suspend fun saveService(service: DeliveryService): WriteOutcome = write("service") {
        val trimmed = service.name.trim()
        val clash = database.services().byName(trimmed)
        if (clash != null && clash.id != service.id) {
            return@write WriteOutcome.Refused(
                "You already have a platform called \"${clash.name}\"."
            )
        }

        val previous = database.services().byId(service.id)
        // Keep the row where it was in the list. New platforms go after the
        // built-in ones, which is what serviceIdFor does for an import too.
        val sortOrder = previous?.sortOrder ?: 100
        database.services().upsert(service.copy(name = trimmed).toEntity(sortOrder))

        val message = when {
            previous == null -> "\"$trimmed\" added. It will show up when you record a trip."
            !previous.name.equals(trimmed, ignoreCase = true) ->
                "Renamed to \"$trimmed\". Every trip you recorded for it follows the new name."
            previous.active && !service.active ->
                "\"$trimmed\" turned off. It stops appearing on new trips; your history is kept."
            !previous.active && service.active -> "\"$trimmed\" turned back on."
            else -> "\"$trimmed\" saved."
        }
        WriteOutcome.Saved(message)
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
        // One transaction. Writing the services and then failing on the trips
        // would leave service names the driver never typed and no trips using
        // them; failing the other way would leave trips pointing at services
        // that do not exist.
        database.withTransaction {
            newServices.forEach { database.services().upsert(it.toEntity(sortOrder = 100)) }
            val stamped = trips.map { it.copy(updatedAt = clock()).toEntity() }
            database.trips().upsertAll(stamped)
            WriteOutcome.Saved(
                if (trips.size == 1) "1 trip saved." else "${trips.size} trips saved."
            )
        }
    }

    /** Finds a service by name, adding it if the driver has not used it before. */
    suspend fun serviceIdFor(name: String): String {
        val trimmed = name.trim()
        database.services().byName(trimmed)?.let { return it.id }
        val created = DeliveryService(id = newId(), name = trimmed)
        database.services().upsert(created.toEntity(sortOrder = 100))
        return created.id
    }

    /**
     * Adds, renames, re-rates or turns off a vehicle.
     *
     * There is no delete, for the same reason there is none for a platform: a
     * trip or a fuel receipt naming a vehicle that no longer exists would show
     * a raw id in the app and in the export. Turning one off takes it off new
     * records and keeps every one already made.
     *
     * Two invariants are kept here rather than hoped for in the form:
     *
     *  - **Exactly one default.** A driver with one car should never have to
     *    tick a box to say which one it is, and turning off the default would
     *    otherwise leave the app with no vehicle to pre-fill. If the default
     *    goes away, the first other active vehicle takes it.
     *  - **No two vehicles with the same label**, ignoring case. Two rows
     *    called "My car" make the picker unusable and make the fuel figures
     *    impossible to read.
     */
    suspend fun saveVehicle(vehicle: Vehicle): WriteOutcome = write("vehicle") {
        val trimmed = vehicle.label.trim()
        val clash = database.vehicles().byLabel(trimmed)
        if (clash != null && clash.id != vehicle.id) {
            return@write WriteOutcome.Refused(
                "You already have a vehicle called \"${clash.label}\"."
            )
        }

        val previous = database.vehicles().byId(vehicle.id)
        val existingCount = database.vehicles().count()
        val isOnlyVehicle = existingCount == 0 || (existingCount == 1 && previous != null)

        // One car means it is the default, whatever the switch says. And a
        // vehicle turned off cannot be the default: nothing would be able to
        // select it.
        val wanted = vehicle.copy(
            label = trimmed,
            isDefault = (vehicle.isDefault || isOnlyVehicle) && vehicle.active,
        )

        // All of it in one transaction, so there is never a moment with two
        // defaults or none.
        database.withTransaction {
            if (wanted.isDefault) database.vehicles().clearDefault()
            database.vehicles().upsert(wanted.toEntity())

            if (!wanted.isDefault) {
                val rows = database.vehicles().all()
                if (rows.none { it.isDefault }) {
                    rows.firstOrNull { it.active }?.let { database.vehicles().makeDefault(it.id) }
                }
            }

            val message = when {
                previous == null ->
                    "\"$trimmed\" added. It will show up when you record a trip or a fill-up."
                !previous.label.equals(trimmed, ignoreCase = true) ->
                    "Renamed to \"$trimmed\". Every trip and receipt for it follows the new name."
                previous.active && !wanted.active ->
                    "\"$trimmed\" turned off. It stops appearing on new records; " +
                        "your history is kept."
                !previous.active && wanted.active -> "\"$trimmed\" turned back on."
                else -> "\"$trimmed\" saved."
            }
            WriteOutcome.Saved(message)
        }
    }

    suspend fun vehicle(id: String): Vehicle? = database.vehicles().byId(id)?.toModel()

    /**
     * Writes down where a measured mileage figure came from.
     *
     * The figure the driver kept lives on the trip, in the same field it would
     * have gone in had they typed it, because every calculation in this app
     * reads that one field and none of them should care how it got there. This
     * row is the note saying it was measured rather than guessed, and how good
     * the measurement was. Without it a measured 7.4 and a typed 7.4 would be
     * indistinguishable afterwards, on screen and in the export.
     *
     * No positions are stored. This holds the distance, the counts and the
     * doubt, and nothing that says where the driver was.
     *
     * Re-recording a leg replaces the earlier note rather than adding a second
     * one, in one transaction, so a leg can never carry two provenances at
     * once.
     */
    suspend fun recordMeasuredDrive(
        tripId: String?,
        leg: String,
        measurement: DriveMeasurement,
        startedAtMillis: Long,
        shiftId: String? = null,
    ): WriteOutcome = write("measured drive") {
        val stamp = clock().toEpochMilli()
        val row = DriveRecordingEntity(
            id = newId(),
            startedAt = measurement.firstAtMillis ?: startedAtMillis,
            endedAt = measurement.lastAtMillis ?: stamp,
            milliMiles = measurement.miles.milliMiles,
            countedFixes = measurement.countedFixes,
            discardedFixes = measurement.discardedFixes,
            doubtful = measurement.isDoubtful,
            tripId = tripId,
            leg = leg,
            shiftId = shiftId,
            createdAt = stamp,
        )
        database.withTransaction {
            if (tripId != null) database.driveRecordings().clearLeg(tripId, leg)
            database.driveRecordings().upsert(row)
            WriteOutcome.Saved("Measured drive saved.")
        }
    }

    /**
     * Which of a trip's legs were measured rather than typed, and what each
     * measurement said. Keyed by the leg's name.
     */
    suspend fun measuredLegs(tripId: String): Map<String, Miles> =
        database.driveRecordings().forTrip(tripId)
            .filter { it.leg != null }
            .associate { it.leg!! to Miles.ofMilliMiles(it.milliMiles) }

    /**
     * Which legs were measured, for every trip at once, for the export.
     *
     * A leg whose name no longer corresponds to anything is dropped rather
     * than guessed at: a blank in that column means "typed, or not known",
     * which is true either way, and inventing a leg would not be.
     */
    suspend fun measuredLegsByTrip(): Map<String, Set<DriveLeg>> =
        database.driveRecordings().all()
            .mapNotNull { row ->
                val trip = row.tripId ?: return@mapNotNull null
                val leg = DriveLeg.named(row.leg) ?: return@mapNotNull null
                trip to leg
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, legs) -> legs.toSet() }

    // ---- checking the measuring --------------------------------------------

    /**
     * Writes down one comparison of the phone against the odometer.
     *
     * Attached to no trip and no shift, which is what keeps it out of every
     * figure in the app: a check is not a journey the driver was paid for and
     * must never turn up in a mileage total.
     */
    suspend fun saveMeasurementCheck(
        measurement: DriveMeasurement,
        actual: Miles,
        startedAtMillis: Long,
    ): WriteOutcome = write("measuring check") {
        if (!actual.isPositive) {
            return@write WriteOutcome.Refused(
                "Put in what your trip meter said, or there is nothing to compare against."
            )
        }
        val stamp = clock().toEpochMilli()
        val row = DriveRecordingEntity(
            id = newId(),
            startedAt = measurement.firstAtMillis ?: startedAtMillis,
            endedAt = measurement.lastAtMillis ?: stamp,
            milliMiles = measurement.miles.milliMiles,
            countedFixes = measurement.countedFixes,
            discardedFixes = measurement.discardedFixes,
            doubtful = measurement.isDoubtful,
            tripId = null,
            leg = null,
            shiftId = null,
            referenceMilliMiles = actual.milliMiles,
            createdAt = stamp,
        )
        database.driveRecordings().upsert(row)

        val check = MeasurementCheck(measured = measurement.miles, actual = actual)
        WriteOutcome.Saved(
            "Saved: the phone read " + check.percentOut.toPlainString() + "% against your " +
                "own figure.",
            undo = {
                write("measuring check") {
                    database.driveRecordings().deleteCheck(row.id)
                    WriteOutcome.Saved("Check removed.")
                }
            },
        )
    }

    /** Every comparison recorded so far, newest first. */
    fun observeMeasurementChecks(): Flow<List<MeasurementCheck>> =
        database.driveRecordings().observeChecks()
            .map { rows ->
                rows.mapNotNull { row ->
                    val actual = row.referenceMilliMiles ?: return@mapNotNull null
                    if (actual <= 0L) return@mapNotNull null
                    MeasurementCheck(
                        measured = Miles.ofMilliMiles(row.milliMiles),
                        actual = Miles.ofMilliMiles(actual),
                    )
                }
            }
            .catch { emit(emptyList()) }

    // ---- recording a whole shift -------------------------------------------

    /**
     * Starts the running tally for a shift, at zero.
     *
     * Deliberately a real row rather than a flag: everything measured from
     * here on is written to it as the shift goes on, so a service the system
     * kills at hour nine does not take nine hours of mileage with it. Losing a
     * ten-minute leg is annoying; losing a shift is the driver's whole day's
     * deduction.
     */
    suspend fun beginShiftRecording(shiftId: String): WriteOutcome = write("shift recording") {
        val stamp = clock().toEpochMilli()
        database.withTransaction {
            database.driveRecordings().clearShiftRecording(shiftId)
            database.driveRecordings().upsert(
                DriveRecordingEntity(
                    id = newId(),
                    startedAt = stamp,
                    endedAt = stamp,
                    milliMiles = 0L,
                    countedFixes = 0,
                    discardedFixes = 0,
                    doubtful = false,
                    tripId = null,
                    leg = null,
                    shiftId = shiftId,
                    createdAt = stamp,
                )
            )
            WriteOutcome.Saved("Recording this shift.")
        }
    }

    /**
     * Adds newly measured distance to the shift's running tally.
     *
     * **Adds**, rather than setting an absolute figure, and that is the whole
     * design rather than a detail:
     *
     *  - A trip claiming miles takes them off this row. If the recorder then
     *    wrote its own running total over the top, the claim would be undone
     *    and the same miles handed out twice.
     *  - The recorder's total starts again at nothing if the system kills the
     *    service. Writing that absolute figure would wipe hours of driving;
     *    adding to what is already stored loses only whatever had not been
     *    written down yet.
     *
     * Called every half-minute or so for a whole shift, so it says nothing. A
     * snackbar every thirty seconds for twelve hours would be its own failure.
     */
    suspend fun addShiftMiles(
        shiftId: String,
        miles: Miles,
        measurement: DriveMeasurement,
    ): WriteOutcome = write("shift recording") {
        if (miles.isNegative) {
            return@write WriteOutcome.Refused("A recording cannot go backwards.")
        }
        val row = database.driveRecordings().openShiftRecording(shiftId)
            ?: return@write WriteOutcome.Refused("This shift is not being recorded.")
        database.driveRecordings().upsert(
            row.copy(
                milliMiles = row.milliMiles + miles.milliMiles,
                endedAt = clock().toEpochMilli(),
                countedFixes = row.countedFixes + measurement.countedFixes,
                discardedFixes = row.discardedFixes + measurement.discardedFixes,
                doubtful = measurement.isDoubtful,
            )
        )
        WriteOutcome.Saved("", undo = null)
    }

    /** What the shift has measured that no trip has taken. */
    suspend fun unclaimedShiftMiles(shiftId: String): Miles =
        database.driveRecordings().openShiftRecording(shiftId)
            ?.let { Miles.ofMilliMiles(it.milliMiles) }
            ?: Miles.ZERO

    fun observeUnclaimedShiftMiles(shiftId: String): Flow<Miles> =
        database.driveRecordings().observeShiftRecording(shiftId)
            .map { row -> row?.let { Miles.ofMilliMiles(it.milliMiles) } ?: Miles.ZERO }
            .catch { emit(Miles.ZERO) }

    /**
     * Hands some of the shift's measured miles to one leg of a trip.
     *
     * The arithmetic is [ShiftRecording]'s, not this method's, because the one
     * thing that must never happen is a mile counted twice — once on the shift
     * and once on a trip — and that rule is worth having somewhere it can be
     * tested without a database. Asking for more than is left takes what is
     * left rather than failing.
     *
     * Both halves happen in one transaction. Half of it would either invent
     * mileage or lose it.
     */
    suspend fun claimShiftMiles(
        shiftId: String,
        tripId: String,
        leg: String,
        miles: Miles,
    ): WriteOutcome = write("measured drive") {
        val row = database.driveRecordings().openShiftRecording(shiftId)
            ?: return@write WriteOutcome.Refused("This shift is not being recorded.")

        val available = ShiftRecording(recorded = Miles.ofMilliMiles(row.milliMiles))
        val claimed = available.claim(miles)
        if (!claimed.taken.isPositive) {
            return@write WriteOutcome.Refused("There are no measured miles to use yet.")
        }

        val stamp = clock().toEpochMilli()
        database.withTransaction {
            database.driveRecordings().clearLeg(tripId, leg)
            database.driveRecordings().upsert(
                DriveRecordingEntity(
                    id = newId(),
                    startedAt = row.startedAt,
                    endedAt = stamp,
                    milliMiles = claimed.taken.milliMiles,
                    countedFixes = row.countedFixes,
                    discardedFixes = row.discardedFixes,
                    doubtful = row.doubtful,
                    tripId = tripId,
                    leg = leg,
                    shiftId = shiftId,
                    createdAt = stamp,
                )
            )
            database.driveRecordings().upsert(
                row.copy(
                    milliMiles = claimed.remaining.unclaimed.milliMiles,
                    startedAt = stamp,
                    endedAt = stamp,
                )
            )
            val plain = claimed.taken.toBigDecimal().stripTrailingZeros().toPlainString()
            WriteOutcome.Saved("$plain miles used from this shift.")
        }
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
        // In one transaction, so the failure message below can honestly say
        // nothing was changed. Three separate deletes could remove the trips
        // and then fail, leaving fuel purchases behind with nothing to match.
        database.withTransaction {
            database.trips().deleteEverything()
            database.fuelPurchases().deleteEverything()
            database.shifts().deleteEverything()
            WriteOutcome.Saved("Every trip, fuel purchase and shift has been deleted.")
        }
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
    } catch (cancelled: CancellationException) {
        // Leaving the screen mid-write is not a storage failure. Cancellation
        // arrives as an IllegalStateException, so it is a RuntimeException and
        // the last catch below would report "could not be saved" for it and
        // swallow the cancellation at the same time.
        throw cancelled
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
