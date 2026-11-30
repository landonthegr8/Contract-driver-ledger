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
        DriveRecordingEntity::class,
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
    abstract fun driveRecordings(): DriveRecordingDao

    companion object {
        const val VERSION: Int = 7
        const val NAME: String = "driverledger.db"

        /**
         * Migration 1 to 2: shop-and-deliver, and measured drives.
         *
         * Three statements, all additive. Two new nullable columns on trips,
         * and one new table. Nothing existing is altered, renamed or dropped,
         * so every record written by version 1 survives untouched and reads
         * back with nulls in the new columns -- which is exactly what the
         * model means by "not recorded".
         *
         * ALTER TABLE ... ADD COLUMN is the one schema change SQLite performs
         * without rewriting the table, so this cannot half-apply the way a
         * table rebuild can.
         */
        private val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            // Room 2.x hands a SupportSQLiteDatabase here. Room 3 replaced
            // that with an androidx.sqlite.SQLiteConnection, which is why its
            // documentation shows a different signature and why
            // SupportSQLiteConnection exists at all -- it adapts the old type
            // to the new interface. This project is on room 2.8.5.
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE trips ADD COLUMN shopping_started_at INTEGER"
                )
                db.execSQL(
                    "ALTER TABLE trips ADD COLUMN item_count INTEGER"
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS drive_recordings (
                        id TEXT NOT NULL PRIMARY KEY,
                        started_at INTEGER NOT NULL,
                        ended_at INTEGER NOT NULL,
                        milli_miles INTEGER NOT NULL,
                        counted_fixes INTEGER NOT NULL,
                        discarded_fixes INTEGER NOT NULL,
                        doubtful INTEGER NOT NULL,
                        trip_id TEXT,
                        leg TEXT,
                        shift_id TEXT,
                        created_at INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_drive_recordings_trip_id " +
                        "ON drive_recordings (trip_id)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_drive_recordings_shift_id " +
                        "ON drive_recordings (shift_id)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS index_drive_recordings_started_at " +
                        "ON drive_recordings (started_at)"
                )
            }
        }

        /**
         * Migration 2 to 3: how much the tank holds.
         *
         * One nullable column. Nothing existing is altered, renamed or
         * dropped, and a vehicle written by schema 2 reads back with the tank
         * size not known -- which for most drivers it will stay.
         *
         * The column earns the upgrade because a volume larger than the tank
         * is a typo, and a mis-typed volume is the one error in this app that
         * produces a confidently wrong answer rather than a missing one: it
         * multiplies or divides the measured economy, and so the fuel cost of
         * every trip, by a factor of ten.
         */
        private val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE vehicles ADD COLUMN tank_milli_units INTEGER")
            }
        }

        /**
         * Migration 3 to 4: the miles no trip claimed.
         *
         * One nullable column on shifts. A shift written by schema 3 reads
         * back with none recorded, which is exactly what it had.
         */
        private val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE shifts ADD COLUMN unassigned_milli_miles INTEGER")
            }
        }

        /**
         * Migration 4 to 5: the time the offer claimed.
         *
         * One nullable column on trips. The app has always recorded what an
         * offer claimed about distance and held it against reality; it never
         * recorded what the offer claimed about time, so that half could not
         * be checked at all.
         */
        private val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trips ADD COLUMN offered_seconds INTEGER")
            }
        }

        /**
         * Migration 5 to 6: why a taken job ended early.
         *
         * One nullable column on trips. Null is every trip that ran normally,
         * and every trip written before the app could tell a job terminated
         * for nothing from one terminated with a return.
         */
        private val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trips ADD COLUMN end_reason TEXT")
            }
        }

        /**
         * Migration 6 to 7: what the odometer said.
         *
         * One nullable column on drive_recordings, for holding the phone's
         * measuring against the car's own figure. Null on everything else.
         */
        private val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE drive_recordings ADD COLUMN reference_milli_miles INTEGER"
                )
            }
        }

        /**
         * Migrations from every earlier version, in order.
         *
         * A missing migration must fail loudly on a developer's machine rather
         * than erase a driver's records on a phone, which is why there is no
         * destructive fallback below.
         */
        val MIGRATIONS: Array<androidx.room.migration.Migration> =
            arrayOf(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
            )

        fun build(context: Context): DriverLedgerDatabase =
            Room.databaseBuilder(context, DriverLedgerDatabase::class.java, NAME)
                .addMigrations(*MIGRATIONS)
                // No destructive fallback, on purpose. If a migration is ever
                // missing, the app must fail loudly on a developer's machine
                // rather than erase a driver's year of records on a phone.
                .build()
    }
}
