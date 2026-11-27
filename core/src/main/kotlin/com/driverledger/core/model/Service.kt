package com.driverledger.core.model

/**
 * A delivery platform a driver takes offers from.
 *
 * Services are plain records rather than a fixed enum, because a driver may
 * work a regional platform this app has never heard of, and because a platform
 * can rename itself. The built-in list below is only a convenience for the
 * first run; it carries no integration and no network access of any kind.
 */
data class DeliveryService(
    val id: String,
    val name: String,
    /** False once the driver stops working this platform; history is kept. */
    val active: Boolean = true,
    /** Where the record came from, for display and for import de-duplication. */
    val builtIn: Boolean = false,
) {
    init {
        require(id.isNotBlank()) { "A service needs an id" }
        require(name.isNotBlank()) { "A service needs a name" }
        require(name.length <= MAX_NAME_LENGTH) {
            "A service name must be $MAX_NAME_LENGTH characters or fewer"
        }
    }

    companion object {
        const val MAX_NAME_LENGTH: Int = 60

        /**
         * Platforms offered on first run, purely as a starting list the driver
         * can edit or delete. Being listed here does not mean Contract Driver Ledger
         * talks to the platform: it does not. See `docs/ARCHITECTURE.md`.
         */
        val BUILT_IN_NAMES: List<String> = listOf(
            "DoorDash",
            "Uber Eats",
            "Grubhub",
            "Instacart",
            "Amazon Flex",
            "Spark Driver",
            "Shipt",
            "Roadie",
            "Favor",
            "Gopuff",
            "Waitr",
        )
    }
}
