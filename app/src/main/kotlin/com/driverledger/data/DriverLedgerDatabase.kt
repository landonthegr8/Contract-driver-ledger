package com.driverledger.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * The on-device database. One file, in the app's private storage, readable by
 * nothing else on the phone.
 *
 * **The rule for changing this.** A driver's records are the point of the app,
 * so an update must never lose them and must never ask them to start again.
 * Every schema change therefore:
 *
 *  1. raises [VERSION] by one;
 *  2. adds a migration to [MIGRATIONS] that alters the existing tables in
 *     place — never `fallbackToDestructiveMigration`, which silently empties
 *     the database;
 *  3. adds columns that are nullable or carry a default, so a row written by
 *     the previous version is still valid;
 *  4. is covered by a migration test in `app/src/androidTest`, which runs the
 *     real migration against a real database file.
 *
 * The build writes the generated schema JSON to `app/schemas` (see the `ksp`
 * block in `app/build.gradle.kts`). Commit it from the first Android build
 * onwards, so that a change to the database shows up in a pull request diff.
 */
@Database(
    entities = [
        TripEntity::class,
        FuelPurchaseEntity::class,
        ShiftEntity::class,
        ServiceEntity::class,
        VehicleEntity::class,
        CostRuleEntity::class,
    ],
    version = DriverLedgerDatabase.VERSION,
    exportSchema = true,
)
abstract class DriverLedgerDatabase : RoomDatabase() {

    abstract fun trips(): TripDao
    abstract fun fuelPurchases(): FuelPurchaseDao
    abstract fun shifts(): ShiftDao
    abstract fun services(): ServiceDao
    abstract fun vehicles(): VehicleDao
    abstract fun costRules(): CostRuleDao

    companion object {
        const val VERSION: Int = 1
        const val NAME: String = "driverledger.db"

        /**
         * Migrations from every earlier version. Empty at version 1, and the
         * place every future change is added.
         */
        val MIGRATIONS: Array<androidx.room.migration.Migration> = emptyArray()

        fun build(context: Context): DriverLedgerDatabase =
            Room.databaseBuilder(context, DriverLedgerDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                // No destructive fallback, on purpose. If a migration is ever
                // missing, the app must fail loudly on a developer's machine
                // rather than erase a driver's year of records on a phone.
                .build()
    }
}
