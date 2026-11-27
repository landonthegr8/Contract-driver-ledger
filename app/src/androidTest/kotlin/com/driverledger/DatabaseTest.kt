package com.driverledger

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.Ids
import com.driverledger.core.model.Trip
import com.driverledger.core.model.TripStatus
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.Gallons
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerGallon
import com.driverledger.core.store.LoadOutcome
import com.driverledger.data.DriverLedgerDatabase
import com.driverledger.data.LedgerRepository
import com.driverledger.data.SeedData
import com.driverledger.data.WriteOutcome
import com.driverledger.data.toEntity
import kotlinx.coroutines.flow.first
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
import java.time.Instant
import java.time.ZoneId

/**
 * Persistence, against a real SQLite database on a real device.
 *
 * Room is only worth trusting if the queries actually run, so these go through
 * the generated implementation rather than a stand-in. The in-memory database
 * is a genuine SQLite database; only the file is skipped.
 */
@RunWith(AndroidJUnit4::class)
class DatabaseTest {

    private lateinit var database: DriverLedgerDatabase
    private lateinit var repository: LedgerRepository

    private val now: Instant = Instant.parse("2026-11-13T23:06:00Z")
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

    private fun trip(
        id: String,
        status: TripStatus = TripStatus.COMPLETED,
        base: String = "4.00",
        tips: String = "6.00",
        actual: String = "10.0",
    ) = Trip(
        id = id,
        serviceId = "svc",
        status = status,
        offeredAt = now,
        offeredPay = Money.parse("8.00"),
        offeredMiles = Miles.parse("9.0"),
        acceptedAt = now.plusSeconds(60),
        startedAt = now.plusSeconds(120),
        completedAt = now.plusSeconds(1_920),
        basePay = Money.parse(base),
        tips = Money.parse(tips),
        actualMiles = Miles.parse(actual),
        vehicleId = "veh",
    )

    @Test
    fun savesAndReadsBackATrip() = runBlocking {
        database.vehicles().upsert(Vehicle(id = "veh", label = "Car", isDefault = true).toEntity())

        val saved = repository.saveTrip(trip("t1"))
        assertTrue(saved is WriteOutcome.Saved)

        val returned = repository.trip("t1")
        assertNotNull(returned)
        assertEquals(Money.parse("10.00"), returned!!.grossEarnings)
        assertEquals(Miles.parse("10.0"), returned.actualMiles)
    }

    @Test
    fun theLedgerFlowRecalculatesWhenSomethingChanges() = runBlocking {
        database.vehicles().upsert(Vehicle(id = "veh", label = "Car", isDefault = true).toEntity())
        repository.saveTrip(trip("t1"))

        val first = repository.observeLedger().first()
        assertTrue(first is LoadOutcome.Loaded)
        assertEquals(1, (first as LoadOutcome.Loaded).ledger.trips.size)

        repository.saveTrip(trip("t2"))
        val second = repository.observeLedger().first()
        assertEquals(2, (second as LoadOutcome.Loaded).ledger.trips.size)
    }

    @Test
    fun deletingATripHidesItAndUndoBringsItBack() = runBlocking {
        database.vehicles().upsert(Vehicle(id = "veh", label = "Car", isDefault = true).toEntity())
        repository.saveTrip(trip("t1"))

        val deleted = repository.deleteTrip("t1")
        assertTrue(deleted is WriteOutcome.Saved)

        // Out of the totals, but the row is still there for the undo.
        val afterDelete = repository.observeLedger().first() as LoadOutcome.Loaded
        assertTrue(afterDelete.ledger.trips.isEmpty())
        assertNotNull(repository.trip("t1"))

        (deleted as WriteOutcome.Saved).undo!!.invoke()

        val afterUndo = repository.observeLedger().first() as LoadOutcome.Loaded
        assertEquals(1, afterUndo.ledger.trips.size)
    }

    @Test
    fun purgingATripRemovesItForGood() = runBlocking {
        repository.saveTrip(trip("t1"))
        repository.purgeTrip("t1")
        assertNull(repository.trip("t1"))
    }

    @Test
    fun deletingATripGivesItsShareOfAStandingChargeBack() = runBlocking {
        database.vehicles().upsert(Vehicle(id = "veh", label = "Car", isDefault = true).toEntity())
        database.costRules().upsert(
            com.driverledger.core.model.CostRule.standing(
                id = "ins",
                label = "Insurance",
                amount = Money.parse("30.00"),
                period = com.driverledger.core.model.CostPeriod.MONTH,
            ).toEntity()
        )
        repository.saveTrip(trip("t1"))
        repository.saveTrip(trip("t2"))

        val before = (repository.observeLedger().first() as LoadOutcome.Loaded).ledger
        assertEquals(Money.parse("30.00"), before.overall().standingCharges)

        repository.deleteTrip("t2")

        val after = (repository.observeLedger().first() as LoadOutcome.Loaded).ledger
        // Still the whole charge, now carried by one trip.
        assertEquals(Money.parse("30.00"), after.overall().standingCharges)
        assertEquals(1, after.trips.size)
    }

    @Test
    fun fuelReceiptsMeasureEconomyOnceThereAreTwoFullTanks() = runBlocking {
        database.vehicles().upsert(Vehicle(id = "veh", label = "Car", isDefault = true).toEntity())

        repository.saveFuelPurchase(
            FuelPurchase(
                id = "f1",
                vehicleId = "veh",
                purchasedAt = now.minusSeconds(7 * 24 * 3_600),
                pricePerUnit = MoneyPerGallon.parse("3.00"),
                volume = Gallons.parse("9.0"),
                odometer = Miles.parse("1000.0"),
            )
        )
        val oneReceipt = (repository.observeLedger().first() as LoadOutcome.Loaded).ledger
        assertNull(oneReceipt.fuelModels["veh"]?.rollingEfficiency)

        repository.saveFuelPurchase(
            FuelPurchase(
                id = "f2",
                vehicleId = "veh",
                purchasedAt = now,
                pricePerUnit = MoneyPerGallon.parse("3.20"),
                volume = Gallons.parse("10.0"),
                odometer = Miles.parse("1310.0"),
            )
        )
        val twoReceipts = (repository.observeLedger().first() as LoadOutcome.Loaded).ledger
        val model = twoReceipts.fuelModels["veh"]
        assertNotNull(model?.rollingEfficiency)
        // 310 miles on 10 gallons.
        assertEquals("31.000", model!!.rollingEfficiency!!.toBigDecimal().toPlainString())
    }

    @Test
    fun aShiftStartsAndEndsAndClosesAnyStaleOne() = runBlocking {
        repository.startShift("Friday", "veh")
        assertNotNull(repository.observeOpenShift().first())

        // Starting again must not leave two shifts running.
        repository.startShift("Saturday", "veh")
        assertEquals(2, database.shifts().all().size)
        assertEquals(1, database.shifts().all().count { it.endedAt == null })

        repository.endOpenShift()
        assertNull(repository.observeOpenShift().first())

        // And ending when nothing is running is refused rather than crashing.
        assertTrue(repository.endOpenShift() is WriteOutcome.Refused)
    }

    @Test
    fun aNewServiceNameIsCreatedOnceAndThenReused() = runBlocking {
        val first = repository.serviceIdFor("Local Courier Co")
        val second = repository.serviceIdFor("local courier co")
        assertEquals(first, second)
        assertEquals(1, database.services().all().count { !it.builtIn })
    }

    @Test
    fun theFirstRunSeedIsWrittenOnceAndNeverForcedBack() = runBlocking {
        SeedData.install(database)
        val services = database.services().count()
        val rules = database.costRules().count()
        assertTrue(services > 0)
        assertTrue(rules > 0)

        // A driver deletes a starting cost; running the seed again must not
        // put it back.
        database.costRules().purge("seed-maintenance")
        SeedData.install(database)
        assertNull(database.costRules().all().firstOrNull { it.id == "seed-maintenance" })
    }

    @Test
    fun deletingEverythingLeavesTheConfigurationAlone() = runBlocking {
        SeedData.install(database)
        repository.saveTrip(trip("t1"))

        repository.deleteAllRecords()

        assertEquals(0, database.trips().liveCount())
        assertTrue(database.services().count() > 0)
        assertTrue(database.vehicles().count() > 0)
        assertTrue(database.costRules().count() > 0)
    }

    @Test
    fun aRefusedWriteChangesNothing() = runBlocking {
        val before = database.trips().all().size
        val outcome = repository.deleteTrip("does-not-exist")
        assertTrue(outcome is WriteOutcome.Refused)
        assertEquals(before, database.trips().all().size)
    }

    @Test
    fun readingAfterTheDatabaseIsClosedIsReportedNotCrashed() = runBlocking {
        repository.saveTrip(trip("t1"))
        database.close()

        // A closed database is the realistic shape of "storage failed".
        val outcome = try {
            repository.snapshot()
            null
        } catch (failure: Throwable) {
            failure
        }
        assertNotNull("reading a closed database must fail loudly", outcome)
        assertFalse(
            "and must not be silently treated as an empty ledger",
            outcome is NullPointerException,
        )
    }
}
