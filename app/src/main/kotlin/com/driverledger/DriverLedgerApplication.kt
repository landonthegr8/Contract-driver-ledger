package com.driverledger

import android.app.Application
import com.driverledger.data.DriverLedgerDatabase
import com.driverledger.data.LedgerRepository
import com.driverledger.data.SeedData

/**
 * Holds the database and the repository for the life of the process.
 *
 * There is no dependency-injection framework here on purpose. The app has
 * exactly two long-lived objects, and a framework to hand them out would be
 * more machinery than the problem has. A new screen reaches them through
 * [repository]; a test builds its own with an in-memory database.
 */
class DriverLedgerApplication : Application() {

    val database: DriverLedgerDatabase by lazy { DriverLedgerDatabase.build(this) }

    val repository: LedgerRepository by lazy { LedgerRepository(database) }

    override fun onCreate() {
        super.onCreate()
        // The starting list of platforms, vehicles and typical running costs,
        // written once on first run and never forced on the driver again.
        SeedData.installIfEmpty(database)
    }
}
