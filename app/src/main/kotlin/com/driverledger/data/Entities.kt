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
    /**
     * How long the platform claimed the job would take, in seconds. Added in
     * schema 5 as nullable: a trip written earlier never recorded the claim,
     * which is different from a platform that made none.
     */
    @ColumnInfo(name = "offered_seconds") val offeredSeconds: Long? = null,

    @ColumnInfo(name = "accepted_at") val acceptedAt: Long?,
    /**
     * Walking into the store, for a shop-and-deliver order. Added in schema 2
     * as nullable, so every trip written by schema 1 is still valid.
     */
    @ColumnInfo(name = "shopping_started_at") val shoppingStartedAt: Long? = null,
    /** How many items the order was. Nullable: unknown is not zero. */
    @ColumnInfo(name = "item_count") val itemCount: Int? = null,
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

    /**
     * Why a taken job ended before it was delivered. Added in schema 6 as
     * nullable: null is every trip that ran normally, and every trip written
     * before the app could tell the two kinds of termination apart.
     */
    @ColumnInfo(name = "end_reason") val endReason: String? = null,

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
    /**
     * Miles driven on shift that no trip accounted for. Added in schema 4 as
     * nullable, so every shift written by an earlier schema reads back as
     * "none recorded", which is what it was.
     */
    @ColumnInfo(name = "unassigned_milli_miles") val unassignedMilliMiles: Long? = null,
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
    /**
     * Thousandths of a gallon or litre the tank holds. Added in schema 3 as
     * nullable, so every vehicle written by an earlier schema is still valid
     * and reads back as "not known", which for most drivers it is.
     */
    @ColumnInfo(name = "tank_milli_units") val tankMilliUnits: Long? = null,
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

/**
 * One drive measured by GPS.
 *
 * Kept apart from the trip's own mileage columns on purpose. A trip's
 * `actual_milli_miles` is the figure used in every calculation, whether the
 * driver typed it or accepted a measurement; this table is the record of where
 * a measured one came from, and of how much the receiver threw away getting
 * it. Without that a measured 7.4 and a typed 7.4 would be indistinguishable
 * afterwards, in the app and in the export.
 *
 * No positions are stored. There is no column for a latitude anywhere in this
 * schema, and there never should be: the trace exists only in memory while the
 * drive is recording. This is the distance and the confidence, nothing else.
 *
 * No foreign keys, like the rest of this schema. A trip is soft-deleted rather
 * than removed, so a key would buy nothing and would make an undo harder.
 */
@Entity(
    tableName = "drive_recordings",
    indices = [Index("trip_id"), Index("shift_id"), Index("started_at")],
)
data class DriveRecordingEntity(
    @PrimaryKey val id: String,

    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long,

    /** The measured distance, in thousandths of a mile. */
    @ColumnInfo(name = "milli_miles") val milliMiles: Long,

    /** How many positions were believed, and how many were dropped. */
    @ColumnInfo(name = "counted_fixes") val countedFixes: Int,
    @ColumnInfo(name = "discarded_fixes") val discardedFixes: Int,

    /**
     * Whether the measurement flagged itself as not worth trusting: fewer than
     * two usable positions, or more thrown away than kept.
     */
    @ColumnInfo(name = "doubtful") val doubtful: Boolean,

    /** What it was attached to, if the driver attached it to anything. */
    @ColumnInfo(name = "trip_id") val tripId: String? = null,
    @ColumnInfo(name = "leg") val leg: String? = null,
    @ColumnInfo(name = "shift_id") val shiftId: String? = null,

    /**
     * What the driver said the distance really was, in thousandths of a mile.
     *
     * Added in schema 7, and null on everything except a run taken purely to
     * check the measuring. One figure the phone worked out, one the car did,
     * and the ratio between them is the only evidence that exists about
     * whether this app's mileage means anything. Nothing is costed from it.
     */
    @ColumnInfo(name = "reference_milli_miles") val referenceMilliMiles: Long? = null,

    @ColumnInfo(name = "created_at") val createdAt: Long,
)
