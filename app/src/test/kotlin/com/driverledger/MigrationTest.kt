package com.driverledger

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.driverledger.data.DriveRecordingEntity
import com.driverledger.data.DriverLedgerDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * The schema 1 to 2 migration, run against a real database file.
 *
 * This is the one bug class that can cost a driver a month of records, and
 * until this existed the migration had never executed anywhere. It could not
 * be tested the ordinary way: `MigrationTestHelper` needs the exported schema
 * JSON for version 1, and that file is not in the repository — the build
 * writes it, the first Android build happened in CI, and version 1 is now
 * gone, so it can never be recovered.
 *
 * So the version 1 database is reconstructed instead. Room is asked to create
 * the current schema, and then the two things schema 2 added are taken back
 * out of the file with raw SQL and `user_version` is set to 1. Room's own
 * generated DDL is the starting point, which is the whole point: the shape of
 * every other table and every other column is Room's, not something hand-typed
 * here and hand-typed wrong.
 *
 * What this does and does not prove. It proves the migration's statements
 * execute on a real SQLite file, that rows written before it survive it with
 * their values intact, that Room then accepts the result as matching its
 * entities — Room validates the migrated structure column by column on open
 * and throws if it does not — and that the new columns and the new table work
 * afterwards. It assumes the only differences between schema 1 and schema 2
 * are the two columns and the table the migration adds, which is what the
 * migration itself claims; if schema 1 differed from Room's current DDL in
 * some other way, nothing here would notice.
 *
 * A phone is still the real test. This is what can be done without one.
 */
@RunWith(RobolectricTestRunner::class)
class MigrationTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private val name = "migration-test.db"

    private fun file(): File = context.getDatabasePath(name)

    /** A trip as schema 1 would have written it. Real values, checked later. */
    private val oldTripId = "trip-from-schema-1"

    @Before
    fun removeAnyLeftovers() {
        listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
            File(file().path + suffix).delete()
        }
        file().parentFile?.mkdirs()
    }

    @After
    fun clearUp() {
        listOf("", "-wal", "-shm", "-journal").forEach { suffix ->
            File(file().path + suffix).delete()
        }
    }

    private fun room(): DriverLedgerDatabase =
        Room.databaseBuilder(context, DriverLedgerDatabase::class.java, name)
            .addMigrations(*DriverLedgerDatabase.MIGRATIONS)
            .allowMainThreadQueries()
            .build()

    /**
     * Rebuilds one table without some of its columns, using Room's own DDL.
     *
     * The columns are deleted from the `CREATE TABLE` statement Room itself
     * generated, which is the whole point: the shape of everything else is
     * Room's and not something hand-typed here and hand-typed wrong. A pattern
     * that stops matching fails the test rather than quietly doing nothing.
     *
     * The table is empty when this runs, so there is nothing to copy across.
     */
    private fun SQLiteDatabase.rebuildWithout(table: String, columns: List<String>) {
        val ddl = rawQuery(
            "SELECT sql FROM sqlite_master WHERE type = 'table' AND name = ?",
            arrayOf(table),
        ).use { cursor ->
            assertTrue("Room should have created a $table table", cursor.moveToFirst())
            cursor.getString(0)
        }

        val indexDdl = mutableListOf<String>()
        rawQuery(
            "SELECT sql FROM sqlite_master WHERE type = 'index' AND tbl_name = ? " +
                "AND sql IS NOT NULL",
            arrayOf(table),
        ).use { cursor ->
            while (cursor.moveToNext()) indexDdl.add(cursor.getString(0))
        }

        var older = ddl
        columns.forEach { column ->
            // Either a trailing comma or a leading one, so this works wherever
            // the column sits in the statement.
            val trailing = Regex("`?" + column + "`?\\s+\\w+\\s*,\\s*")
            val leading = Regex(",\\s*`?" + column + "`?\\s+\\w+\\s*")
            val removed = trailing.replace(older, "").let { leading.replace(it, "") }
            assertTrue(
                "could not find \"$column\" to remove from Room's DDL: $ddl",
                removed != older,
            )
            older = removed
        }
        columns.forEach { column ->
            assertTrue(
                "the rebuilt $table must not mention \"$column\": $older",
                !older.contains(column),
            )
        }

        // Whatever the stored statement calls the table -- backticked,
        // double-quoted, bracketed or bare -- replace that whole token.
        val renamed = older.replaceFirst(
            Regex("^\\s*CREATE TABLE\\s+(?:IF NOT EXISTS\\s+)?\\S+"),
            "CREATE TABLE `" + table + "_older`",
        )
        assertTrue(
            "could not find the table name to rename in: $older",
            renamed != older,
        )
        execSQL(renamed)
        execSQL("DROP TABLE `" + table + "`")
        execSQL("ALTER TABLE `" + table + "_older` RENAME TO `" + table + "`")
        indexDdl.forEach { execSQL(it) }
    }

    /**
     * Leaves a database on disk at [version], holding one trip.
     *
     * Room creates the current schema; this then takes back out exactly what
     * each later version added, and winds `user_version` back. The trip is
     * inserted afterwards, so it is written by the older table exactly as the
     * older build would have written it.
     */
    private fun writeAnOldDatabase(version: Int) {
        // Let Room create everything, so the DDL below is Room's own.
        // Reading the version is what forces the file into existence: Room
        // opens nothing until something asks it to.
        val seeding = room()
        try {
            assertEquals(
                DriverLedgerDatabase.VERSION,
                seeding.openHelper.writableDatabase.version,
            )
        } finally {
            seeding.close()
        }

        val raw = SQLiteDatabase.openOrCreateDatabase(file(), null)
        try {
            raw.beginTransaction()
            try {
                // Everything to undo, gathered per table BEFORE anything is
                // rebuilt, so each table is rebuilt exactly once.
                //
                // Rebuilding one twice does not work: ALTER TABLE ... RENAME
                // makes SQLite rewrite the stored CREATE statement, including
                // how it quotes the table's name, so the second pass could not
                // find the name it was looking for. That cost a CI run, and
                // doing it in one pass removes the possibility rather than
                // papering over it.
                val tripColumns = buildList {
                    if (version < 6) add("end_reason")
                    if (version < 5) add("offered_seconds")
                    if (version < 2) {
                        add("shopping_started_at")
                        add("item_count")
                    }
                }
                if (tripColumns.isNotEmpty()) raw.rebuildWithout("trips", tripColumns)
                if (version in 2 until 7) {
                    // The table itself only exists from schema 2, so before
                    // that there is nothing to take a column off.
                    raw.rebuildWithout("drive_recordings", listOf("reference_milli_miles"))
                }
                if (version < 4) {
                    raw.rebuildWithout("shifts", listOf("unassigned_milli_miles"))
                }
                if (version < 3) {
                    raw.rebuildWithout("vehicles", listOf("tank_milli_units"))
                }
                if (version < 2) {
                    raw.execSQL("DROP TABLE IF EXISTS `drive_recordings`")
                }
                raw.execSQL("PRAGMA user_version = " + version)
                raw.setTransactionSuccessful()
            } finally {
                raw.endTransaction()
            }

            // One trip, written by the older table.
            val row = ContentValues().apply {
                put("id", oldTripId)
                put("service_id", "svc-dash")
                put("status", "COMPLETED")
                put("offered_at", 1_764_000_000_000L)
                put("offered_pay_cents", 825L)
                put("offered_milli_miles", 4_200L)
                put("accepted_at", 1_764_000_060_000L)
                put("started_at", 1_764_000_120_000L)
                put("completed_at", 1_764_001_920_000L)
                put("base_pay_cents", 275L)
                put("tips_cents", 600L)
                putNull("incentives_cents")
                put("pickup_milli_miles", 2_100L)
                put("actual_milli_miles", 5_800L)
                put("return_milli_miles", 1_800L)
                put("vehicle_id", "veh-1")
                put("shift_id", "shift-fri")
                put("notes", "Recorded before the upgrade")
                putNull("deleted_at")
                put("created_at", 1_764_000_000_000L)
                put("updated_at", 1_764_000_000_000L)
            }
            assertTrue("the old trip should insert", raw.insert("trips", null, row) > 0)

            assertEquals("the file must now say which version it is", version, raw.version)
        } finally {
            raw.close()
        }
    }

    @Test
    fun `a version 1 database opens, migrates, and keeps the trip it was holding`() = runBlocking {
        writeAnOldDatabase(1)

        // Opening is the migration. Room runs it, then validates the result
        // against its entities and throws if anything does not match.
        val database = room()
        try {
            val trip = requireNotNull(database.trips().byId(oldTripId)) {
                "the trip written before the upgrade must still be there"
            }

            // Every value, not just its presence. A migration that rebuilt the
            // table and mis-ordered the columns would still return a row.
            assertEquals("svc-dash", trip.serviceId)
            assertEquals("COMPLETED", trip.status)
            assertEquals(1_764_000_000_000L, trip.offeredAt)
            assertEquals(825L, trip.offeredPayCents)
            assertEquals(4_200L, trip.offeredMilliMiles)
            assertEquals(1_764_000_060_000L, trip.acceptedAt)
            assertEquals(1_764_000_120_000L, trip.startedAt)
            assertEquals(1_764_001_920_000L, trip.completedAt)
            assertEquals(275L, trip.basePayCents)
            assertEquals(600L, trip.tipsCents)
            assertNull(trip.incentivesCents)
            assertEquals(2_100L, trip.pickupMilliMiles)
            assertEquals(5_800L, trip.actualMilliMiles)
            assertEquals(1_800L, trip.returnMilliMiles)
            assertEquals("veh-1", trip.vehicleId)
            assertEquals("shift-fri", trip.shiftId)
            assertEquals("Recorded before the upgrade", trip.notes)
            assertNull(trip.deletedAt)

            // The new columns read back as "not recorded", which is the truth
            // about a trip taken before the app could record it.
            assertNull("an old trip did no shopping anybody wrote down", trip.shoppingStartedAt)
            assertNull(trip.itemCount)

            assertEquals(
                "the file should now say it is the current version",
                DriverLedgerDatabase.VERSION,
                database.openHelper.writableDatabase.version,
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun `after migrating, the shopping columns and the recordings table both work`() = runBlocking {
        writeAnOldDatabase(1)

        val database = room()
        try {
            val before = database.trips().byId(oldTripId)!!
            database.trips().upsert(
                before.copy(
                    shoppingStartedAt = 1_764_000_300_000L,
                    itemCount = 34,
                )
            )
            val after = database.trips().byId(oldTripId)!!
            assertEquals(1_764_000_300_000L, after.shoppingStartedAt)
            assertEquals(34, after.itemCount)

            // The table the migration created has to accept a row, which is a
            // different claim from the table existing.
            database.driveRecordings().upsert(
                DriveRecordingEntity(
                    id = "rec-1",
                    startedAt = 1_764_000_300_000L,
                    endedAt = 1_764_000_900_000L,
                    milliMiles = 6_214L,
                    countedFixes = 400,
                    discardedFixes = 12,
                    doubtful = false,
                    tripId = oldTripId,
                    leg = "DELIVERY",
                    shiftId = "shift-fri",
                    createdAt = 1_764_000_900_000L,
                )
            )
            val recordings = database.driveRecordings().forTrip(oldTripId)
            assertEquals(1, recordings.size)
            assertEquals(6_214L, recordings.single().milliMiles)
        } finally {
            database.close()
        }
    }

    @Test
    fun `the migrated database carries the indices the new table is supposed to have`() {
        writeAnOldDatabase(1)

        val database = room()
        val found = mutableListOf<String>()
        try {
            database.openHelper.writableDatabase.query(
                "SELECT name FROM sqlite_master WHERE type = 'index' " +
                    "AND tbl_name = 'drive_recordings'"
            ).use { cursor ->
                while (cursor.moveToNext()) found.add(cursor.getString(0))
            }
        } finally {
            database.close()
        }

        // Without these, every lookup of a trip's recordings is a table scan.
        listOf(
            "index_drive_recordings_trip_id",
            "index_drive_recordings_shift_id",
            "index_drive_recordings_started_at",
        ).forEach { index ->
            assertTrue("no $index after migrating; found $found", index in found)
        }
    }

    @Test
    fun `a database created fresh at version 2 needs no migration and holds the same shape`() =
        runBlocking {
            // The other half of the promise: a driver installing for the first
            // time must end up with exactly what a migrated driver has.
            val freshShape = openAndReadShape()
            assertEquals(DriverLedgerDatabase.VERSION, freshVersion)

            clearUp()
            writeAnOldDatabase(1)
            val migrated = openAndReadShape()

            assertEquals(
                "a migrated database and a fresh one must be indistinguishable",
                freshShape,
                migrated,
            )
        }

    private var freshVersion: Int = 0

    /** Opens, reads the shape, closes. */
    private fun openAndReadShape(): Set<String> {
        val database = room()
        return try {
            freshVersion = database.openHelper.writableDatabase.version
            shapeOf(database)
        } finally {
            database.close()
        }
    }

    @Test
    fun `a version 2 database gains the tank column and keeps its vehicles`() = runBlocking {
        writeAnOldDatabase(2)

        // A vehicle as schema 2 would have written it: no tank column to
        // write into, because there was none.
        SQLiteDatabase.openOrCreateDatabase(file(), null).use { raw ->
            val car = ContentValues().apply {
                put("id", "veh-1")
                put("label", "The hatchback")
                put("fuel_unit", "GALLONS")
                put("nominal_milli_mpg", 31_000L)
                put("is_default", 1)
                put("active", 1)
            }
            assertTrue("the version 2 vehicle should insert", raw.insert("vehicles", null, car) > 0)
            assertEquals(2, raw.version)
        }

        val database = room()
        try {
            val car = requireNotNull(database.vehicles().byId("veh-1")) {
                "the vehicle written before the upgrade must still be there"
            }
            assertEquals("The hatchback", car.label)
            assertEquals("GALLONS", car.fuelUnit)
            assertEquals(31_000L, car.nominalMilliMpg)
            assertTrue(car.isDefault)
            assertTrue(car.active)
            assertNull("a car from before the column existed has no tank size", car.tankMilliUnits)

            // And the new column works afterwards.
            database.vehicles().upsert(car.copy(tankMilliUnits = 18_800L))
            assertEquals(18_800L, database.vehicles().byId("veh-1")?.tankMilliUnits)

            assertEquals(
                DriverLedgerDatabase.VERSION,
                database.openHelper.writableDatabase.version,
            )
        } finally {
            database.close()
        }
    }

    @Test
    fun `every version the app has ever written migrates to the current one`() = runBlocking {
        // Not just the newest hop. A driver who skipped a build upgrades
        // across more than one step at once, and the only way to know that
        // works is to do it.
        val shapes = mutableMapOf<Int, Set<String>>()
        for (version in 1 until DriverLedgerDatabase.VERSION) {
            clearUp()
            writeAnOldDatabase(version)
            val database = room()
            try {
                shapes[version] = shapeOf(database)
                assertEquals(
                    "version $version should have migrated all the way up",
                    DriverLedgerDatabase.VERSION,
                    database.openHelper.writableDatabase.version,
                )
                assertNotNull(
                    "the trip written at version $version must survive",
                    database.trips().byId(oldTripId),
                )
            } finally {
                database.close()
            }
        }

        clearUp()
        val fresh = openAndReadShape()
        shapes.forEach { (version, shape) ->
            assertEquals(
                "a database upgraded from version $version must match a fresh one",
                fresh,
                shape,
            )
        }
    }

    /** Every table and column in the database, as a set of "table.column". */
    private fun shapeOf(database: DriverLedgerDatabase): Set<String> {
        val db = database.openHelper.writableDatabase
        val tables = mutableListOf<String>()
        db.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' " +
                "AND name NOT LIKE 'sqlite_%' AND name NOT LIKE 'android_metadata'"
        ).use { cursor ->
            while (cursor.moveToNext()) tables.add(cursor.getString(0))
        }

        val shape = mutableSetOf<String>()
        tables.forEach { table ->
            db.query("PRAGMA table_info(`$table`)").use { cursor ->
                val nameColumn = cursor.getColumnIndexOrThrow("name")
                val typeColumn = cursor.getColumnIndexOrThrow("type")
                val notNullColumn = cursor.getColumnIndexOrThrow("notnull")
                while (cursor.moveToNext()) {
                    shape.add(
                        table + "." + cursor.getString(nameColumn) +
                            " " + cursor.getString(typeColumn) +
                            if (cursor.getInt(notNullColumn) == 1) " NOT NULL" else ""
                    )
                }
            }
        }
        return shape
    }
}
