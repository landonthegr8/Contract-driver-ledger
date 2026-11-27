package com.driverledger.core.store

import com.driverledger.core.calc.Ledger
import com.driverledger.core.model.CostRule
import com.driverledger.core.model.DeliveryService
import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.Shift
import com.driverledger.core.model.Trip
import com.driverledger.core.model.Vehicle
import java.time.ZoneId

/** Everything the calculations need, read out of storage in one go. */
data class LedgerSnapshot(
    val trips: List<Trip> = emptyList(),
    val shifts: List<Shift> = emptyList(),
    val services: List<DeliveryService> = emptyList(),
    val vehicles: List<Vehicle> = emptyList(),
    val fuelPurchases: List<FuelPurchase> = emptyList(),
    val costRules: List<CostRule> = emptyList(),
)

/**
 * Where records come from.
 *
 * The calculation core defines this rather than depending on a database, so
 * the same arithmetic runs against Room on a phone, against sample data in a
 * test, and against a store that deliberately fails — which is how the
 * failure path gets tested at all.
 */
fun interface LedgerSource {
    /**
     * Reads every record.
     *
     * @throws StorageFailure when the records cannot be read.
     */
    fun snapshot(): LedgerSnapshot
}

/**
 * Storage could not be read or written.
 *
 * The message is written to be shown to the driver, and [cause] keeps whatever
 * the database actually said so it can go in a bug report.
 */
class StorageFailure(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

/** What came of trying to load the ledger. */
sealed interface LoadOutcome {
    data class Loaded(val ledger: Ledger) : LoadOutcome

    /**
     * Loading failed. The app shows [message] and keeps whatever it had on
     * screen; it never replaces real records with an empty list, because an
     * empty dashboard looks exactly like "you earned nothing" and would send
     * a driver looking for a problem that is not there.
     */
    data class Failed(val message: String, val cause: Throwable?) : LoadOutcome
}

/**
 * Loads and calculates in one step, turning any storage problem into a
 * [LoadOutcome.Failed] rather than letting an exception escape into the UI.
 */
object LedgerLoader {

    fun load(source: LedgerSource, zone: ZoneId = ZoneId.systemDefault()): LoadOutcome =
        try {
            val snapshot = source.snapshot()
            LoadOutcome.Loaded(
                Ledger.build(
                    trips = snapshot.trips,
                    shifts = snapshot.shifts,
                    services = snapshot.services,
                    vehicles = snapshot.vehicles,
                    fuelPurchases = snapshot.fuelPurchases,
                    costRules = snapshot.costRules,
                    zone = zone,
                )
            )
        } catch (failure: StorageFailure) {
            LoadOutcome.Failed(
                // An exception can carry a blank message as well as none at
                // all, and a blank one would reach the driver as an empty
                // error box, so both fall back to something readable.
                message = failure.message?.takeIf { it.isNotBlank() }
                    ?: "Your records could not be read.",
                cause = failure,
            )
        } catch (problem: RuntimeException) {
            // A record that cannot be built — a corrupted row, a value outside
            // its allowed range — must not take the whole screen down.
            LoadOutcome.Failed(
                message = "Some of your records could not be read. Nothing has been changed. " +
                    "Details: " + (problem.message?.takeIf { it.isNotBlank() }
                        ?: problem::class.simpleName ?: "unknown error"),
                cause = problem,
            )
        }
}
