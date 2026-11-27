package com.driverledger

import com.driverledger.core.model.CostPeriod
import com.driverledger.core.model.CostRule
import com.driverledger.core.model.DeliveryService
import com.driverledger.core.model.FixedCostAllocation
import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.FuelUnit
import com.driverledger.core.model.Shift
import com.driverledger.core.model.Trip
import com.driverledger.core.model.TripStatus
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.FuelEfficiency
import com.driverledger.core.money.Gallons
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerGallon
import com.driverledger.core.money.MoneyPerHour
import com.driverledger.core.money.MoneyPerMile
import com.driverledger.core.store.StorageFailure
import com.driverledger.data.TripEntity
import com.driverledger.data.toEntity
import com.driverledger.data.toModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate

/**
 * Checks that nothing is lost on the way into the database and back out.
 *
 * These run on a plain JVM — no Android, no Robolectric — because the mapping
 * is plain Kotlin. That matters: the one place a cent or a thousandth of a
 * mile could quietly disappear is a conversion, and this is testable
 * everywhere.
 */
class MappersTest {

    private val now: Instant = Instant.parse("2026-11-13T23:06:00Z")

    @Test
    fun `a fully populated trip survives a round trip exactly`() {
        val trip = Trip(
            id = "t1",
            serviceId = "svc",
            status = TripStatus.COMPLETED,
            offeredAt = now,
            offeredPay = Money.parse("8.00"),
            offeredMiles = Miles.parse("9.0"),
            acceptedAt = now.plusSeconds(60),
            startedAt = now.plusSeconds(120),
            completedAt = now.plusSeconds(1_920),
            basePay = Money.parse("4.00"),
            tips = Money.parse("6.00"),
            incentives = Money.parse("1.50"),
            pickupMiles = Miles.parse("3.047"),
            actualMiles = Miles.parse("10.123"),
            returnMiles = Miles.parse("4.891"),
            vehicleId = "veh",
            shiftId = "shift",
            notes = "left of the gate",
            deletedAt = null,
            createdAt = now,
            updatedAt = now.plusSeconds(5),
        )
        assertEquals(trip, trip.toEntity().toModel())
    }

    @Test
    fun `a trip with every optional value missing survives too`() {
        val trip = Trip(
            id = "t2",
            serviceId = "svc",
            status = TripStatus.OFFERED,
            offeredAt = now,
        )
        val returned = trip.toEntity().toModel()
        assertEquals(trip, returned)
        assertNull(returned.basePay)
        assertNull(returned.tips)
        assertNull(returned.actualMiles)
        assertNull(returned.pickupMiles)
        assertNull(returned.returnMiles)
        assertNull(returned.completedAt)
        // A leg nobody recorded must come back unrecorded, not as zero miles.
        assertNull(returned.unpaidMiles)
    }

    @Test
    fun `all four mileage legs survive a round trip to the thousandth`() {
        val trip = Trip(
            id = "t-legs",
            serviceId = "svc",
            status = TripStatus.COMPLETED,
            offeredAt = now,
            offeredMiles = Miles.parse("9.001"),
            pickupMiles = Miles.parse("3.002"),
            actualMiles = Miles.parse("10.003"),
            returnMiles = Miles.parse("4.004"),
        )
        val returned = trip.toEntity().toModel()
        assertEquals(3_002L, returned.pickupMiles!!.milliMiles)
        assertEquals(10_003L, returned.actualMiles!!.milliMiles)
        assertEquals(4_004L, returned.returnMiles!!.milliMiles)
        assertEquals(Miles.parse("17.009"), returned.billableMiles)
        assertEquals(Miles.parse("7.006"), returned.unpaidMiles)

        val shift = Shift(
            id = "s-home",
            startedAt = now,
            endedAt = now.plusSeconds(600),
            homeMiles = Miles.parse("8.407"),
        )
        assertEquals(8_407L, shift.toEntity().toModel().homeMiles!!.milliMiles)

        // And a shift where the driver chose not to count the run home.
        val notCounted = shift.copy(homeMiles = null)
        assertNull(notCounted.toEntity().toModel().homeMiles)
    }

    @Test
    fun `a deleted trip keeps its deletion stamp`() {
        val trip = Trip(
            id = "t3",
            serviceId = "svc",
            status = TripStatus.COMPLETED,
            offeredAt = now,
            deletedAt = now.plusSeconds(600),
        )
        val returned = trip.toEntity().toModel()
        assertEquals(trip.deletedAt, returned.deletedAt)
        assertTrue(returned.isDeleted)
    }

    @Test
    fun `sub-cent and sub-mile precision is not rounded by storage`() {
        val purchase = FuelPurchase(
            id = "f1",
            vehicleId = "veh",
            purchasedAt = now,
            // A tenth of a cent on the pump price must survive.
            pricePerUnit = MoneyPerGallon.parse("3.459"),
            volume = Gallons.parse("10.204"),
            odometer = Miles.parse("104210.437"),
            recordedTotal = Money.parse("35.29"),
            paymentMethodLabel = "Visa ...4821",
            filledTank = false,
            notes = null,
        )
        val returned = purchase.toEntity().toModel()
        assertEquals(purchase, returned)
        assertEquals(
            BigDecimal("3.459"),
            returned.pricePerUnit.toBigDecimal(3),
        )
        assertEquals(104_210_437L, returned.odometer.milliMiles)
    }

    @Test
    fun `a card number cannot reach the database even through the mapper`() {
        try {
            FuelPurchase(
                id = "f2",
                vehicleId = "veh",
                purchasedAt = now,
                pricePerUnit = MoneyPerGallon.parse("3.00"),
                volume = Gallons.parse("10"),
                odometer = Miles.parse("1000"),
                paymentMethodLabel = "4111 1111 1111 1111",
            )
            fail("a full card number should have been refused")
        } catch (expected: IllegalArgumentException) {
            assertTrue(expected.message!!.contains("does not store card numbers"))
        }
    }

    @Test
    fun `every record type survives a round trip`() {
        val shift = Shift(
            id = "s1",
            startedAt = now,
            endedAt = now.plusSeconds(17_100),
            label = "Friday",
            homeMiles = Miles.parse("8.4"),
            vehicleId = "veh",
            notes = "busy",
        )
        assertEquals(shift, shift.toEntity().toModel())

        val service = DeliveryService(id = "svc", name = "DoorDash", active = true, builtIn = true)
        assertEquals(service, service.toEntity(sortOrder = 3).toModel())

        val vehicle = Vehicle(
            id = "veh",
            label = "The hatchback",
            fuelUnit = FuelUnit.LITRES,
            nominalEfficiency = FuelEfficiency.fromBigDecimal(BigDecimal("31.5")),
            isDefault = true,
            active = false,
        )
        assertEquals(vehicle, vehicle.toEntity().toModel())
    }

    @Test
    fun `every cost rule shape survives a round trip`() {
        val rules = listOf(
            CostRule.perMile("a", "Maintenance", MoneyPerMile.fromBigDecimal(BigDecimal("0.085"))),
            CostRule.perHour("b", "Phone", MoneyPerHour.fromBigDecimal(BigDecimal("0.40"))),
            CostRule.perTrip("c", "Bags", Money.parse("0.15")),
            CostRule.standing(
                "d", "Insurance", Money.parse("46.00"),
                CostPeriod.MONTH, FixedCostAllocation.BY_TIME,
            ).copy(
                effectiveFrom = LocalDate.of(2026, 1, 1),
                effectiveTo = LocalDate.of(2026, 12, 31),
                vehicleId = "veh",
                active = false,
            ),
        )
        rules.forEach { rule ->
            assertEquals(rule, rule.toEntity().toModel())
        }
    }

    // ---- damaged rows -------------------------------------------------------

    @Test
    fun `a row with an unknown status is reported, not guessed at`() {
        val damaged = TripEntity(
            id = "t4",
            serviceId = "svc",
            status = "TELEPORTED",
            offeredAt = now.toEpochMilli(),
            offeredPayCents = 0L,
            offeredMilliMiles = null,
            acceptedAt = null,
            startedAt = null,
            completedAt = null,
            basePayCents = null,
            tipsCents = null,
            incentivesCents = null,
            actualMilliMiles = null,
            vehicleId = null,
            shiftId = null,
            notes = null,
            deletedAt = null,
            createdAt = now.toEpochMilli(),
            updatedAt = now.toEpochMilli(),
        )
        try {
            damaged.toModel()
            fail("an unknown status should have been refused")
        } catch (expected: StorageFailure) {
            assertTrue(expected.message!!.contains("TELEPORTED"))
            // The message names the record, so the driver can be told which
            // one needs attention.
            assertTrue(expected.message!!.contains("t4"))
        }
    }

    @Test
    fun `a row with an impossible value is reported with the reason`() {
        val damaged = TripEntity(
            id = "t5",
            serviceId = "svc",
            status = "COMPLETED",
            offeredAt = now.toEpochMilli(),
            offeredPayCents = -500L,
            offeredMilliMiles = null,
            acceptedAt = null,
            startedAt = null,
            completedAt = null,
            basePayCents = null,
            tipsCents = null,
            incentivesCents = null,
            actualMilliMiles = null,
            vehicleId = null,
            shiftId = null,
            notes = null,
            deletedAt = null,
            createdAt = now.toEpochMilli(),
            updatedAt = now.toEpochMilli(),
        )
        try {
            damaged.toModel()
            fail("negative offered pay should have been refused")
        } catch (expected: StorageFailure) {
            assertTrue(expected.message!!.contains("t5"))
            assertTrue(expected.message!!.contains("negative"))
        }
    }
}
