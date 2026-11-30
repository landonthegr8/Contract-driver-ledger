package com.driverledger.core.model

import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerHour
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
 * How a job that was taken on ended before it was delivered.
 *
 * Both of these are the driver terminating the trip themselves, part way
 * through, and they differ in exactly one thing: what the platform pays.
 * Recorded as well as costed, because "how often am I having to return things,
 * and on which platform" is a question worth being able to ask, and without
 * this the two outcomes are indistinguishable afterwards except by the money.
 */
enum class TripEndReason(val label: String) {
    /**
     * Called it, got nothing, and kept whatever was in the car.
     *
     * Something went wrong that was nobody's fault to sort out, and the
     * platform usually lets the driver keep whatever small thing they have
     * rather than making them drive it anywhere. So there is no return drive
     * here, and that is the real difference from the other one — not only
     * that it paid nothing.
     */
    TERMINATED_NO_PAY("Terminated, no pay"),

    /**
     * Called it, and the items have to go back to the store.
     *
     * Pays the base and takes the tip away, and — the part that costs the
     * driver twice — the drive back to the store still has to happen. Those
     * miles are unpaid and they are real, so they belong in the return leg
     * like any other driving, and the app has to catch them at the moment the
     * job is terminated because that is before the drive has happened.
     */
    TERMINATED_WITH_RETURN("Terminated with return, base pay only"),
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

    /**
     * How long the platform said the job would take.
     *
     * The second claim an offer makes, and until this existed the app checked
     * only the first. A batch of twenty-five parcels billed as an hour and
     * three quarters that takes three hours is not a small error: it is the
     * difference between an offer that implies a liveable hourly rate and one
     * that does not, and it is the figure a driver is deciding on when they
     * tap accept.
     *
     * Like [offeredMiles] this is what was *claimed*, never what happened.
     * Nothing is costed from it and no total is built on it. It exists to be
     * held against [activeDuration] afterwards.
     */
    val offeredDuration: Duration? = null,

    val acceptedAt: Instant? = null,

    /**
     * When the shopping started: the moment of walking into the store.
     *
     * Only for a shop-and-deliver order, where the job is not just carrying
     * something but finding it first. On DoorDash and Spark these sit in the
     * same queue as ordinary deliveries and pay one figure for both halves,
     * which is how an offer that looks fine turns into forty minutes in an
     * aisle.
     *
     * Left null for an ordinary delivery. Set, it makes [shoppingDuration]
     * available and it starts [activeDuration], because time spent shopping
     * is time spent working.
     */
    val shoppingStartedAt: Instant? = null,

    /**
     * How many items the order was.
     *
     * The number that makes a shop order comparable to any other: forty items
     * for twenty dollars and four items for twenty dollars are not the same
     * job, and nothing else in these records would tell them apart.
     */
    val itemCount: Int? = null,

    /**
     * When the delivery leg began: leaving the store with the goods.
     *
     * For a shop-and-deliver order this is the end of shopping, not the start
     * of the job. [shoppingStartedAt] is the start of the job.
     */
    val startedAt: Instant? = null,
    val completedAt: Instant? = null,

    /** Pay actually received, excluding tips and incentives. Null until known. */
    val basePay: Money? = null,
    val tips: Money? = null,
    val incentives: Money? = null,

    /**
     * The unpaid drive **to** the pickup: from wherever you were — home, a
     * waiting zone, the last customer's street — to the store.
     *
     * An offer quotes the distance it is about to send you, not the distance
     * you must cover to reach the food. Those miles come out of the driver's
     * tank all the same.
     */
    val pickupMiles: Miles? = null,

    /**
     * The delivery itself: from the pickup to the customer. This is the leg an
     * offer's stated mileage is about, and the one to compare against it.
     */
    val actualMiles: Miles? = null,

    /**
     * The unpaid drive **afterwards** — back to a store, back to a waiting
     * zone, or home at the end of the night.
     */
    val returnMiles: Miles? = null,

    /**
     * Why a taken job ended before it was delivered, when it did.
     *
     * Null for anything that ran normally. Only meaningful on a cancelled
     * trip, which is what a terminated one is: the miles were driven and
     * whatever was paid counts, which is exactly what [TripStatus.CANCELLED]
     * already means.
     */
    val endReason: TripEndReason? = null,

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
        require(offeredDuration == null || !offeredDuration.isNegative) {
            "An offer cannot claim a job takes less than no time"
        }
        require(actualMiles == null || !actualMiles.isNegative) {
            "Actual mileage cannot be negative"
        }
        require(returnMiles == null || !returnMiles.isNegative) {
            "Return mileage cannot be negative"
        }
        require(pickupMiles == null || !pickupMiles.isNegative) {
            "Mileage to the pickup cannot be negative"
        }
        require(notes == null || notes.length <= MAX_NOTES_LENGTH) {
            "A note must be $MAX_NOTES_LENGTH characters or fewer"
        }
        if (completedAt != null && acceptedAt != null) {
            require(!completedAt.isBefore(acceptedAt)) {
                "A trip cannot finish before it was accepted"
            }
        }

        // Against the offer, not just against the acceptance.
        //
        // These were checked only against acceptedAt, which is optional -- so
        // a CSV import with no "Accepted time" column could store a trip that
        // finished, or was shopped for, before the offer for it had even
        // arrived. The form checked it; the model did not, and the model is
        // what the import goes through. offeredAt is never null, so these
        // always apply.
        if (completedAt != null) {
            require(!completedAt.isBefore(offeredAt)) {
                "A trip cannot finish before the offer arrived"
            }
        }
        if (startedAt != null) {
            require(!startedAt.isBefore(offeredAt)) {
                "A trip cannot start before the offer arrived"
            }
        }
        if (shoppingStartedAt != null) {
            require(!shoppingStartedAt.isBefore(offeredAt)) {
                "The shopping cannot start before the offer arrived"
            }
        }
        require(endReason == null || status == TripStatus.CANCELLED) {
            "Only a cancelled trip can say why it ended early"
        }
        require(itemCount == null || itemCount >= 0) {
            "An order cannot have fewer than no items"
        }
        if (shoppingStartedAt != null && acceptedAt != null) {
            require(!shoppingStartedAt.isBefore(acceptedAt)) {
                "Shopping cannot start before the offer was accepted"
            }
        }
        if (shoppingStartedAt != null && startedAt != null) {
            require(!startedAt.isBefore(shoppingStartedAt)) {
                "The delivery cannot start before the shopping did"
            }
        }
        if (shoppingStartedAt != null && completedAt != null) {
            require(!completedAt.isBefore(shoppingStartedAt)) {
                "A trip cannot finish before the shopping started"
            }
        }
    }

    /** True when the driver called the job off part way through. */
    val wasTerminated: Boolean get() = endReason != null

    /** True when this was a shop-and-deliver order rather than a straight delivery. */
    val isShopAndDeliver: Boolean
        get() = shoppingStartedAt != null || itemCount != null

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
     * The miles driven to earn the pay, before the return leg: what was really
     * driven when known, and the offer's figure only as a fallback. Which one
     * was used is reported in the trip's costing result, never hidden.
     */
    val earningMiles: Miles?
        get() = actualMiles ?: offeredMiles

    /**
     * The driving nobody paid for: to the pickup, and away again afterwards.
     *
     * Null only when neither leg has been recorded, so that "not recorded" and
     * "none" stay distinguishable.
     */
    val unpaidMiles: Miles?
        get() {
            val there = pickupMiles
            val back = returnMiles
            return when {
                there != null && back != null -> there + back
                there != null -> there
                else -> back
            }
        }

    /**
     * Every mile this trip put on the car: to the pickup, on to the customer,
     * and away again. **This is what fuel and per-mile costs are worked out
     * from**, and what should match the odometer.
     *
     * Three separate legs rather than one total, because the shape is the
     * point. A $7 offer for 4 "miles" that takes 3 to reach, 5 to deliver and
     * 4 to get back from is a 12-mile job, and no screen that shows a single
     * mileage figure will ever make that obvious.
     *
     * Non-null whenever any leg is known, since any one of them costs fuel.
     *
     * Null for an offer that was declined or is still undecided. Those records
     * keep whatever mileage the offer claimed, because that is what makes an
     * acceptance rate meaningful, but no car ever moved for them — so
     * reporting "all miles driven" against one would be a plain untruth, in
     * the app and in the exported spreadsheet alike.
     */
    val billableMiles: Miles?
        get() {
            if (!status.countsInEarnings) return null
            val legs = listOfNotNull(pickupMiles, earningMiles, returnMiles)
            return if (legs.isEmpty()) null else Miles.sum(legs)
        }

    /**
     * How much further the trip turned out to be than the offer claimed.
     *
     * Compares the paid leg against the offer's claim only. The return leg is
     * excluded on purpose: the offer never claimed to cover it, so counting it
     * here would overstate how badly the platform understated the distance.
     */
    val mileageVariance: Miles?
        get() {
            val actual = actualMiles ?: return null
            val offered = offeredMiles ?: return null
            return actual - offered
        }

    /**
     * What the offer implied you would earn an hour, if it had been right.
     *
     * The platform's own two numbers divided by each other: the pay it
     * advertised over the time it claimed. This is the figure a driver is
     * really being shown when they look at an offer, even though no platform
     * displays it, and it is the one worth holding against what they actually
     * got.
     */
    val impliedHourly: MoneyPerHour?
        get() {
            val claimed = offeredDuration ?: return null
            if (claimed.isZero || claimed.isNegative) return null
            return MoneyPerHour.from(offeredPay, claimed)
        }

    /** What the job really paid an hour, counting every minute it took. */
    val actualHourly: MoneyPerHour?
        get() {
            if (!status.countsInEarnings) return null
            val took = activeDuration ?: return null
            if (took.isZero) return null
            return MoneyPerHour.from(grossEarnings, took)
        }

    /**
     * How much longer the job took than the offer claimed.
     *
     * Positive when it overran, which is the direction that costs the driver.
     * Null unless both the claim and the reality are known.
     */
    val durationVariance: Duration?
        get() {
            val claimed = offeredDuration ?: return null
            val took = activeDuration ?: return null
            return took.minus(claimed)
        }

    /**
     * How long the trip took, when both ends are known.
     *
     * Starts at the shopping if there was any. A shop-and-deliver order that
     * measured only from leaving the store would hide the longest part of the
     * job and overstate what the driver earned per hour, which is the exact
     * mistake this app exists to stop.
     */
    val activeDuration: Duration?
        get() {
            val from = shoppingStartedAt ?: startedAt ?: acceptedAt ?: return null
            val to = completedAt ?: return null
            val elapsed = Duration.between(from, to)
            return if (elapsed.isNegative) null else elapsed
        }

    /**
     * Time spent shopping, when both ends of it are known.
     *
     * Runs to the start of the delivery, or to the end of the trip if the
     * driver never marked leaving the store.
     */
    val shoppingDuration: Duration?
        get() {
            val from = shoppingStartedAt ?: return null
            val to = startedAt ?: completedAt ?: return null
            val elapsed = Duration.between(from, to)
            return if (elapsed.isNegative) null else elapsed
        }

    /**
     * Seconds of shopping per item, when there is enough to divide.
     *
     * Kept as a plain Double because it is a diagnostic the driver reads, not
     * money, and nothing is ever multiplied back out of it.
     */
    val secondsPerItem: Double?
        get() {
            val items = itemCount ?: return null
            if (items <= 0) return null
            val shopping = shoppingDuration ?: return null
            return shopping.seconds.toDouble() / items
        }

    /**
     * What the order paid for each item shopped, when both are known.
     *
     * The average, to the nearest cent. It was the first share of an exact
     * allocation, which is a different question: splitting $12.00 across 34
     * items hands 36 cents to the first ten of them and 35 to the rest, so
     * reading the first share reported 36 and flattered the order by a third
     * of a cent. 35 is the nearest true answer and the one a driver means.
     */
    val payPerItem: Money?
        get() {
            val items = itemCount ?: return null
            if (items <= 0) return null
            if (!status.countsInEarnings) return null
            return grossEarnings.dividedBy(items.toLong())
        }

    companion object {
        const val MAX_NOTES_LENGTH: Int = 2_000
    }
}
