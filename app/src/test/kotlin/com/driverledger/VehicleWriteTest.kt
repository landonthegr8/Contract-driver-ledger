package com.driverledger

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.driverledger.core.model.FuelUnit
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.FuelEfficiency
import com.driverledger.data.DriverLedgerDatabase
import com.driverledger.data.LedgerRepository
import com.driverledger.data.WriteOutcome
import com.driverledger.data.toEntity
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.math.BigDecimal
import java.time.Instant
import java.time.ZoneId

/**
 * The two things about a vehicle list that must always be true.
 *
 * Exactly one vehicle is the default, and no two vehicles share a name. Both
 * are kept in the repository rather than in the form, because a form is one
 * caller: the import, a future screen, or a seeded install can all write a
 * vehicle, and a rule that lives in a dialog does not apply to any of them.
 *
 * `saveVehicle` existed before this screen did and was called from nowhere at
 * all, so none of the code below had ever run.
 */
@RunWith(RobolectricTestRunner::class)
class VehicleWriteTest {

    private lateinit var database: DriverLedgerDatabase
    private lateinit var repository: LedgerRepository

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DriverLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LedgerRepository(
            database = database,
            zone = { ZoneId.of("America/Denver") },
            clock = { Instant.parse("2026-11-29T01:00:00Z") },
        )
    }

    @After
    fun close() {
        database.close()
    }

    private fun vehicle(
        id: String,
        label: String,
        isDefault: Boolean = false,
        active: Boolean = true,
        mpg: String? = null,
    ) = Vehicle(
        id = id,
        label = label,
        fuelUnit = FuelUnit.GALLONS,
        nominalEfficiency = mpg?.let { FuelEfficiency.fromBigDecimal(BigDecimal(it)) },
        isDefault = isDefault,
        active = active,
    )

    private suspend fun defaults(): List<String> =
        database.vehicles().all().filter { it.isDefault }.map { it.id }

    @Test
    fun `the first vehicle is the default whether or not the box was ticked`() = runBlocking {
        // A driver with one car should never have to say which one it is.
        val saved = repository.saveVehicle(vehicle("v1", "The Corolla", isDefault = false))
        assertTrue("$saved", saved is WriteOutcome.Saved)
        assertEquals(listOf("v1"), defaults())
    }

    @Test
    fun `making a second vehicle the default takes it off the first`() = runBlocking {
        repository.saveVehicle(vehicle("v1", "The Corolla"))
        repository.saveVehicle(vehicle("v2", "The truck", isDefault = true))
        assertEquals("exactly one default, and it is the new one", listOf("v2"), defaults())
    }

    @Test
    fun `turning off the default hands it to another vehicle in use`() = runBlocking {
        repository.saveVehicle(vehicle("v1", "The Corolla", isDefault = true))
        repository.saveVehicle(vehicle("v2", "The truck"))
        assertEquals(listOf("v1"), defaults())

        // The Corolla is sold.
        val off = repository.saveVehicle(
            vehicle("v1", "The Corolla", isDefault = true, active = false)
        )
        assertTrue("$off", off is WriteOutcome.Saved)

        assertEquals(
            "the truck must have picked up the default, not nothing",
            listOf("v2"),
            defaults(),
        )
        assertFalse(
            "a vehicle out of use cannot be the one chosen by default",
            database.vehicles().byId("v1")!!.isDefault,
        )
    }

    @Test
    fun `turning off the only vehicle leaves no default rather than an unusable one`() =
        runBlocking {
            repository.saveVehicle(vehicle("v1", "The Corolla"))
            repository.saveVehicle(vehicle("v1", "The Corolla", active = false))
            assertEquals(
                "nothing is in use, so nothing can be the default",
                emptyList<String>(),
                defaults(),
            )
            assertNotNull("the vehicle itself is kept", database.vehicles().byId("v1"))
        }

    @Test
    fun `a name another vehicle already uses is refused, ignoring case`() = runBlocking {
        repository.saveVehicle(vehicle("v1", "The Corolla"))
        val clash = repository.saveVehicle(vehicle("v2", "the corolla"))
        assertTrue("two cars must not share a name: $clash", clash is WriteOutcome.Refused)
        assertEquals("the refused vehicle must not have been written", 1, database.vehicles().count())
    }

    @Test
    fun `correcting the case of a vehicle's own name is allowed`() = runBlocking {
        repository.saveVehicle(vehicle("v1", "the corolla"))
        val fixed = repository.saveVehicle(vehicle("v1", "The Corolla"))
        assertTrue("$fixed", fixed is WriteOutcome.Saved)
        assertEquals("The Corolla", database.vehicles().byId("v1")?.label)
        assertEquals(1, database.vehicles().count())
    }

    @Test
    fun `a name is trimmed before it is stored or compared`() = runBlocking {
        repository.saveVehicle(vehicle("v1", "  The Corolla  "))
        assertEquals("The Corolla", database.vehicles().byId("v1")?.label)

        val clash = repository.saveVehicle(vehicle("v2", "The Corolla"))
        assertTrue("$clash", clash is WriteOutcome.Refused)
    }

    @Test
    fun `renaming keeps the vehicle's id, so every trip and receipt follows it`() = runBlocking {
        repository.saveVehicle(vehicle("v1", "Corrola", mpg = "31.5"))
        val renamed = repository.saveVehicle(vehicle("v1", "Corolla", mpg = "31.5"))
        assertTrue("$renamed", renamed is WriteOutcome.Saved)
        val message = (renamed as WriteOutcome.Saved).message
        assertTrue(
            "the driver should be told the history follows the new name: $message",
            message.contains("follow", ignoreCase = true),
        )
        assertEquals(1, database.vehicles().count())
        assertEquals("Corolla", database.vehicles().byId("v1")?.label)
    }

    @Test
    fun `the stated fuel economy survives the round trip exactly`() = runBlocking {
        repository.saveVehicle(vehicle("v1", "The Corolla", mpg = "31.482"))
        val read = repository.vehicle("v1")
        assertEquals(
            FuelEfficiency.fromBigDecimal(BigDecimal("31.482")),
            read?.nominalEfficiency,
        )
    }

    @Test
    fun `a vehicle with no stated economy stays unknown rather than becoming zero`() = runBlocking {
        repository.saveVehicle(vehicle("v1", "The Corolla", mpg = null))
        assertEquals(null, repository.vehicle("v1")?.nominalEfficiency)
    }

    @Test
    fun `wiping every record leaves the vehicles alone`() = runBlocking {
        repository.saveVehicle(vehicle("v1", "The Corolla"))
        val wiped = repository.deleteAllRecords()
        assertTrue("$wiped", wiped is WriteOutcome.Saved)
        assertEquals(
            "deleting records must not delete the driver's cars",
            1,
            database.vehicles().count(),
        )
    }

    @Test
    fun `a seeded vehicle written straight to the table is still subject to the rules`() =
        runBlocking {
            // Not every vehicle arrives through saveVehicle: the seed does not.
            // Saving a second one afterwards still has to end with one default.
            database.vehicles().upsert(
                vehicle("seed", "Seeded car", isDefault = true).toEntity()
            )
            repository.saveVehicle(vehicle("v2", "The truck", isDefault = true))
            assertEquals(listOf("v2"), defaults())
        }
}
