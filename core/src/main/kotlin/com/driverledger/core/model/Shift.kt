package com.driverledger.core.model

import com.driverledger.core.money.Miles
import java.time.Duration
import java.time.Instant

/**
 * A stretch of working time.
 *
 * A shift is what makes "did tonight go well?" answerable. It is recorded
 * rather than guessed, because the gap between logging on and taking the first
 * offer is unpaid time that belongs in the hourly figure.
 *
 * A shift with no end time is still running. Nothing in the app requires a
 * shift: trips not attached to one are still counted in every daily and
 * longer-term total.
 */
data class Shift(
    val id: String,
    val startedAt: Instant,
    val endedAt: Instant? = null,
    val label: String? = null,

    /**
     * The drive home at the end, from wherever the night finished.
     *
     * Optional, and blank is a real answer rather than a missing one. Whether
     * this is business mileage at all is a judgement the driver has to make,
     * not one an app should make for them:
     *
     *  - Some treat the run home as ordinary commuting and would never count
     *    it against the night's earnings.
     *  - Some do not go straight home — groceries, picking someone up — and
     *    then the drive is partly or wholly nothing to do with the work.
     *
     * So nothing is assumed and nothing is estimated. Entering a figure is the
     * decision to count it; leaving it empty leaves it out entirely. A driver
     * who detoured can enter just the direct-route part.
     *
     * It is costed at the fuel rate and the per-mile rules in force, like any
     * other mile. Per-trip, per-hour and standing charges do not apply: no
     * trip was being done and the clock had stopped.
     */
    val homeMiles: Miles? = null,

    /**
     * Miles driven while logged on that no trip accounted for.
     *
     * The run out to where the work is, repositioning between jobs, cruising
     * while waiting for an offer. Every one of them costs fuel and wear, none
     * of them is on any trip, and before this field existed none of them was
     * anywhere at all — a driver could only hide them inside the first trip's
     * mileage to the pickup, which overstates that one trip and understates
     * the rest.
     *
     * Unlike [homeMiles] this is not a judgement call. The driving happened
     * because of the work, during the working time the driver themselves
     * marked. It is kept separate from the drive home for exactly that
     * reason, so a figure nobody has to decide about is never mixed in with
     * one they do.
     *
     * Costed at the fuel rate and the per-mile rules, like any other mile.
     * Per-trip and per-hour costs do not apply: no trip was being done, and
     * the clock is already counted by the shift's own duration.
     */
    val unassignedMiles: Miles? = null,

    val vehicleId: String? = null,
    val notes: String? = null,
    val deletedAt: Instant? = null,
    val createdAt: Instant = startedAt,
    val updatedAt: Instant = startedAt,
) {
    init {
        require(id.isNotBlank()) { "A shift needs an id" }
        require(label == null || label.length <= MAX_LABEL_LENGTH) {
            "A shift label must be $MAX_LABEL_LENGTH characters or fewer"
        }
        require(homeMiles == null || !homeMiles.isNegative) {
            "Mileage driving home cannot be negative"
        }
        require(unassignedMiles == null || !unassignedMiles.isNegative) {
            "Mileage driven off-trip cannot be negative"
        }
        if (endedAt != null) {
            require(!endedAt.isBefore(startedAt)) { "A shift cannot end before it starts" }
        }
    }

    val isOpen: Boolean get() = endedAt == null
    val isDeleted: Boolean get() = deletedAt != null

    /** How long the shift lasted, or null while it is still running. */
    val duration: Duration?
        get() = endedAt?.let { Duration.between(startedAt, it) }

    /** Whether [moment] falls inside this shift. The end is exclusive. */
    fun contains(moment: Instant): Boolean {
        if (moment.isBefore(startedAt)) return false
        val end = endedAt ?: return true
        return moment.isBefore(end)
    }

    companion object {
        const val MAX_LABEL_LENGTH: Int = 60
    }
}
