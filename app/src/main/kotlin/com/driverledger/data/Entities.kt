package com.driverledger.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The stored shape of every record.
 *
 * These are deliberately not the same classes as the ones in `:core`. Each
 * column holds a plain primitive — a count of cents, a count of thousandths
 * of a mile, a count of milliseconds, an enum's name — because that is what
 * SQLite can store losslessly and compare correctly, and because a column of
 * integers will still be readable by anything, years from now, if this app is
 * long gone.
 *
 * Mappers in `Mappers.kt` do the conversion in one place, so a change to a
 * stored column is visible as a change to a mapper rather than quietly
 * altering the arithmetic.
 *
 * Every column added after version 1 must be nullable or carry a default, so
 * that a database already on a phone keeps working. See
 * `DriverLedgerDatabase` for the migration rules.
 */
@Entity(
    tableName = "trips",
    indices = [
        Index("offered_at"),
        Index("completed_at"),
        Index("service_id"),
        Index("shift_id"),
        Index("deleted_at"),
    ],
)
data class TripEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "service_id") val serviceId: String,
    val status: String,

    @ColumnInfo(name = "offered_at") val offeredAt: Long,
    @ColumnInfo(name = "offered_pay_cents") val offeredPayCents: Long,
    @ColumnInfo(name = "offered_milli_miles") val offeredMilliMiles: Long?,

    @ColumnInfo(name = "accepted_at") val acceptedAt: Long?,
    @ColumnInfo(name = "started_at") val startedAt: Long?,
    @ColumnInfo(name = "completed_at") val completedAt: Long?,

    @ColumnInfo(name = "base_pay_cents") val basePayCents: Long?,
    @ColumnInfo(name = "tips_cents") val tipsCents: Long?,
    @ColumnInfo(name = "incentives_cents") val incentivesCents: Long?,
    /** The unpaid drive to the pickup. Nullable: unknown is not zero. */
    @ColumnInfo(name = "pickup_milli_miles") val pickupMilliMiles: Long? = null,
    /** The paid leg, pickup to customer. */
    @ColumnInfo(name = "actual_milli_miles") val actualMilliMiles: Long?,
    /** The unpaid drive away afterwards. Nullable: unknown is not zero. */
    @ColumnInfo(name = "return_milli_miles") val returnMilliMiles: Long? = null,

    @ColumnInfo(name = "vehicle_id") val vehicleId: String?,
    @ColumnInfo(name = "shift_id") val shiftId: String?,
    val notes: String?,

    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "fuel_purchases",
    indices = [Index("purchased_at"), Index("vehicle_id"), Index("deleted_at")],
)
data class FuelPurchaseEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "vehicle_id") val vehicleId: String,
    @ColumnInfo(name = "purchased_at") val purchasedAt: Long,

    /** Micro-cents for every gallon, so a 3.459 pump price survives exactly. */
    @ColumnInfo(name = "price_micro_cents_per_unit") val priceMicroCentsPerUnit: Long,

    /** Thousandths of a gallon or litre. */
    @ColumnInfo(name = "volume_milli_units") val volumeMilliUnits: Long,

    /** Thousandths of a mile. */
    @ColumnInfo(name = "odometer_milli_miles") val odometerMilliMiles: Long,

    @ColumnInfo(name = "recorded_total_cents") val recordedTotalCents: Long?,
    @ColumnInfo(name = "payment_method_label") val paymentMethodLabel: String?,
    @ColumnInfo(name = "filled_tank") val filledTank: Boolean,
    val notes: String?,

    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(
    tableName = "shifts",
    indices = [Index("started_at"), Index("deleted_at")],
)
data class ShiftEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long?,
    val label: String?,
    /**
     * The drive home at the end. Nullable, and null is meaningful: it means
     * the driver chose not to count it, not that it was zero.
     */
    @ColumnInfo(name = "home_milli_miles") val homeMilliMiles: Long? = null,
    @ColumnInfo(name = "vehicle_id") val vehicleId: String?,
    val notes: String?,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long?,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long,
)

@Entity(tableName = "services")
data class ServiceEntity(
    @PrimaryKey val id: String,
    val name: String,
    val active: Boolean,
    @ColumnInfo(name = "built_in") val builtIn: Boolean,
    @ColumnInfo(name = "sort_order") val sortOrder: Int,
)

@Entity(tableName = "vehicles")
data class VehicleEntity(
    @PrimaryKey val id: String,
    val label: String,
    @ColumnInfo(name = "fuel_unit") val fuelUnit: String,
    /** Thousandths of a mile per gallon, as stated by the driver. */
    @ColumnInfo(name = "nominal_milli_mpg") val nominalMilliMpg: Long?,
    @ColumnInfo(name = "is_default") val isDefault: Boolean,
    val active: Boolean,
)

@Entity(tableName = "cost_rules")
data class CostRuleEntity(
    @PrimaryKey val id: String,
    val label: String,
    val basis: String,

    @ColumnInfo(name = "per_mile_micro_cents") val perMileMicroCents: Long?,
    @ColumnInfo(name = "per_hour_micro_cents") val perHourMicroCents: Long?,
    @ColumnInfo(name = "per_trip_cents") val perTripCents: Long?,
    @ColumnInfo(name = "fixed_amount_cents") val fixedAmountCents: Long?,
    val period: String?,
    val allocation: String,

    /** ISO-8601 dates, stored as text so they read correctly in a dump. */
    @ColumnInfo(name = "effective_from") val effectiveFrom: String?,
    @ColumnInfo(name = "effective_to") val effectiveTo: String?,

    @ColumnInfo(name = "vehicle_id") val vehicleId: String?,
    val active: Boolean,
)
