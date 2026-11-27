package com.driverledger.core

import com.driverledger.core.calc.Aggregator
import com.driverledger.core.calc.CalculatedTrip
import com.driverledger.core.calc.FuelCostSource
import com.driverledger.core.calc.HourlyBasis
import com.driverledger.core.calc.Ledger
import com.driverledger.core.calc.PeriodGranularity
import com.driverledger.core.calc.Periods
import com.driverledger.core.calc.Summary
import com.driverledger.core.calc.TripEconomics
import com.driverledger.core.demo.DemoData
import com.driverledger.core.export.LedgerWorkbook
import com.driverledger.core.export.XlsxWriter
import com.driverledger.core.importer.ColumnMapping
import com.driverledger.core.importer.Csv
import com.driverledger.core.importer.ImportResult
import com.driverledger.core.importer.TripField
import com.driverledger.core.importer.TripImporter
import com.driverledger.core.model.CostBasis
import com.driverledger.core.model.CostPeriod
import com.driverledger.core.model.CostRule
import com.driverledger.core.model.DeliveryService
import com.driverledger.core.model.EntryDefaults
import com.driverledger.core.model.FixedCostAllocation
import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.FuelUnit
import com.driverledger.core.model.Ids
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
import com.driverledger.core.store.LedgerSnapshot
import com.driverledger.core.store.LoadOutcome
import com.driverledger.core.validation.PaymentLabel
import java.io.ByteArrayOutputStream
import java.math.BigDecimal
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Exercises exactly the part of `:core` that the Android app touches.
 *
 * The Android module cannot be compiled everywhere — it needs the Android SDK
 * and the Android Gradle plugin. This test stands in for the half of that
 * build that *can* be checked anywhere: every core function, property and
 * overload the app calls is called here too, with the same argument types.
 *
 * So if someone changes a signature in `:core`, this fails on any machine
 * instead of waiting to fail in an Android build nobody ran. It is a contract
 * test, and it is why `:app` can be written against `:core` with confidence
 * even where the Android toolchain is unavailable.
 */
class AppFacingApiTest {

    private val zone: ZoneId = ZoneId.systemDefault()

    @Test
    fun `every value type the forms read and write`() {
        // Reading what a driver typed, exactly as the form fields do.
        val pay: Money? = Money.parseOrNull("7.25")
        val miles: Miles? = Miles.parseOrNull("5.8")
        val volume: Gallons? = Gallons.parseOrNull("10.204")
        val price: MoneyPerGallon? = MoneyPerGallon.parseOrNull("3.459")
        assertNotNull(pay); assertNotNull(miles); assertNotNull(volume); assertNotNull(price)

        // Writing them back into the fields.
        assertNotNull(pay.toPlainString())
        assertNotNull(miles.toBigDecimal().stripTrailingZeros().toPlainString())
        assertNotNull(volume.toBigDecimal().stripTrailingZeros().toPlainString())
        assertNotNull(price.toBigDecimal(3).toPlainString())

        // Flags the forms and the list rows read.
        assertTrue(!pay.isNegative && !pay.isZero && pay.isPositive)
        assertTrue(!miles.isNegative && miles.isPositive && !miles.isZero)
        assertTrue(volume.isPositive && price.isPositive)
        assertTrue(Money.ZERO.isZero)
        assertNotNull(pay.abs())
        assertNotNull(pay.cents)
        assertNotNull(Money.ofCents(100L))
        assertNotNull(Miles.ofMilliMiles(5_800L))
        assertNotNull(Gallons.ofMilliGallons(10_204L))
        assertNotNull(MoneyPerGallon.ofMicroCents(345_900_000L))

        // Rates, as the dashboard and the costs screen build and show them.
        val perMile = MoneyPerMile.fromBigDecimal(BigDecimal("0.085"))
        val perHour = MoneyPerHour.fromBigDecimal(BigDecimal("0.40"))
        assertNotNull(perMile.toBigDecimal(4).toPlainString())
        assertNotNull(perHour.toBigDecimal(2).toPlainString())
        assertNotNull(perMile.microCentsPerMile)
        assertNotNull(perHour.microCentsPerHour)
        assertNotNull(MoneyPerMile.ofMicroCents(85_000_000L))
        assertNotNull(MoneyPerHour.ofMicroCents(40_000_000L))

        val efficiency = FuelEfficiency.fromBigDecimal(BigDecimal("31.0"))
        assertNotNull(efficiency.toBigDecimal())
        assertNotNull(efficiency.milliMilesPerGallon)
        assertNotNull(FuelEfficiency.ofMilliMpg(31_000L))
        assertTrue(efficiency.isPositive)
    }

    @Test
    fun `the payment label check, as the fuel form uses it`() {
        when (val result = PaymentLabel.check("Visa ...4821")) {
            is PaymentLabel.Result.Ok -> assertNotNull(result.value)
            is PaymentLabel.Result.Rejected -> error("should have been accepted")
        }
        val rejected = PaymentLabel.check("4111 1111 1111 1111")
        assertTrue(rejected is PaymentLabel.Result.Rejected)
        assertNotNull((rejected as PaymentLabel.Result.Rejected).message)
        assertTrue(PaymentLabel.MAX_LENGTH > 0)
    }

    @Test
    fun `building every record the way the forms do`() {
        val now = Instant.now()
        val trip = Trip(
            id = Ids.newId(),
            serviceId = "svc",
            status = TripStatus.COMPLETED,
            offeredAt = now,
            offeredPay = Money.parseOrNull("8.00") ?: Money.ZERO,
            offeredMiles = Miles.parseOrNull("9.0"),
            acceptedAt = now.takeIf { TripStatus.COMPLETED.wasAccepted },
            startedAt = now,
            completedAt = now.plusSeconds(1_800),
            basePay = Money.parseOrNull("4.00"),
            tips = Money.parseOrNull("6.00"),
            incentives = null,
            actualMiles = Miles.parseOrNull("10.0"),
            vehicleId = "veh",
            shiftId = null,
            notes = "a note",
            deletedAt = null,
            createdAt = now,
        )
        assertTrue(!trip.isDeleted)
        assertNotNull(trip.grossEarnings)
        assertNotNull(trip.copy(deletedAt = now))
        assertTrue(TripStatus.COMPLETED.countsInEarnings)
        assertTrue(TripStatus.DECLINED.isFinished)
        assertNotNull(TripStatus.entries)

        val purchase = FuelPurchase(
            id = Ids.newId(),
            vehicleId = "veh",
            purchasedAt = now,
            pricePerUnit = MoneyPerGallon.parseOrNull("3.259") ?: error("price"),
            volume = Gallons.parseOrNull("9.5") ?: error("volume"),
            odometer = Miles.parseOrNull("104210.4") ?: error("odometer"),
            recordedTotal = Money.parseOrNull("30.99"),
            paymentMethodLabel = "Visa ...4821",
            filledTank = true,
            notes = null,
            deletedAt = null,
            createdAt = now,
        )
        assertNotNull(purchase.total)
        assertNotNull(purchase.cleanPaymentLabel)
        assertTrue(!purchase.isDeleted)

        val vehicle = Vehicle(
            id = Ids.newId(),
            label = "My car",
            fuelUnit = FuelUnit.GALLONS,
            nominalEfficiency = FuelEfficiency.fromBigDecimal(BigDecimal("31.0")),
            isDefault = true,
            active = true,
        )
        assertNotNull(vehicle.fuelUnit.label)

        val shift = Shift(id = Ids.newId(), startedAt = now, endedAt = null)
        assertTrue(shift.isOpen)
        assertNotNull(shift.copy(endedAt = now.plusSeconds(60)).duration)

        assertNotNull(DeliveryService(id = "s", name = "DoorDash", builtIn = true))
        assertTrue(DeliveryService.BUILT_IN_NAMES.isNotEmpty())

        // Every cost rule shape the costs screen can build.
        assertNotNull(CostRule.perMile("a", "m", MoneyPerMile.fromBigDecimal(BigDecimal("0.08"))))
        assertNotNull(CostRule.perHour("b", "h", MoneyPerHour.fromBigDecimal(BigDecimal("0.40"))))
        assertNotNull(CostRule.perTrip("c", "t", Money.ofCents(15L)))
        val standing = CostRule.standing(
            "d", "ins", Money.ofCents(4_600L), CostPeriod.MONTH, FixedCostAllocation.BY_MILES,
        )
        assertTrue(standing.basis == CostBasis.FIXED_PER_PERIOD)
        assertTrue(standing.appliesOn(LocalDate.now(), "veh"))
        assertNotNull(CostBasis.entries)
        assertNotNull(CostPeriod.entries)
        assertNotNull(FixedCostAllocation.entries)
        assertNotNull(standing.copy(active = false))

        // Entry defaults, as the forms pre-fill themselves.
        val defaults = EntryDefaults.from(
            trips = listOf(trip),
            fuelPurchases = listOf(purchase),
            vehicles = listOf(vehicle),
            openShiftId = shift.id,
        )
        assertNotNull(defaults.serviceId)
        assertNotNull(defaults.vehicleId)
        assertNotNull(defaults.lastFuelPrice)
        assertNotNull(defaults.lastOdometer)
        assertNotNull(defaults.fuelPaymentLabel)
        assertNotNull(defaults.shiftId)
    }

    @Test
    fun `the ledger surface every screen reads`() {
        val snapshot: LedgerSnapshot = DemoData.snapshot()
        val ledger: Ledger = Ledger.build(
            trips = snapshot.trips,
            shifts = snapshot.shifts,
            services = snapshot.services,
            vehicles = snapshot.vehicles,
            fuelPurchases = snapshot.fuelPurchases,
            costRules = snapshot.costRules,
            zone = DemoData.ZONE,
        )

        assertNotNull(ledger.zone)
        assertNotNull(ledger.trips)
        assertNotNull(ledger.vehicles)
        assertNotNull(ledger.costRules)
        assertNotNull(ledger.fuelPurchases)
        assertNotNull(ledger.fuelModels)
        assertNotNull(ledger.serviceName("svc-dash"))
        assertNotNull(ledger.byService())
        assertNotNull(ledger.shiftSummaries())

        val summary: Summary = ledger.overall()
        // Everything the dashboard puts on screen.
        assertNotNull(summary.label)
        assertNotNull(summary.netProfit)
        assertNotNull(summary.netProfitBeforeStandingCharges)
        assertNotNull(summary.grossEarnings)
        assertNotNull(summary.offeredPay)
        assertNotNull(summary.basePay)
        assertNotNull(summary.tips)
        assertNotNull(summary.incentives)
        assertNotNull(summary.fuelCost)
        assertNotNull(summary.directCosts)
        assertNotNull(summary.standingCharges)
        assertNotNull(summary.totalOverhead)
        assertNotNull(summary.actualMiles)
        assertNotNull(summary.offerStatedMiles)
        assertNotNull(summary.mileageVariance)
        assertNotNull(summary.onTripTime)
        assertNotNull(summary.warnings)
        assertNotNull(summary.earningTrips)
        assertNotNull(summary.decidedOffers)
        assertNotNull(summary.acceptedCount)
        assertNotNull(summary.declinedCount)
        assertNotNull(summary.completedCount)
        assertNotNull(summary.cancelledCount)
        assertNotNull(summary.pendingOffers)
        assertTrue(!summary.isEmpty)
        assertNotNull(summary.hourlyBasis)
        assertTrue(summary.hourlyBasis in HourlyBasis.entries)
        assertNotNull(summary.hourlyWindow)
        assertNotNull(summary.netPerHour)
        assertNotNull(summary.netPerMile)
        assertNotNull(summary.grossPerHour)
        assertNotNull(summary.grossPerMile)
        assertNotNull(summary.netMargin)
        assertNotNull(summary.acceptanceRate)
        assertNotNull(summary.netPerTrip)

        // The dashboard's "period with nothing in it" path.
        val blank = Aggregator.overall(emptyList()).copy(
            label = "Today",
            key = Periods.keyFor(LocalDate.now(), PeriodGranularity.DAY),
        )
        assertTrue(blank.isEmpty)

        PeriodGranularity.entries.forEach { granularity ->
            ledger.byPeriod(granularity).forEach { bucket ->
                bucket.key?.let { key ->
                    assertNotNull(key.start)
                    assertNotNull(key.endExclusive)
                    assertNotNull(key.label)
                }
            }
        }

        // Per-trip figures, as the records list shows them.
        val calculated: CalculatedTrip = ledger.trips.first()
        assertNotNull(calculated.costingMoment)
        val economics: TripEconomics = calculated.economics
        assertNotNull(economics.grossEarnings)
        assertNotNull(economics.netProfit)
        assertNotNull(economics.totalOverhead)
        assertNotNull(economics.fuelCost)
        assertNotNull(economics.directCosts)
        assertNotNull(economics.standingCharges)
        assertNotNull(economics.mileageSource)
        assertNotNull(economics.fuelRate.source)
        assertTrue(economics.fuelRate.source in FuelCostSource.entries)
        assertNotNull(economics.costLines)
        assertNotNull(economics.warnings)
        economics.warnings.forEach { assertNotNull(it.message) }
        assertNotNull(economics.hasWarnings)
        assertNotNull(ledger.economicsFor(calculated.trip.id))

        // Fuel intervals, as the fuel screen shows them.
        ledger.fuelModels.values.forEach { model ->
            assertNotNull(model.vehicleId)
            assertNotNull(model.intervals)
            model.intervals.forEach { interval ->
                assertNotNull(interval.toPurchaseId)
                assertNotNull(interval.distance)
                assertNotNull(interval.efficiency)
                assertNotNull(interval.costPerMile)
            }
        }
    }

    @Test
    fun `every mileage leg the forms read and write`() {
        val now = Instant.now()
        val trip = Trip(
            id = Ids.newId(),
            serviceId = "svc",
            status = TripStatus.COMPLETED,
            offeredAt = now,
            offeredMiles = Miles.parseOrNull("9.0"),
            pickupMiles = Miles.parseOrNull("3.0"),
            actualMiles = Miles.parseOrNull("10.0"),
            returnMiles = Miles.parseOrNull("4.0"),
            basePay = Money.parseOrNull("4.00"),
            completedAt = now.plusSeconds(600),
            startedAt = now,
            acceptedAt = now,
            vehicleId = "veh",
        )
        assertNotNull(trip.pickupMiles)
        assertNotNull(trip.returnMiles)
        assertNotNull(trip.earningMiles)
        assertNotNull(trip.unpaidMiles)
        assertNotNull(trip.billableMiles)
        assertNotNull(trip.copy(pickupMiles = null, returnMiles = null))

        // The shift-level drive home.
        val shift = Shift(
            id = Ids.newId(),
            startedAt = now,
            endedAt = now.plusSeconds(3_600),
            homeMiles = Miles.parseOrNull("8.4"),
            vehicleId = "veh",
        )
        assertNotNull(shift.homeMiles)
        assertNotNull(shift.copy(homeMiles = null))

        val ledger = Ledger.build(
            trips = listOf(trip),
            shifts = listOf(shift),
            vehicles = listOf(
                Vehicle(id = "veh", label = "Car", isDefault = true),
            ),
            zone = zone,
        )
        assertNotNull(ledger.shiftRecords)
        assertNotNull(ledger.economicsForShift(shift.id))
        ledger.shifts.forEach { calculated ->
            assertNotNull(calculated.shift)
            assertNotNull(calculated.economics.shiftId)
            assertNotNull(calculated.economics.commuteCost)
            assertNotNull(calculated.economics.fuelCost)
            assertNotNull(calculated.economics.costLines)
            assertNotNull(calculated.economics.hasWarnings)
        }

        val economics = ledger.trips.single().economics
        assertNotNull(economics.pickupMiles)
        assertNotNull(economics.returnMiles)
        assertNotNull(economics.earningMiles)
        assertNotNull(economics.unpaidMiles)
        assertNotNull(economics.unpaidMileageShare)

        val summary = ledger.overall()
        assertNotNull(summary.pickupMiles)
        assertNotNull(summary.returnMiles)
        assertNotNull(summary.commuteMiles)
        assertNotNull(summary.commuteCosts)
        assertNotNull(summary.totalMiles)
        assertNotNull(summary.unpaidMiles)
        assertNotNull(summary.unpaidMileageShare)

        // The import fields for both unpaid trip legs.
        assertNotNull(TripField.PICKUP_MILES.label)
        assertNotNull(TripField.RETURN_MILES.label)
    }

    @Test
    fun `the load outcome the repository reports`() {
        val loaded: LoadOutcome = LoadOutcome.Loaded(Ledger.build(trips = emptyList(), zone = zone))
        val failed: LoadOutcome = LoadOutcome.Failed("broken", null)
        assertTrue(loaded is LoadOutcome.Loaded)
        assertNotNull((failed as LoadOutcome.Failed).message)
    }

    @Test
    fun `the import surface the import dialog drives`() {
        val text = "Service,Offer time,Base pay\nDoorDash,2026-11-13 16:06,4.00\n"
        val rows = Csv.parse(text)
        assertNotNull(rows.first().fields)
        assertNotNull(rows.first().lineNumber)

        val mapping = ColumnMapping(
            columns = mapOf(TripField.SERVICE to 0, TripField.OFFERED_AT to 1),
            defaultService = "DoorDash",
            defaultStatus = TripStatus.COMPLETED,
            zone = zone,
        )
        assertNotNull(mapping.missingRequired())
        TripField.entries.forEach {
            assertNotNull(it.label)
            assertNotNull(it.required)
        }

        val importer = TripImporter(
            mapping = mapping,
            serviceIdFor = { "svc-" + it.lowercase() },
            vehicleId = "veh",
        )
        val result: ImportResult = importer.import(text)
        assertNotNull(result.trips)
        assertNotNull(result.problems)
        assertNotNull(result.rowsRead)
        assertNotNull(result.importedCount)
        assertNotNull(result.skippedCount)
        assertNotNull(result.isClean)
        result.problems.forEach {
            assertNotNull(it.lineNumber)
            assertNotNull(it.detail)
        }
    }

    @Test
    fun `the export surface the export writer drives`() {
        val ledger = Ledger.build(trips = DemoData.trips, zone = DemoData.ZONE)
        val workbook = LedgerWorkbook.build(ledger)
        assertTrue(workbook.sheets.isNotEmpty())
        workbook.sheets.forEach { assertNotNull(it.name) }

        val out = ByteArrayOutputStream()
        XlsxWriter.write(workbook, out)
        assertTrue(out.size() > 0)

        // The overload that takes an explicit generation time.
        assertNotNull(LedgerWorkbook.build(ledger, Instant.now()))
    }
}
