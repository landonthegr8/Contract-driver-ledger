package com.driverledger.core.track

/**
 * Which drive of a trip a measurement belongs to.
 *
 * In `:core` rather than beside the recorder, because the leg of a trip is a
 * fact about the trip, not about the hardware that measured it. The names are
 * written to the database and read back out into the spreadsheet, so they
 * exist in exactly one place: a second list of them somewhere else would drift
 * from this one, and the first anybody would know of it is a column of blanks
 * in an export.
 */
enum class DriveLeg {
    /** Unpaid: the drive to the shop or restaurant. */
    PICKUP,

    /** The delivery itself, which is the part the offer pays for. */
    DELIVERY,

    /** Unpaid: the drive away afterwards. */
    RETURN,

    /** Unpaid, and only counted if the driver says so: the drive home. */
    HOME,
    ;

    /** How this reads in the exported spreadsheet. */
    val exportLabel: String
        get() = when (this) {
            PICKUP -> "To the pickup"
            DELIVERY -> "To the customer"
            RETURN -> "Away afterwards"
            HOME -> "Home at the end"
        }

    companion object {
        /** The leg of this name, or null — for reading a name out of storage. */
        fun named(name: String?): DriveLeg? =
            entries.firstOrNull { it.name == name }
    }
}
