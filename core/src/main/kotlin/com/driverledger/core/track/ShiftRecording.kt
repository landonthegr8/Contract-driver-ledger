package com.driverledger.core.track

import com.driverledger.core.money.Miles

/**
 * Miles measured since a shift started, and how many a trip has taken.
 *
 * A driver presses Start shift and drives. Sometimes an offer arrives before
 * they get where they were going, so the drive that began as "going to work"
 * turns, part way along, into the drive to a pickup. The recording cannot know
 * that in advance and must not have to: it keeps one running total, and a trip
 * **claims** miles out of it when the driver says so.
 *
 * Whatever is never claimed is what the shift really drove on no trip at all —
 * the run out, repositioning, cruising while waiting — which is exactly what
 * [com.driverledger.core.model.Shift.unassignedMiles] is for.
 *
 * The rule lives here, in arithmetic with no storage and no Android anywhere
 * near it, because getting it wrong means a driver's miles are either counted
 * twice or lost, and that is not something to find out from a phone.
 */
data class ShiftRecording(
    /** Everything measured since the shift started. Only ever grows. */
    val recorded: Miles = Miles.ZERO,

    /** How much of it trips have already taken. Never more than [recorded]. */
    val claimed: Miles = Miles.ZERO,
) {
    init {
        require(!recorded.isNegative) { "A recording cannot have measured less than nothing" }
        require(!claimed.isNegative) { "A trip cannot have claimed less than nothing" }
        require(claimed <= recorded) {
            "Trips cannot have claimed more miles than were measured"
        }
    }

    /** What no trip has taken: the miles that belong to the shift itself. */
    val unclaimed: Miles get() = recorded - claimed

    val hasUnclaimed: Boolean get() = unclaimed.isPositive

    /** Adds newly measured distance. */
    fun record(moreMiles: Miles): ShiftRecording {
        require(!moreMiles.isNegative) { "A recording cannot go backwards" }
        return copy(recorded = recorded + moreMiles)
    }

    /**
     * Hands [miles] to a trip.
     *
     * Asking for more than is left takes everything that is left rather than
     * refusing. A driver who taps "use the miles since I started" after the
     * total has been nudged by a stray reading should get their drive, not an
     * error — and over-claiming is the one outcome that must be impossible,
     * because it would invent mileage that was never driven.
     */
    fun claim(miles: Miles): Claimed {
        require(!miles.isNegative) { "A trip cannot claim less than nothing" }
        val taken = if (miles > unclaimed) unclaimed else miles
        return Claimed(
            taken = taken,
            remaining = copy(claimed = claimed + taken),
        )
    }

    /** Takes everything not yet claimed, for the trip about to be saved. */
    fun claimAll(): Claimed = claim(unclaimed)

    /** The outcome of a claim: what the trip got, and what is left over. */
    data class Claimed(val taken: Miles, val remaining: ShiftRecording)

    companion object {
        val NOTHING: ShiftRecording = ShiftRecording()
    }
}
