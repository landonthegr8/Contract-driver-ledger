package com.driverledger.data

import com.driverledger.core.model.CostBasis
import com.driverledger.core.model.CostPeriod
import com.driverledger.core.model.CostRule
import com.driverledger.core.model.DeliveryService
import com.driverledger.core.model.FixedCostAllocation
import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.FuelUnit
import com.driverledger.core.model.Shift
import com.driverledger.core.model.Trip
import com.driverledger.core.model.TripEndReason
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
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeParseException

/**
 * Converts between what is stored and what the calculations use.
 *
 * Reading is defensive. A row can be older than the code, or can have been
 * damaged by a failed write or a hand-edited backup, and a single bad row must
 * not take down the whole dashboard. Anything unreadable is turned into a
 * [StorageFailure] carrying the record's id, so the app can name the record
 * that needs attention instead of showing a blank screen.
 *
 * Writing is strict. Nothing invalid is allowed into the database in the first
 * place, which is why the model classes validate in their constructors.
 */

// ---- reading ---------------------------------------------------------------

private fun instant(epochMillis: Long?): Instant? = epochMillis?.let(Instant::ofEpochMilli)

private inline fun <T> readingRecord(kind: String, id: String, block: () -> T): T =
    try {
        block()
    } catch (problem: IllegalArgumentException) {
        throw StorageFailure(
            "A saved $kind could not be read (id $id): ${problem.message}",
            problem,
        )
    } catch (problem: NullPointerException) {
        throw StorageFailure("A saved $kind is missing a required value (id $id)", problem)
    }

private fun <T : Enum<T>> readEnum(
    values: Array<T>,
    stored: String,
    kind: String,
    id: String,
): T = values.firstOrNull { it.name == stored }
    ?: throw StorageFailure("A saved $kind has an unknown value \"$stored\" (id $id)")

fun TripEntity.toModel(): Trip = readingRecord("trip", id) {
    Trip(
        id = id,
        serviceId = serviceId,
        status = readEnum(TripStatus.entries.toTypedArray(), status, "trip status", id),
        offeredAt = Instant.ofEpochMilli(offeredAt),
        offeredPay = Money.ofCents(offeredPayCents),
        offeredMiles = offeredMilliMiles?.let(Miles::ofMilliMiles),
        offeredDuration = offeredSeconds?.let(Duration::ofSeconds),
        acceptedAt = instant(acceptedAt),
        shoppingStartedAt = instant(shoppingStartedAt),
        itemCount = itemCount,
        startedAt = instant(startedAt),
        completedAt = instant(completedAt),
        basePay = basePayCents?.let(Money::ofCents),
        tips = tipsCents?.let(Money::ofCents),
        incentives = incentivesCents?.let(Money::ofCents),
        pickupMiles = pickupMilliMiles?.let(Miles::ofMilliMiles),
        actualMiles = actualMilliMiles?.let(Miles::ofMilliMiles),
        returnMiles = returnMilliMiles?.let(Miles::ofMilliMiles),
        endReason = endReason?.let {
            readEnum(TripEndReason.entries.toTypedArray(), it, "trip end reason", id)
        },
        vehicleId = vehicleId,
        shiftId = shiftId,
        notes = notes,
        deletedAt = instant(deletedAt),
        createdAt = Instant.ofEpochMilli(createdAt),
        updatedAt = Instant.ofEpochMilli(updatedAt),
    )
}

fun FuelPurchaseEntity.toModel(): FuelPurchase = readingRecord("fuel purchase", id) {
    FuelPurchase(
        id = id,
        vehicleId = vehicleId,
        purchasedAt = Instant.ofEpochMilli(purchasedAt),
        pricePerUnit = MoneyPerGallon.ofMicroCents(priceMicroCentsPerUnit),
        volume = Gallons.ofMilliGallons(volumeMilliUnits),
        odometer = Miles.ofMilliMiles(odometerMilliMiles),
        recordedTotal = recordedTotalCents?.let(Money::ofCents),
        paymentMethodLabel = paymentMethodLabel,
        filledTank = filledTank,
        notes = notes,
        deletedAt = instant(deletedAt),
        createdAt = Instant.ofEpochMilli(createdAt),
        updatedAt = Instant.ofEpochMilli(updatedAt),
    )
}

fun ShiftEntity.toModel(): Shift = readingRecord("shift", id) {
    Shift(
        id = id,
        startedAt = Instant.ofEpochMilli(startedAt),
        endedAt = instant(endedAt),
        label = label,
        homeMiles = homeMilliMiles?.let(Miles::ofMilliMiles),
        unassignedMiles = unassignedMilliMiles?.let(Miles::ofMilliMiles),
        vehicleId = vehicleId,
        notes = notes,
        deletedAt = instant(deletedAt),
        createdAt = Instant.ofEpochMilli(createdAt),
        updatedAt = Instant.ofEpochMilli(updatedAt),
    )
}

fun ServiceEntity.toModel(): DeliveryService = readingRecord("service", id) {
    DeliveryService(id = id, name = name, active = active, builtIn = builtIn)
}

fun VehicleEntity.toModel(): Vehicle = readingRecord("vehicle", id) {
    Vehicle(
        id = id,
        label = label,
        fuelUnit = readEnum(FuelUnit.entries.toTypedArray(), fuelUnit, "fuel unit", id),
        nominalEfficiency = nominalMilliMpg?.let(FuelEfficiency::ofMilliMpg),
        tankSize = tankMilliUnits?.let(Gallons::ofMilliGallons),
        isDefault = isDefault,
        active = active,
    )
}

fun CostRuleEntity.toModel(): CostRule = readingRecord("operating cost", id) {
    CostRule(
        id = id,
        label = label,
        basis = readEnum(CostBasis.entries.toTypedArray(), basis, "cost basis", id),
        perMile = perMileMicroCents?.let(MoneyPerMile::ofMicroCents),
        perHour = perHourMicroCents?.let(MoneyPerHour::ofMicroCents),
        perTrip = perTripCents?.let(Money::ofCents),
        fixedAmount = fixedAmountCents?.let(Money::ofCents),
        period = period?.let { readEnum(CostPeriod.entries.toTypedArray(), it, "cost period", id) },
        allocation = readEnum(
            FixedCostAllocation.entries.toTypedArray(), allocation, "cost allocation", id
        ),
        effectiveFrom = readDate(effectiveFrom, id),
        effectiveTo = readDate(effectiveTo, id),
        vehicleId = vehicleId,
        active = active,
    )
}

private fun readDate(stored: String?, id: String): LocalDate? {
    if (stored.isNullOrBlank()) return null
    return try {
        LocalDate.parse(stored)
    } catch (problem: DateTimeParseException) {
        throw StorageFailure(
            "A saved operating cost has an unreadable date \"$stored\" (id $id)",
            problem,
        )
    }
}

// ---- writing ---------------------------------------------------------------

fun Trip.toEntity(): TripEntity = TripEntity(
    id = id,
    serviceId = serviceId,
    status = status.name,
    offeredAt = offeredAt.toEpochMilli(),
    offeredPayCents = offeredPay.cents,
    offeredMilliMiles = offeredMiles?.milliMiles,
    offeredSeconds = offeredDuration?.seconds,
    acceptedAt = acceptedAt?.toEpochMilli(),
    shoppingStartedAt = shoppingStartedAt?.toEpochMilli(),
    itemCount = itemCount,
    startedAt = startedAt?.toEpochMilli(),
    completedAt = completedAt?.toEpochMilli(),
    basePayCents = basePay?.cents,
    tipsCents = tips?.cents,
    incentivesCents = incentives?.cents,
    pickupMilliMiles = pickupMiles?.milliMiles,
    actualMilliMiles = actualMiles?.milliMiles,
    returnMilliMiles = returnMiles?.milliMiles,
    endReason = endReason?.name,
    vehicleId = vehicleId,
    shiftId = shiftId,
    notes = notes,
    deletedAt = deletedAt?.toEpochMilli(),
    createdAt = createdAt.toEpochMilli(),
    updatedAt = updatedAt.toEpochMilli(),
)

fun FuelPurchase.toEntity(): FuelPurchaseEntity = FuelPurchaseEntity(
    id = id,
    vehicleId = vehicleId,
    purchasedAt = purchasedAt.toEpochMilli(),
    priceMicroCentsPerUnit = pricePerUnit.microCentsPerGallon,
    volumeMilliUnits = volume.milliGallons,
    odometerMilliMiles = odometer.milliMiles,
    recordedTotalCents = recordedTotal?.cents,
    // Stored cleaned, so a card number cannot reach the database even if a
    // caller forgot to check first.
    paymentMethodLabel = cleanPaymentLabel,
    filledTank = filledTank,
    notes = notes,
    deletedAt = deletedAt?.toEpochMilli(),
    createdAt = createdAt.toEpochMilli(),
    updatedAt = updatedAt.toEpochMilli(),
)

fun Shift.toEntity(): ShiftEntity = ShiftEntity(
    id = id,
    startedAt = startedAt.toEpochMilli(),
    endedAt = endedAt?.toEpochMilli(),
    label = label,
    homeMilliMiles = homeMiles?.milliMiles,
    unassignedMilliMiles = unassignedMiles?.milliMiles,
    vehicleId = vehicleId,
    notes = notes,
    deletedAt = deletedAt?.toEpochMilli(),
    createdAt = createdAt.toEpochMilli(),
    updatedAt = updatedAt.toEpochMilli(),
)

fun DeliveryService.toEntity(sortOrder: Int = 0): ServiceEntity = ServiceEntity(
    id = id,
    name = name,
    active = active,
    builtIn = builtIn,
    sortOrder = sortOrder,
)

fun Vehicle.toEntity(): VehicleEntity = VehicleEntity(
    id = id,
    label = label,
    fuelUnit = fuelUnit.name,
    nominalMilliMpg = nominalEfficiency?.milliMilesPerGallon,
    tankMilliUnits = tankSize?.milliGallons,
    isDefault = isDefault,
    active = active,
)

fun CostRule.toEntity(): CostRuleEntity = CostRuleEntity(
    id = id,
    label = label,
    basis = basis.name,
    perMileMicroCents = perMile?.microCentsPerMile,
    perHourMicroCents = perHour?.microCentsPerHour,
    perTripCents = perTrip?.cents,
    fixedAmountCents = fixedAmount?.cents,
    period = period?.name,
    allocation = allocation.name,
    effectiveFrom = effectiveFrom?.toString(),
    effectiveTo = effectiveTo?.toString(),
    vehicleId = vehicleId,
    active = active,
)
