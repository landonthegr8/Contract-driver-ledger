package com.driverledger.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * Reads and writes.
 *
 * Deletion is a soft delete everywhere: a `deleted_at` stamp rather than a
 * removed row. That is what makes "undo" possible straight after a mistake,
 * and what lets an export explain a gap. [purgeTrip] and its siblings remove a
 * record for good, and are only reached from a second, explicit confirmation.
 *
 * Reads return every row, deleted ones included, because the calculation core
 * is the one place that decides what counts. Filtering in both places is how
 * two screens end up disagreeing.
 */
@Dao
interface TripDao {

    @Query("SELECT * FROM trips ORDER BY offered_at DESC")
    fun observeAll(): Flow<List<TripEntity>>

    @Query("SELECT * FROM trips WHERE id = :id")
    suspend fun byId(id: String): TripEntity?

    @Query("SELECT * FROM trips")
    suspend fun all(): List<TripEntity>

    @Upsert
    suspend fun upsert(trip: TripEntity)

    @Upsert
    suspend fun upsertAll(trips: List<TripEntity>)

    @Query("UPDATE trips SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id")
    suspend fun markDeleted(id: String, deletedAt: Long)

    @Query("UPDATE trips SET deleted_at = NULL, updated_at = :updatedAt WHERE id = :id")
    suspend fun restore(id: String, updatedAt: Long)

    @Query("DELETE FROM trips WHERE id = :id")
    suspend fun purge(id: String)

    @Query("SELECT COUNT(*) FROM trips WHERE deleted_at IS NULL")
    suspend fun liveCount(): Int

    @Query("DELETE FROM trips")
    suspend fun deleteEverything()
}

@Dao
interface FuelPurchaseDao {

    @Query("SELECT * FROM fuel_purchases ORDER BY purchased_at DESC")
    fun observeAll(): Flow<List<FuelPurchaseEntity>>

    @Query("SELECT * FROM fuel_purchases WHERE id = :id")
    suspend fun byId(id: String): FuelPurchaseEntity?

    @Query("SELECT * FROM fuel_purchases")
    suspend fun all(): List<FuelPurchaseEntity>

    /**
     * The newest receipt for a vehicle, used to pre-fill the next one with the
     * same pump price, the same payment label and a sensible odometer.
     */
    @Query(
        """
        SELECT * FROM fuel_purchases
        WHERE vehicle_id = :vehicleId AND deleted_at IS NULL
        ORDER BY purchased_at DESC LIMIT 1
        """
    )
    suspend fun mostRecentFor(vehicleId: String): FuelPurchaseEntity?

    @Upsert
    suspend fun upsert(purchase: FuelPurchaseEntity)

    @Query("UPDATE fuel_purchases SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id")
    suspend fun markDeleted(id: String, deletedAt: Long)

    @Query("UPDATE fuel_purchases SET deleted_at = NULL, updated_at = :updatedAt WHERE id = :id")
    suspend fun restore(id: String, updatedAt: Long)

    @Query("DELETE FROM fuel_purchases WHERE id = :id")
    suspend fun purge(id: String)

    @Query("DELETE FROM fuel_purchases")
    suspend fun deleteEverything()
}

@Dao
interface ShiftDao {

    @Query("SELECT * FROM shifts ORDER BY started_at DESC")
    fun observeAll(): Flow<List<ShiftEntity>>

    @Query("SELECT * FROM shifts WHERE ended_at IS NULL AND deleted_at IS NULL ORDER BY started_at DESC LIMIT 1")
    fun observeOpen(): Flow<ShiftEntity?>

    @Query("SELECT * FROM shifts WHERE ended_at IS NULL AND deleted_at IS NULL ORDER BY started_at DESC LIMIT 1")
    suspend fun openShift(): ShiftEntity?

    @Query("SELECT * FROM shifts WHERE id = :id")
    suspend fun byId(id: String): ShiftEntity?

    @Query("SELECT * FROM shifts")
    suspend fun all(): List<ShiftEntity>

    @Upsert
    suspend fun upsert(shift: ShiftEntity)

    @Query("UPDATE shifts SET ended_at = :endedAt, updated_at = :endedAt WHERE id = :id")
    suspend fun close(id: String, endedAt: Long)

    @Query("UPDATE shifts SET deleted_at = :deletedAt, updated_at = :deletedAt WHERE id = :id")
    suspend fun markDeleted(id: String, deletedAt: Long)

    // Shifts had markDeleted but no restore and no purge, which made the soft
    // delete above a one-way door: the row survived but nothing in the app
    // could bring it back. Trips and fuel purchases always had both.
    @Query("UPDATE shifts SET deleted_at = NULL, updated_at = :updatedAt WHERE id = :id")
    suspend fun restore(id: String, updatedAt: Long)

    @Query("DELETE FROM shifts WHERE id = :id")
    suspend fun purge(id: String)

    @Query("DELETE FROM shifts")
    suspend fun deleteEverything()
}

@Dao
interface ServiceDao {

    @Query("SELECT * FROM services ORDER BY sort_order, name")
    fun observeAll(): Flow<List<ServiceEntity>>

    @Query("SELECT * FROM services ORDER BY sort_order, name")
    suspend fun all(): List<ServiceEntity>

    @Query("SELECT * FROM services WHERE id = :id")
    suspend fun byId(id: String): ServiceEntity?

    @Query("SELECT * FROM services WHERE name = :name COLLATE NOCASE LIMIT 1")
    suspend fun byName(name: String): ServiceEntity?

    @Upsert
    suspend fun upsert(service: ServiceEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnoringExisting(services: List<ServiceEntity>)

    @Query("DELETE FROM services WHERE id = :id")
    suspend fun purge(id: String)

    @Query("SELECT COUNT(*) FROM services")
    suspend fun count(): Int

    @Query("DELETE FROM services")
    suspend fun deleteEverything()
}

@Dao
interface VehicleDao {

    @Query("SELECT * FROM vehicles ORDER BY is_default DESC, label")
    fun observeAll(): Flow<List<VehicleEntity>>

    @Query("SELECT * FROM vehicles ORDER BY is_default DESC, label")
    suspend fun all(): List<VehicleEntity>

    @Query("SELECT * FROM vehicles WHERE id = :id")
    suspend fun byId(id: String): VehicleEntity?

    /** Case-insensitive, so "My Car" and "my car" are the same car. */
    @Query("SELECT * FROM vehicles WHERE label = :label COLLATE NOCASE LIMIT 1")
    suspend fun byLabel(label: String): VehicleEntity?

    @Query("UPDATE vehicles SET is_default = 1 WHERE id = :id")
    suspend fun makeDefault(id: String)

    @Upsert
    suspend fun upsert(vehicle: VehicleEntity)

    @Query("UPDATE vehicles SET is_default = 0")
    suspend fun clearDefault()

    @Query("SELECT COUNT(*) FROM vehicles")
    suspend fun count(): Int

    @Query("DELETE FROM vehicles WHERE id = :id")
    suspend fun purge(id: String)

    @Query("DELETE FROM vehicles")
    suspend fun deleteEverything()
}

@Dao
interface CostRuleDao {

    @Query("SELECT * FROM cost_rules ORDER BY basis, label")
    fun observeAll(): Flow<List<CostRuleEntity>>

    @Query("SELECT * FROM cost_rules ORDER BY basis, label")
    suspend fun all(): List<CostRuleEntity>

    @Upsert
    suspend fun upsert(rule: CostRuleEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnoringExisting(rules: List<CostRuleEntity>)

    @Query("DELETE FROM cost_rules WHERE id = :id")
    suspend fun purge(id: String)

    @Query("SELECT COUNT(*) FROM cost_rules")
    suspend fun count(): Int

    @Query("DELETE FROM cost_rules")
    suspend fun deleteEverything()
}

/**
 * Drives measured by GPS.
 *
 * Deliberately plain: a recording is written once when the driver accepts a
 * measurement and is never edited. There is no soft delete because there is
 * nothing here a driver would want back -- the figure they kept lives on the
 * trip, and this is only the note saying where it came from.
 */
@Dao
interface DriveRecordingDao {

    @Query("SELECT * FROM drive_recordings ORDER BY started_at DESC")
    fun observeAll(): Flow<List<DriveRecordingEntity>>

    @Query("SELECT * FROM drive_recordings ORDER BY started_at DESC")
    suspend fun all(): List<DriveRecordingEntity>

    @Query("SELECT * FROM drive_recordings WHERE trip_id = :tripId ORDER BY started_at")
    suspend fun forTrip(tripId: String): List<DriveRecordingEntity>

    @Upsert
    suspend fun upsert(recording: DriveRecordingEntity)

    @Query("DELETE FROM drive_recordings WHERE id = :id")
    suspend fun purge(id: String)

    /**
     * Forgets any earlier recording of one leg of one trip.
     *
     * Re-recording a leg replaces its note rather than adding a second one: a
     * driver who stops a recording too early and does it again has one drive,
     * not two, and the figure kept on the trip can only have come from one of
     * them.
     */
    @Query("DELETE FROM drive_recordings WHERE trip_id = :tripId AND leg = :leg")
    suspend fun clearLeg(tripId: String, leg: String)

    /**
     * The running row for a shift: miles measured since the shift started
     * that no trip has claimed yet.
     *
     * A row with a shift and no trip is exactly that, and the table has
     * allowed one since it was created, so this needs no new column anywhere.
     * It is written to as the shift goes on, so that a service the system
     * kills at hour nine does not take nine hours of mileage with it.
     */
    @Query(
        "SELECT * FROM drive_recordings WHERE shift_id = :shiftId AND trip_id IS NULL LIMIT 1"
    )
    suspend fun openShiftRecording(shiftId: String): DriveRecordingEntity?

    @Query(
        "SELECT * FROM drive_recordings WHERE shift_id = :shiftId AND trip_id IS NULL LIMIT 1"
    )
    fun observeShiftRecording(shiftId: String): Flow<DriveRecordingEntity?>

    @Query("DELETE FROM drive_recordings WHERE shift_id = :shiftId AND trip_id IS NULL")
    suspend fun clearShiftRecording(shiftId: String)

    /**
     * Runs taken purely to check the measuring: attached to no trip and no
     * shift, which is what tells them apart from a shift's running tally.
     */
    @Query(
        "SELECT * FROM drive_recordings WHERE trip_id IS NULL AND shift_id IS NULL " +
            "ORDER BY started_at DESC"
    )
    fun observeChecks(): Flow<List<DriveRecordingEntity>>

    @Query("DELETE FROM drive_recordings WHERE id = :id AND trip_id IS NULL AND shift_id IS NULL")
    suspend fun deleteCheck(id: String)

    @Query("DELETE FROM drive_recordings")
    suspend fun deleteEverything()
}
