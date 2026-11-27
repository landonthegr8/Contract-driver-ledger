package com.driverledger.core.model

import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import java.time.Duration
import java.time.Instant

/**
 * Where a delivery offer ended up.
 *
 * One record covers the whole life of an offer, from the moment it appears on
 * the phone to the moment it is finished or thrown away. Keeping declined
 * offers is the point: they are what make an acceptance rate, and what shows
 * whether the offers a platform sends are getting worse.
 */
enum class TripStatus {
    /** Seen and recorded, not yet acted on. */
    OFFERED,

    /** Turned down. Earns nothing, costs nothing, counts in offer statistics. */
    DECLINED,

    /** Taken, still being driven. */
    ACCEPTED,

    /** Finished and paid. */
    COMPLETED,

    /**
     * Taken and then cancelled. Counts in earnings, because a cancelled order
     * is often part-paid and the miles to the pickup were really driven.
     */
    CANCELLED,
    ;

    /** Whether earnings, mileage and costs for this record feed the totals. */
    val countsInEarnings: Boolean
        get() = this == COMPLETED || this == CANCELLED

    /** Whether the driver took the offer. Used for the acceptance rate. */
    val wasAccepted: Boolean
        get() = this == ACCEPTED || this == COMPLETED || this == CANCELLED

    /** Whether the record is finished, one way or the other. */
    val isFinished: Boolean
        get() = this == COMPLETED || this == CANCELLED || this == DECLINED
}

/**
 * A single offer and, if it was taken, the trip that came of it.
 *
 * Every money and distance field is an exact type, never a floating-point
 * number. Optional fields really are optional: a driver recording an offer at
 * a red light can save the service, the pay and the time and fill in the rest
 * later, and every calculation in this app copes with the gaps rather than
 * guessing.
 *
 * Deletion is recorded in [deletedAt] rather than by removing the row, so that
 * a mistaken delete can be undone and so that a later export can still explain
 * a gap in the numbers. `purge` in the storage layer removes it for good.
 */
data class Trip(
    val id: String,
    val serviceId: String,
    val status: TripStatus,

    /** When the offer appeared. The one timestamp that is always required. */
    val offeredAt: Instant,

    /** Pay as the platform advertised it, before tips were known. */
    val offeredPay: Money = Money.ZERO,

    /** Distance as the platform advertised it, when it said. */
    val offeredMiles: Miles? = null,

    val acceptedAt: Instant? = null,
    val startedAt: Instant? = null,
    val completedAt: Instant? = null,

    /** Pay actually received, excluding tips and incentives. Null until known. */
    val basePay: Money? = null,
    val tips: Money? = null,
    val incentives: Money? = null,

    /** Distance actually driven for this trip, including the drive to pickup. */
    val actualMiles: Miles? = null,

    val vehicleId: String? = null,
    val shiftId: String? = null,
    val notes: String? = null,

    val deletedAt: Instant? = null,
    val createdAt: Instant = offeredAt,
    val updatedAt: Instant = offeredAt,
) {
    init {
        require(id.isNotBlank()) { "A trip needs an id" }
        require(serviceId.isNotBlank()) { "A trip needs a service" }
        require(offeredPay.cents >= 0L) { "Offered pay cannot be negative" }
        require(basePay == null || basePay.cents >= 0L) { "Base pay cannot be negative" }
        require(tips == null || tips.cents >= 0L) { "A tip cannot be negative" }
        require(incentives == null || incentives.cents >= 0L) { "An incentive cannot be negative" }
        require(offeredMiles == null || !offeredMiles.isNegative) {
            "Offer-stated mileage cannot be negative"
        }
        require(actualMiles == null || !actualMiles.isNegative) {
            "Actual mileage cannot be negative"
        }
        require(notes == null || notes.length <= MAX_NOTES_LENGTH) {
            "A note must be $MAX_NOTES_LENGTH characters or fewer"
        }
        if (completedAt != null && acceptedAt != null) {
            require(!completedAt.isBefore(acceptedAt)) {
                "A trip cannot finish before it was accepted"
            }
        }
    }

    val isDeleted: Boolean get() = deletedAt != null

    /**
     * Pay plus tips plus incentives: everything the platform actually paid.
     *
     * Missing parts count as zero, so a trip saved with only a tip still
     * produces a usable figure rather than nothing at all. A trip the driver
     * declined earns nothing, whatever is in the fields.
     */
    val grossEarnings: Money
        get() = if (!status.countsInEarnings) {
            Money.ZERO
        } else {
            (basePay ?: Money.ZERO) + (tips ?: Money.ZERO) + (incentives ?: Money.ZERO)
        }

    /**
     * The mileage used for costing: what was really driven when known, and the
     * offer's figure only as a fallback. Which one was used is reported in the
     * trip's costing result, never hidden.
     */
    val billableMiles: Miles?
        get() = actualMiles ?: offeredMiles

    /** How much further the trip turned out to be than the offer claimed. */
    val mileageVariance: Miles?
        get() {
            val actual = actualMiles ?: return null
            val offered = offeredMiles ?: return null
            return actual - offered
        }

    /** How long the trip took, when both ends are known. */
    val activeDuration: Duration?
        get() {
            val from = startedAt ?: acceptedAt ?: return null
            val to = completedAt ?: return null
            val elapsed = Duration.between(from, to)
            return if (elapsed.isNegative) null else elapsed
        }

    companion object {
        const val MAX_NOTES_LENGTH: Int = 2_000
    }
}
