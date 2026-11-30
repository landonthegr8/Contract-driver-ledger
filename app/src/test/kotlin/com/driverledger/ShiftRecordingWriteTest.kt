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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.time.ZoneId

/**
 * Carving a shift's running mileage up between its trips, against a real
 * database.
 *
 * `ShiftRecordingTest` in :core proves the arithmetic. This proves the half
 * that arithmetic cannot: that the two writes — giving miles to a trip and
 * taking them off the shift — happen together or not at all, and that the
 * running total is on disk rather than in memory, so a service the system
 * kills at hour nine does not take nine hours of mileage with it.
 */
@RunWith(RobolectricTestRunner::class)
class ShiftRecordingWriteTest {

    private lateinit var database: DriverLedgerDatabase
    private lateinit var repository: LedgerRepository

    private val now: Instant = Instant.parse("2026-11-30T01:00:00Z")
    private val shiftId = "shift-1"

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

    private fun measurement(counted: Int = 300, discarded: Int = 9) = DriveMeasurement(
        miles = Miles.ZERO,
        countedFixes = counted,
        rejected = mapOf(FixVerdict.HELD_STILL to discarded),
        firstAtMillis = now.toEpochMilli(),
        lastAtMillis = now.plusSeconds(600).toEpochMilli(),
    )

    /** More distance measured since the last time anything was written down. */
    private suspend fun drove(miles: String) {
        repository.addShiftMiles(shiftId, Miles.parse(miles), measurement())
    }

    @Test
    fun `a shift that is not being recorded has nothing to give`() = runBlocking {
        assertEquals(Miles.ZERO, repository.unclaimedShiftMiles(shiftId))
        val refused = repository.claimShiftMiles(shiftId, "t1", "PICKUP", Miles.parse("3.0"))
        assertTrue("$refused", refused is WriteOutcome.Refused)
    }

    @Test
    fun `beginning a recording starts it at nothing`() = runBlocking {
        val begun = repository.beginShiftRecording(shiftId)
        assertTrue("$begun", begun is WriteOutcome.Saved)
        assertEquals(Miles.ZERO, repository.unclaimedShiftMiles(shiftId))
        assertNotNull(database.driveRecordings().openShiftRecording(shiftId))
    }

    @Test
    fun `the running total is on disk, not in memory`() = runBlocking {
        // The whole reason this is a row rather than a field on an object.
        repository.beginShiftRecording(shiftId)
        drove("9.000")

        val row = database.driveRecordings().openShiftRecording(shiftId)
        assertEquals(9_000L, row?.milliMiles)
        assertEquals(Miles.parse("9.0"), repository.unclaimedShiftMiles(shiftId))
    }

    @Test
    fun `a trip takes part of the run and the shift keeps the rest`() = runBlocking {
        // Drove 9.0 heading out, accepted an offer 6.4 in.
        repository.beginShiftRecording(shiftId)
        drove("9.000")

        val claimed = repository.claimShiftMiles(shiftId, "t1", "PICKUP", Miles.parse("6.4"))
        assertTrue("$claimed", claimed is WriteOutcome.Saved)
        assertTrue(
            "the driver should be told how much was used: " +
                (claimed as WriteOutcome.Saved).message,
            claimed.message.contains("6.4"),
        )

        val onTheTrip = database.driveRecordings().forTrip("t1").single()
        assertEquals(6_400L, onTheTrip.milliMiles)
        assertEquals("PICKUP", onTheTrip.leg)
        assertEquals(shiftId, onTheTrip.shiftId)

        assertEquals(
            Miles.parse("2.6"),
            repository.unclaimedShiftMiles(shiftId),
            // If this were 9.0 the miles would be counted twice; if it were
            // 0 they would be lost.
        )
    }

    @Test
    fun `the same mile is never handed out twice`() = runBlocking {
        repository.beginShiftRecording(shiftId)
        drove("10.000")

        repository.claimShiftMiles(shiftId, "t1", "PICKUP", Miles.parse("7.0"))
        repository.claimShiftMiles(shiftId, "t2", "PICKUP", Miles.parse("7.0"))

        val first = database.driveRecordings().forTrip("t1").single().milliMiles
        val second = database.driveRecordings().forTrip("t2").single().milliMiles
        assertEquals("the second trip could only take what was left", 3_000L, second)
        assertEquals(
            "the two trips together can never exceed what was driven",
            10_000L,
            first + second,
        )
        assertEquals(Miles.ZERO, repository.unclaimedShiftMiles(shiftId))
    }

    @Test
    fun `asking for more than was driven takes what there is`() = runBlocking {
        repository.beginShiftRecording(shiftId)
        drove("4.000")

        val claimed = repository.claimShiftMiles(shiftId, "t1", "DELIVERY", Miles.parse("50.0"))
        assertTrue("$claimed", claimed is WriteOutcome.Saved)
        assertEquals(4_000L, database.driveRecordings().forTrip("t1").single().milliMiles)
        assertEquals(Miles.ZERO, repository.unclaimedShiftMiles(shiftId))
    }

    @Test
    fun `claiming when nothing has been measured yet is refused, not recorded as zero`() =
        runBlocking {
            repository.beginShiftRecording(shiftId)
            val refused = repository.claimShiftMiles(shiftId, "t1", "PICKUP", Miles.parse("5.0"))
            assertTrue("$refused", refused is WriteOutcome.Refused)
            assertTrue(
                "no empty row may be left on the trip",
                database.driveRecordings().forTrip("t1").isEmpty(),
            )
        }

    @Test
    fun `recording carries on after a claim and the new miles are claimable`() = runBlocking {
        // The point of the whole design: the driver is still driving.
        repository.beginShiftRecording(shiftId)
        drove("6.400")
        repository.claimShiftMiles(shiftId, "t1", "PICKUP", Miles.parse("6.4"))
        assertEquals(Miles.ZERO, repository.unclaimedShiftMiles(shiftId))

        // Adding, not setting: the claim above stays taken.
        drove("7.100")
        assertEquals(Miles.parse("7.1"), repository.unclaimedShiftMiles(shiftId))

        repository.claimShiftMiles(shiftId, "t1", "DELIVERY", Miles.parse("7.1"))
        val legs = repository.measuredLegs("t1")
        assertEquals(Miles.parse("6.4"), legs["PICKUP"])
        assertEquals(Miles.parse("7.1"), legs["DELIVERY"])
        assertEquals(Miles.ZERO, repository.unclaimedShiftMiles(shiftId))
    }

    @Test
    fun `re-claiming the same leg replaces it rather than adding a second`() = runBlocking {
        repository.beginShiftRecording(shiftId)
        drove("5.000")
        repository.claimShiftMiles(shiftId, "t1", "PICKUP", Miles.parse("2.0"))
        repository.claimShiftMiles(shiftId, "t1", "PICKUP", Miles.parse("3.0"))

        val rows = database.driveRecordings().forTrip("t1")
        assertEquals("one leg, one row", 1, rows.size)
        assertEquals(3_000L, rows.single().milliMiles)
    }

    @Test
    fun `beginning a recording twice does not leave two running rows`() = runBlocking {
        repository.beginShiftRecording(shiftId)
        drove("5.000")
        repository.beginShiftRecording(shiftId)

        assertEquals(
            "a second start must replace the first, not sit beside it",
            1,
            database.driveRecordings().all().count { it.shiftId == shiftId && it.tripId == null },
        )
        assertEquals(Miles.ZERO, repository.unclaimedShiftMiles(shiftId))
    }

    @Test
    fun `measured distance adds up rather than overwriting`() = runBlocking {
        repository.beginShiftRecording(shiftId)
        drove("2.000")
        drove("3.000")
        drove("1.500")
        assertEquals(Miles.parse("6.5"), repository.unclaimedShiftMiles(shiftId))
    }

    @Test
    fun `a claim is not undone by the next thing the recorder writes`() = runBlocking {
        // The reason this is an add and not a set. If the recorder wrote its
        // own running total over the top, the claimed miles would come back
        // and be handed out a second time.
        repository.beginShiftRecording(shiftId)
        drove("10.000")
        repository.claimShiftMiles(shiftId, "t1", "PICKUP", Miles.parse("6.0"))
        assertEquals(Miles.parse("4.0"), repository.unclaimedShiftMiles(shiftId))

        drove("1.000")
        assertEquals(
            "the claimed six miles must not reappear",
            Miles.parse("5.0"),
            repository.unclaimedShiftMiles(shiftId),
        )
    }

    @Test
    fun `a recording cannot go backwards`() = runBlocking {
        repository.beginShiftRecording(shiftId)
        drove("5.000")
        val refused = repository.addShiftMiles(shiftId, Miles.parse("-1.0"), measurement())
        assertTrue("$refused", refused is WriteOutcome.Refused)
        assertEquals(Miles.parse("5.0"), repository.unclaimedShiftMiles(shiftId))
    }

    @Test
    fun `what is already written down survives the recorder starting again`() = runBlocking {
        // A service the system kills loses whatever it had in memory. It must
        // not lose what was already on disk, and when it comes back its own
        // total starts at nothing -- which is exactly why this adds.
        repository.beginShiftRecording(shiftId)
        drove("8.000")
        drove("3.000")
        // ... killed here; the recorder restarts and measures afresh ...
        drove("2.000")
        assertEquals(
            "eleven miles were already safe on disk",
            Miles.parse("13.0"),
            repository.unclaimedShiftMiles(shiftId),
        )
    }

    @Test
    fun `the shift's row is never mistaken for a trip's`() = runBlocking {
        repository.beginShiftRecording(shiftId)
        drove("8.000")
        repository.claimShiftMiles(shiftId, "t1", "PICKUP", Miles.parse("3.0"))

        // measuredLegs is what the export reads. The shift's own running row
        // has no leg and no trip, and must never turn up as one.
        assertEquals(1, repository.measuredLegs("t1").size)
        assertEquals(
            "a shift id is not a trip id",
            emptyMap<String, Miles>(),
            repository.measuredLegs(shiftId),
        )
        assertNull(
            "the running row carries no leg",
            database.driveRecordings().openShiftRecording(shiftId)?.leg,
        )
    }

    @Test
    fun `nothing here stores a position`() = runBlocking {
        // The promise holds for shift-long recording too, and this is the
        // path that runs for twelve hours rather than ten minutes.
        repository.beginShiftRecording(shiftId)
        drove("8.000")
        repository.claimShiftMiles(shiftId, "t1", "PICKUP", Miles.parse("3.0"))

        val forbidden = listOf("lat", "lon", "lng", "coord", "position", "gps", "geo")
        val columns = mutableListOf<String>()
        database.query("PRAGMA table_info(`drive_recordings`)", null).use { cursor ->
            val name = cursor.getColumnIndexOrThrow("name")
            while (cursor.moveToNext()) columns.add(cursor.getString(name).lowercase())
        }
        assertEquals(
            "nothing in this table may say where the driver was: $columns",
            emptyList<String>(),
            columns.filter { column -> forbidden.any { column.contains(it) } },
        )
    }
}
