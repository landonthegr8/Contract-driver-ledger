package com.driverledger

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.driverledger.core.model.DeliveryService
import com.driverledger.core.model.Trip
import com.driverledger.core.model.TripStatus
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.data.DriverLedgerDatabase
import com.driverledger.data.LedgerRepository
import com.driverledger.data.WriteOutcome
import com.driverledger.data.toEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * Writes, undo, and the import's service naming — against a real database.
 *
 * These run on an ordinary machine under Robolectric, so they run in CI on
 * every change, which the instrumentation tests in `app/src/androidTest` do
 * not: those need a device or an emulator. The database is a genuine in-memory
 * SQLite database going through Room's generated queries, so a wrong column
 * name or a missing query fails here rather than on a phone.
 *
 * Everything below was written to cover code that a review found had never
 * executed anywhere: the undo for a deleted shift, which had no restore query
 * at all until now, and `ServiceNaming` and `saveImport`, which were added to
 * get the CSV import to compile and had never been run.
 */
@RunWith(RobolectricTestRunner::class)
class RepositoryWriteTest {

    private lateinit var database: DriverLedgerDatabase
    private lateinit var repository: LedgerRepository

    private val now: Instant = Instant.parse("2026-11-28T02:00:00Z")
    private val zone: ZoneId = ZoneId.of("America/Denver")

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DriverLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LedgerRepository(
            database = database,
            zone = { zone },
            clock = { now },
        )
    }

    @After
    fun close() {
        database.close()
    }

    private fun trip(id: String, serviceId: String = "svc") = Trip(
        id = id,
        serviceId = serviceId,
        status = TripStatus.COMPLETED,
        offeredAt = now,
        offeredPay = Money.parse("8.00"),
        offeredMiles = Miles.parse("9.0"),
        acceptedAt = now.plusSeconds(60),
        startedAt = now.plusSeconds(120),
        completedAt = now.plusSeconds(1_920),
        basePay = Money.parse("4.00"),
        tips = Money.parse("6.00"),
        actualMiles = Miles.parse("10.0"),
        vehicleId = "veh",
    )

    // ---- undo ---------------------------------------------------------------

    @Test
    fun `a deleted trip comes back, and the undo says so`() = runBlocking {
        repository.saveTrip(trip("t1"))

        val deleted = repository.deleteTrip("t1")
        assertTrue("delete should succeed", deleted is WriteOutcome.Saved)
        val undo = (deleted as WriteOutcome.Saved).undo
        assertNotNull("a deleted trip must offer an undo", undo)
        assertNotNull("the row must still be there, soft deleted", database.trips().byId("t1"))

        val undone = undo!!()
        assertTrue("undo should report success, not silence", undone is WriteOutcome.Saved)
        assertNull(
            "the trip should no longer be marked deleted",
            database.trips().byId("t1")?.deletedAt,
        )
    }

    @Test
    fun `a deleted shift comes back too`() = runBlocking {
        repository.startShift(label = "Friday night", vehicleId = null)
        val shiftId = database.shifts().openShift()?.id
        assertNotNull("starting a shift should leave one open", shiftId)

        val deleted = repository.deleteShift(shiftId!!)
        assertTrue(deleted is WriteOutcome.Saved)
        val undo = (deleted as WriteOutcome.Saved).undo
        assertNotNull("a deleted shift must offer an undo, like a trip does", undo)

        val undone = undo!!()
        assertTrue(undone is WriteOutcome.Saved)
        assertNull(
            "the shift should be restored",
            database.shifts().byId(shiftId)?.deletedAt,
        )
    }

    @Test
    fun `deleting something that is not there is refused, not reported as done`() = runBlocking {
        val outcome = repository.deleteShift("no-such-shift")
        assertTrue("a missing shift must be refused: $outcome", outcome is WriteOutcome.Refused)
    }

    @Test
    fun `undo after the record was removed for good is refused rather than thrown`() = runBlocking {
        repository.saveTrip(trip("t2"))
        val deleted = repository.deleteTrip("t2") as WriteOutcome.Saved
        repository.purgeTrip("t2")

        // The row is gone, so there is nothing to restore. This used to be an
        // unguarded DAO call whose failure would surface inside the snackbar's
        // coroutine; now it reports like any other write.
        val undone = deleted.undo!!()
        assertTrue("undo of a purged trip must be refused: $undone", undone is WriteOutcome.Refused)
        assertNull(database.trips().byId("t2"))
    }

    // ---- the import's service naming ---------------------------------------

    @Test
    fun `a name already in use keeps its id, ignoring case and spaces`() = runBlocking {
        database.services().upsert(
            DeliveryService(id = "svc-courier", name = "Local Courier Co").toEntity()
        )

        val naming = repository.serviceNaming()
        assertEquals("svc-courier", naming.idFor("  local COURIER co "))
        assertEquals(
            "an existing name must not be reported as new",
            emptyList<DeliveryService>(),
            naming.newServices,
        )
    }

    @Test
    fun `a new name is minted once and written only when the import is saved`() = runBlocking {
        val naming = repository.serviceNaming()
        val first = naming.idFor("Wheelhouse Delivery")
        val again = naming.idFor("wheelhouse delivery")
        assertEquals("the same name twice must mint one id, not two", first, again)
        assertEquals(1, naming.newServices.size)

        // Nothing is written by naming alone: looking at a file and backing
        // out must not leave a service behind.
        assertEquals(0, database.services().count())

        val saved = repository.saveImport(naming.newServices, listOf(trip("t3", first)))
        assertTrue("$saved", saved is WriteOutcome.Saved)
        assertEquals(1, database.services().count())
        assertEquals("Wheelhouse Delivery", database.services().byName("wheelhouse delivery")?.name)
        assertEquals(first, database.trips().byId("t3")?.serviceId)
    }

    // ---- platforms ----------------------------------------------------------

    @Test
    fun `a platform can be added and is then offered for a new trip`() = runBlocking {
        val added = repository.saveService(
            DeliveryService(id = "svc-new", name = "Local Co-op Runs")
        )
        assertTrue("$added", added is WriteOutcome.Saved)
        assertEquals("Local Co-op Runs", database.services().byId("svc-new")?.name)
        assertTrue(
            "a new platform must be offered when recording a trip",
            repository.services().any { it.id == "svc-new" && it.active },
        )
    }

    @Test
    fun `renaming a platform keeps every trip already recorded for it`() = runBlocking {
        // The case this exists for: an imported file spelled it wrong.
        database.services().upsert(DeliveryService(id = "svc-a", name = "DoorDsah").toEntity())
        repository.saveTrip(trip("t9", serviceId = "svc-a"))

        val renamed = repository.saveService(
            DeliveryService(id = "svc-a", name = "DoorDash")
        )
        assertTrue("$renamed", renamed is WriteOutcome.Saved)

        assertEquals("DoorDash", database.services().byId("svc-a")?.name)
        assertEquals(
            "the trip must still point at the same platform, so no figure moves",
            "svc-a",
            database.trips().byId("t9")?.serviceId,
        )
    }

    @Test
    fun `a name another platform already uses is refused, ignoring case`() = runBlocking {
        database.services().upsert(DeliveryService(id = "svc-a", name = "DoorDash").toEntity())
        database.services().upsert(DeliveryService(id = "svc-b", name = "Spark Driver").toEntity())

        val clash = repository.saveService(
            DeliveryService(id = "svc-b", name = "doordash")
        )
        assertTrue("two platforms must not share a name: $clash", clash is WriteOutcome.Refused)
        assertEquals(
            "the refused rename must not have been written",
            "Spark Driver",
            database.services().byId("svc-b")?.name,
        )
    }

    @Test
    fun `renaming a platform to its own name in different case is allowed`() = runBlocking {
        database.services().upsert(DeliveryService(id = "svc-a", name = "doordash").toEntity())
        val fixed = repository.saveService(DeliveryService(id = "svc-a", name = "DoorDash"))
        assertTrue("$fixed", fixed is WriteOutcome.Saved)
        assertEquals("DoorDash", database.services().byId("svc-a")?.name)
    }

    @Test
    fun `turning a platform off takes it off new trips and keeps its history`() = runBlocking {
        database.services().upsert(DeliveryService(id = "svc-a", name = "Gone Quiet").toEntity())
        repository.saveTrip(trip("t10", serviceId = "svc-a"))

        val off = repository.saveService(
            DeliveryService(id = "svc-a", name = "Gone Quiet", active = false)
        )
        assertTrue("$off", off is WriteOutcome.Saved)

        assertFalse(
            "a platform turned off must not be offered on a new trip",
            repository.services().first { it.id == "svc-a" }.active,
        )
        assertEquals(
            "turning it off must not touch the trips recorded for it",
            "svc-a",
            database.trips().byId("t10")?.serviceId,
        )
    }

    // ---- shifts -------------------------------------------------------------

    @Test
    fun `starting a shift while one is running closes the old one and says it did`() = runBlocking {
        repository.startShift(label = "First", vehicleId = null)
        val firstId = database.shifts().openShift()!!.id

        val second = repository.startShift(label = "Second", vehicleId = null)
        assertTrue("$second", second is WriteOutcome.Saved)
        val message = (second as WriteOutcome.Saved).message
        assertTrue(
            "the driver must be told a running shift was ended: $message",
            message.contains("previous shift", ignoreCase = true),
        )

        assertNotNull("the old shift must be closed", database.shifts().byId(firstId)?.endedAt)
        assertEquals(
            "exactly one shift should be open",
            "Second",
            database.shifts().openShift()?.label,
        )
    }

    @Test
    fun `wiping every record leaves the services and vehicles alone`() = runBlocking {
        database.services().upsert(DeliveryService(id = "svc", name = "Something").toEntity())
        repository.saveTrip(trip("t4"))
        repository.startShift(label = "Shift", vehicleId = null)

        val wiped = repository.deleteAllRecords()
        assertTrue(wiped is WriteOutcome.Saved)
        assertEquals(0, database.trips().all().size)
        assertEquals(0, database.shifts().all().size)
        assertEquals(
            "deleting records must not delete the driver's configured services",
            1,
            database.services().count(),
        )
    }
}
