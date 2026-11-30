package com.driverledger.core.demo

import com.driverledger.core.money.FuelEfficiency
import com.driverledger.core.money.Gallons
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerGallon
import com.driverledger.core.money.MoneyPerHour
import com.driverledger.core.money.MoneyPerMile
import com.driverledger.core.model.CostPeriod
import com.driverledger.core.model.CostRule
import com.driverledger.core.model.DeliveryService
import com.driverledger.core.model.FixedCostAllocation
import com.driverledger.core.track.DriveLeg
import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.Shift
import com.driverledger.core.model.Trip
import com.driverledger.core.model.TripStatus
import com.driverledger.core.model.Vehicle
import com.driverledger.core.store.LedgerSnapshot
import java.math.BigDecimal
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/**
 * A small, completely invented set of records.
 *
 * It exists for three jobs: the tests assert against it, the documentation
 * screenshots use it, and the app offers it as a demo so that a new driver can
 * see what a filled-in dashboard looks like before entering anything real.
 *
 * It contains **no personal information of any kind** — no real names, no real
 * addresses, no card details, no plate or vehicle identifier, no location. The
 * timestamps are fixed rather than relative to today, so every test and every
 * screenshot shows identical numbers on any machine, on any day.
 */
object DemoData {

    /** The zone the demo records are written in. */
    val ZONE: ZoneId = ZoneId.of("America/Denver")

    /** Friday 2026-11-13, 16:00 local. */
    private val FRIDAY: Instant = Instant.parse("2026-11-13T23:00:00Z")

    /** Saturday 2026-11-14, 16:00 local. */
    private val SATURDAY: Instant = FRIDAY.plus(Duration.ofHours(24))

    private fun at(base: Instant, minutes: Long): Instant = base.plus(Duration.ofMinutes(minutes))

    // ---- configuration ------------------------------------------------------

    val services: List<DeliveryService> = listOf(
        DeliveryService(id = "svc-dash", name = "DoorDash", builtIn = true),
        DeliveryService(id = "svc-ue", name = "Uber Eats", builtIn = true),
        DeliveryService(id = "svc-gh", name = "Grubhub", builtIn = true),
    )

    val vehicle: Vehicle = Vehicle(
        id = "veh-1",
        label = "The hatchback",
        nominalEfficiency = FuelEfficiency.fromBigDecimal(BigDecimal("31.0")),
        // Known, so the sample exercises the check that a fill-up bigger than
        // the tank is a typo. The three fill-ups below are all well inside it.
        tankSize = Gallons.parse("13.2"),
        isDefault = true,
    )

    val vehicles: List<Vehicle> = listOf(vehicle)

    val costRules: List<CostRule> = listOf(
        CostRule.perMile(
            id = "cost-maint",
            label = "Maintenance and tyres",
            rate = MoneyPerMile.fromBigDecimal(BigDecimal("0.085")),
        ),
        CostRule.perMile(
            id = "cost-depr",
            label = "Wear and depreciation",
            rate = MoneyPerMile.fromBigDecimal(BigDecimal("0.1200")),
        ),
        CostRule.perHour(
            id = "cost-phone",
            label = "Phone and data",
            rate = MoneyPerHour.fromBigDecimal(BigDecimal("0.40")),
        ),
        CostRule.perTrip(
            id = "cost-bags",
            label = "Bags and supplies",
            amount = Money.parse("0.15"),
        ),
        CostRule.standing(
            id = "cost-ins",
            label = "Rideshare insurance rider",
            amount = Money.parse("46.00"),
            period = CostPeriod.MONTH,
            allocation = FixedCostAllocation.BY_MILES,
        ),
    )

    // ---- fuel ---------------------------------------------------------------

    /**
     * Three fill-ups. The first has no distance behind it, so it only sets the
     * starting odometer; the next two each produce one measured interval.
     */
    val fuelPurchases: List<FuelPurchase> = listOf(
        FuelPurchase(
            id = "fuel-1",
            vehicleId = vehicle.id,
            purchasedAt = FRIDAY.minus(Duration.ofDays(7)),
            pricePerUnit = MoneyPerGallon.parse("3.259"),
            volume = Gallons.parse("9.512"),
            odometer = Miles.parse("104210.4"),
            recordedTotal = Money.parse("30.99"),
            paymentMethodLabel = "Visa ...4821",
        ),
        FuelPurchase(
            id = "fuel-2",
            vehicleId = vehicle.id,
            purchasedAt = FRIDAY.minus(Duration.ofDays(2)),
            pricePerUnit = MoneyPerGallon.parse("3.199"),
            volume = Gallons.parse("10.204"),
            odometer = Miles.parse("104521.9"),
            paymentMethodLabel = "Visa ...4821",
        ),
        FuelPurchase(
            id = "fuel-3",
            vehicleId = vehicle.id,
            purchasedAt = SATURDAY.plus(Duration.ofHours(10)),
            pricePerUnit = MoneyPerGallon.parse("3.359"),
            volume = Gallons.parse("11.038"),
            odometer = Miles.parse("104874.2"),
            paymentMethodLabel = "Fuel card",
        ),
    )

    // ---- shifts and trips ---------------------------------------------------

    val shifts: List<Shift> = listOf(
        // Friday: straight home afterwards, so the run home is counted.
        Shift(
            id = "shift-fri",
            startedAt = FRIDAY,
            endedAt = at(FRIDAY, 285),
            label = "Friday dinner",
            homeMiles = Miles.parse("8.4"),
            vehicleId = vehicle.id,
        ),
        // Saturday: stopped for groceries on the way, so the drive home is
        // deliberately left out rather than guessed at. Both cases appear in
        // the sample on purpose.
        //
        // It also carries off-trip miles: nine of them, driven out to where
        // the work was before the first offer came in and repositioning
        // afterwards. Those are not a judgement call the way the drive home
        // is -- they happened because of the work -- so the sample shows one
        // shift with them and one without.
        Shift(
            id = "shift-sat",
            startedAt = SATURDAY,
            endedAt = at(SATURDAY, 240),
            label = "Saturday dinner",
            homeMiles = null,
            unassignedMiles = Miles.parse("9.0"),
            vehicleId = vehicle.id,
            notes = "Shopping on the way back, so not counting the drive home",
        ),
    )

    val trips: List<Trip> = listOf(
        // --- Friday ---
        completed(
            id = "trip-1", service = "svc-dash", shift = "shift-fri", base = FRIDAY,
            offerMinute = 6, minutes = 22,
            offeredPay = "7.25", basePay = "2.75", tips = "6.00", incentives = "0.00",
            offeredMiles = "4.2", actualMiles = "5.8",
            toPickup = "2.1", back = "1.8",
        ),
        declined(
            id = "trip-2", service = "svc-ue", shift = "shift-fri", base = FRIDAY,
            offerMinute = 31, offeredPay = "4.10", offeredMiles = "7.9",
        ),
        completed(
            id = "trip-3", service = "svc-ue", shift = "shift-fri", base = FRIDAY,
            offerMinute = 44, minutes = 31,
            offeredPay = "11.40", basePay = "4.10", tips = "8.50", incentives = "1.50",
            offeredMiles = "8.1", actualMiles = "9.4",
            toPickup = "3.4", back = "2.6",
        ),
        completed(
            id = "trip-4", service = "svc-dash", shift = "shift-fri", base = FRIDAY,
            offerMinute = 92, minutes = 18,
            offeredPay = "6.00", basePay = "2.50", tips = "3.00", incentives = "0.00",
            offeredMiles = "3.0", actualMiles = "3.4",
            toPickup = "1.2", back = "2.9",
        ),
        declined(
            id = "trip-5", service = "svc-gh", shift = "shift-fri", base = FRIDAY,
            offerMinute = 118, offeredPay = "3.25", offeredMiles = "6.4",
        ),
        cancelled(
            id = "trip-6", service = "svc-dash", shift = "shift-fri", base = FRIDAY,
            offerMinute = 139, minutes = 12,
            basePay = "3.00", offeredPay = "8.50",
            offeredMiles = "5.5", actualMiles = "2.7",
            toPickup = "2.7", back = "2.7",
        ),
        completed(
            id = "trip-7", service = "svc-gh", shift = "shift-fri", base = FRIDAY,
            offerMinute = 171, minutes = 26,
            offeredPay = "9.75", basePay = "3.50", tips = "7.25", incentives = "0.00",
            offeredMiles = "6.8", actualMiles = "7.1",
            toPickup = "2.8", back = "3.3",
        ),
        // A trip with the pay not filled in yet: the app must cope, not crash.
        Trip(
            id = "trip-8",
            serviceId = "svc-dash",
            status = TripStatus.COMPLETED,
            offeredAt = at(FRIDAY, 214),
            offeredPay = Money.parse("5.50"),
            offeredMiles = Miles.parse("2.9"),
            acceptedAt = at(FRIDAY, 215),
            startedAt = at(FRIDAY, 216),
            completedAt = at(FRIDAY, 235),
            pickupMiles = Miles.parse("1.6"),
            actualMiles = Miles.parse("3.1"),
            returnMiles = Miles.parse("2.4"),
            vehicleId = "veh-1",
            shiftId = "shift-fri",
            notes = "Pay still to check on the app",
        ),

        // --- Saturday ---
        // Shop and deliver: the driver went in and shopped the list first.
        //
        // In the sample on purpose, because it is the case that breaks a naive
        // reading of these records. Measured from leaving the store this is a
        // twelve-minute job for $12, which would read as sixty dollars an
        // hour. Measured from walking in, it is thirty-four minutes, which is
        // what it was. The twenty-two minutes in the aisles are in the figures
        // below, and so is the phone-and-data cost of them.
        completed(
            id = "trip-9", service = "svc-dash", shift = "shift-sat", base = SATURDAY,
            offerMinute = 11, minutes = 24,
            offeredPay = "8.00", basePay = "3.00", tips = "7.00", incentives = "2.00",
            offeredMiles = "5.0", actualMiles = "6.3",
            toPickup = "1.9", back = "2.2",
        ).copy(
            shoppingStartedAt = at(SATURDAY, 18),
            itemCount = 34,
            startedAt = at(SATURDAY, 40),
            completedAt = at(SATURDAY, 52),
            // The platform said twenty minutes. It took thirty-four, which is
            // the ordinary experience of a shop order billed as a delivery.
            // Nothing is costed from this; it is here so the sample exercises
            // the comparison.
            offeredDuration = Duration.ofMinutes(20),
        ),
        completed(
            id = "trip-10", service = "svc-gh", shift = "shift-sat", base = SATURDAY,
            offerMinute = 48, minutes = 29,
            offeredPay = "12.10", basePay = "4.60", tips = "9.00", incentives = "0.00",
            offeredMiles = "9.4", actualMiles = "11.2",
            toPickup = "4.1", back = "3.8",
        ),
        declined(
            id = "trip-11", service = "svc-ue", shift = "shift-sat", base = SATURDAY,
            offerMinute = 66, offeredPay = "2.95", offeredMiles = "8.8",
        ),
        completed(
            id = "trip-12", service = "svc-ue", shift = "shift-sat", base = SATURDAY,
            offerMinute = 95, minutes = 21,
            offeredPay = "7.40", basePay = "2.90", tips = "4.00", incentives = "0.00",
            offeredMiles = "4.6", actualMiles = "5.1",
            toPickup = "2.3", back = "4.6",
        ),
        // An offer recorded and not yet decided on.
        Trip(
            id = "trip-13",
            serviceId = "svc-gh",
            status = TripStatus.OFFERED,
            offeredAt = at(SATURDAY, 150),
            offeredPay = Money.parse("4.00"),
            offeredMiles = Miles.parse("5.2"),
            vehicleId = "veh-1",
            shiftId = "shift-sat",
        ),
        // Deleted by the driver: must be invisible in every total.
        completed(
            id = "trip-14", service = "svc-dash", shift = "shift-sat", base = SATURDAY,
            offerMinute = 160, minutes = 15,
            offeredPay = "99.00", basePay = "99.00", tips = "99.00", incentives = "0.00",
            offeredMiles = "90.0", actualMiles = "90.0",
            toPickup = "5.0", back = "5.0",
        ).copy(deletedAt = at(SATURDAY, 200), notes = "Entered twice by mistake"),
    )

    /**
     * Which drives the phone measured, for the trips in this sample.
     *
     * Two of trip-9's three legs, and neither of the others', because that is
     * what real use looks like: a driver remembers to start a recording some
     * of the time. A blank in that column of the spreadsheet means the figure
     * was typed, which is not a complaint about it.
     */
    val measuredLegs: Map<String, Set<DriveLeg>> = mapOf(
        "trip-9" to setOf(DriveLeg.PICKUP, DriveLeg.DELIVERY),
        "trip-10" to setOf(DriveLeg.DELIVERY),
    )

    /** Everything, ready to hand to the calculations. */
    fun snapshot(): LedgerSnapshot = LedgerSnapshot(
        trips = trips,
        shifts = shifts,
        services = services,
        vehicles = vehicles,
        fuelPurchases = fuelPurchases,
        costRules = costRules,
    )

    // ---- builders -----------------------------------------------------------

    private fun completed(
        id: String,
        service: String,
        shift: String,
        base: Instant,
        offerMinute: Long,
        minutes: Long,
        offeredPay: String,
        basePay: String,
        tips: String,
        incentives: String,
        offeredMiles: String,
        actualMiles: String,
        toPickup: String,
        back: String,
    ): Trip = Trip(
        id = id,
        serviceId = service,
        status = TripStatus.COMPLETED,
        offeredAt = at(base, offerMinute),
        offeredPay = Money.parse(offeredPay),
        offeredMiles = Miles.parse(offeredMiles),
        acceptedAt = at(base, offerMinute + 1),
        startedAt = at(base, offerMinute + 2),
        completedAt = at(base, offerMinute + 2 + minutes),
        basePay = Money.parse(basePay),
        tips = Money.parse(tips),
        incentives = Money.parse(incentives),
        pickupMiles = Miles.parse(toPickup),
        actualMiles = Miles.parse(actualMiles),
        returnMiles = Miles.parse(back),
        vehicleId = vehicle.id,
        shiftId = shift,
    )

    private fun declined(
        id: String,
        service: String,
        shift: String,
        base: Instant,
        offerMinute: Long,
        offeredPay: String,
        offeredMiles: String,
    ): Trip = Trip(
        id = id,
        serviceId = service,
        status = TripStatus.DECLINED,
        offeredAt = at(base, offerMinute),
        offeredPay = Money.parse(offeredPay),
        offeredMiles = Miles.parse(offeredMiles),
        vehicleId = vehicle.id,
        shiftId = shift,
    )

    private fun cancelled(
        id: String,
        service: String,
        shift: String,
        base: Instant,
        offerMinute: Long,
        minutes: Long,
        basePay: String,
        offeredPay: String,
        offeredMiles: String,
        actualMiles: String,
        toPickup: String,
        back: String,
    ): Trip = Trip(
        id = id,
        serviceId = service,
        status = TripStatus.CANCELLED,
        offeredAt = at(base, offerMinute),
        offeredPay = Money.parse(offeredPay),
        offeredMiles = Miles.parse(offeredMiles),
        acceptedAt = at(base, offerMinute + 1),
        startedAt = at(base, offerMinute + 2),
        completedAt = at(base, offerMinute + 2 + minutes),
        basePay = Money.parse(basePay),
        tips = Money.ZERO,
        incentives = Money.ZERO,
        pickupMiles = Miles.parse(toPickup),
        actualMiles = Miles.parse(actualMiles),
        returnMiles = Miles.parse(back),
        vehicleId = vehicle.id,
        shiftId = shift,
        notes = "Store cancelled after I arrived",
    )
}
