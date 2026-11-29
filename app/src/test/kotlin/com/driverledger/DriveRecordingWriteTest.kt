package com.driverledger

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.driverledger.core.money.Miles
import com.driverledger.core.track.DriveMeasurement
import com.driverledger.core.track.FixVerdict
import com.driverledger.data.DriverLedgerDatabase
import com.driverledger.data.LedgerRepository
import com.driverledger.data.WriteOutcome
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.ZoneId

/**
 * What gets written down when a drive is measured — and what must never be.
 *
 * These go through a real in-memory Room database, so the queries, the column
 * names and the schema 2 table all have to actually exist. Compiling is not
 * enough: a `DELETE FROM drive_recordings WHERE ...` with a wrong column name
 * compiles and fails at runtime.
 */
@RunWith(RobolectricTestRunner::class)
class DriveRecordingWriteTest {

    private lateinit var database: DriverLedgerDatabase
    private lateinit var repository: LedgerRepository

    private val now: Instant = Instant.parse("2026-11-28T19:00:00Z")

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DriverLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LedgerRepository(
            database = database,
            zone = { ZoneId.of("America/Denver") },
            clock = { now },
        )
    }

    @After
    fun close() {
        database.close()
    }

    private fun measurement(
        miles: String,
        counted: Int = 400,
        discarded: Int = 12,
    ) = DriveMeasurement(
        miles = Miles.parse(miles),
        countedFixes = counted,
        rejected = mapOf(FixVerdict.HELD_STILL to discarded),
        firstAtMillis = now.toEpochMilli(),
        lastAtMillis = now.plusSeconds(600).toEpochMilli(),
    )

    @Test
    fun `a measured drive is written down with its counts and its doubt`() = runBlocking {
        val saved = repository.recordMeasuredDrive(
            tripId = "t1",
            leg = "DELIVERY",
            measurement = measurement("6.214"),
            startedAtMillis = now.toEpochMilli(),
        )
        assertTrue("$saved", saved is WriteOutcome.Saved)

        val rows = database.driveRecordings().forTrip("t1")
        assertEquals(1, rows.size)
        val row = rows.single()
        assertEquals(6_214L, row.milliMiles)
        assertEquals(400, row.countedFixes)
        assertEquals(12, row.discardedFixes)
        assertFalse("400 counted against 12 thrown away is not doubtful", row.doubtful)
        assertEquals("DELIVERY", row.leg)
        assertEquals(600_000L, row.endedAt - row.startedAt)
    }

    @Test
    fun `a measurement that threw away more than it kept is marked doubtful`() = runBlocking {
        repository.recordMeasuredDrive(
            tripId = "t1",
            leg = "PICKUP",
            measurement = measurement("0.412", counted = 3, discarded = 40),
            startedAtMillis = now.toEpochMilli(),
        )
        assertTrue(
            "the driver has to be able to see afterwards that this one was poor",
            database.driveRecordings().forTrip("t1").single().doubtful,
        )
    }

    @Test
    fun `recording a leg again replaces the note rather than adding a second`() = runBlocking {
        // Stopping too early and doing it again is going to happen. The trip
        // keeps one figure, so it can only have come from one measurement.
        repository.recordMeasuredDrive(
            tripId = "t1",
            leg = "PICKUP",
            measurement = measurement("1.000"),
            startedAtMillis = now.toEpochMilli(),
        )
        repository.recordMeasuredDrive(
            tripId = "t1",
            leg = "PICKUP",
            measurement = measurement("3.500"),
            startedAtMillis = now.toEpochMilli(),
        )

        val rows = database.driveRecordings().forTrip("t1")
        assertEquals("one leg, one note", 1, rows.size)
        assertEquals(3_500L, rows.single().milliMiles)
    }

    @Test
    fun `the other legs of the same trip are left alone`() = runBlocking {
        repository.recordMeasuredDrive(
            tripId = "t1",
            leg = "PICKUP",
            measurement = measurement("2.100"),
            startedAtMillis = now.toEpochMilli(),
        )
        repository.recordMeasuredDrive(
            tripId = "t1",
            leg = "DELIVERY",
            measurement = measurement("7.400"),
            startedAtMillis = now.toEpochMilli(),
        )
        repository.recordMeasuredDrive(
            tripId = "t1",
            leg = "PICKUP",
            measurement = measurement("2.600"),
            startedAtMillis = now.toEpochMilli(),
        )

        val legs = repository.measuredLegs("t1")
        assertEquals(2, legs.size)
        assertEquals(Miles.parse("2.600"), legs["PICKUP"])
        assertEquals(Miles.parse("7.400"), legs["DELIVERY"])
    }

    @Test
    fun `a trip with nothing measured reports nothing measured`() = runBlocking {
        repository.recordMeasuredDrive(
            tripId = "t1",
            leg = "PICKUP",
            measurement = measurement("2.100"),
            startedAtMillis = now.toEpochMilli(),
        )
        assertEquals(emptyMap<String, Miles>(), repository.measuredLegs("t2"))
    }

    /**
     * The promise, checked against the database rather than against a comment.
     *
     * The app reads GPS. The only thing standing between that and a record of
     * everywhere the driver has been is that there is nowhere to put one — so
     * this walks every table in the schema and fails if any column is named
     * like somewhere on the earth. A future column called `latitude` fails
     * here, and so does one called `last_position`, before it can ever reach a
     * phone.
     */
    @Test
    fun `no table in this database has anywhere to store a position`() {
        val forbidden = listOf(
            "lat", "lon", "lng", "coord", "position", "gps", "geo", "bearing", "altitude",
        )

        val tables = mutableListOf<String>()
        database.query(
            "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' " +
                "AND name NOT LIKE 'android_metadata' AND name NOT LIKE 'room_master_table'",
            null,
        ).use { cursor ->
            while (cursor.moveToNext()) tables.add(cursor.getString(0))
        }
        assertTrue("the schema should have tables to check", tables.size >= 6)
        assertTrue(
            "drive_recordings is the table this is really about",
            tables.contains("drive_recordings"),
        )

        val offending = mutableListOf<String>()
        tables.forEach { table ->
            database.query("PRAGMA table_info(`$table`)", null).use { cursor ->
                val nameColumn = cursor.getColumnIndexOrThrow("name")
                while (cursor.moveToNext()) {
                    val column = cursor.getString(nameColumn).lowercase()
                    if (forbidden.any { column.contains(it) }) offending.add("$table.$column")
                }
            }
        }
        assertEquals(
            "nothing in this app may store where the driver was: $offending",
            emptyList<String>(),
            offending,
        )
    }
}
