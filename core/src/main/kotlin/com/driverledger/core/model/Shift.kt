package com.driverledger.core.model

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
