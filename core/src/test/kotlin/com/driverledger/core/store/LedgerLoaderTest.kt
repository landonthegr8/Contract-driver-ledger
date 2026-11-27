package com.driverledger.core.store

import com.driverledger.core.demo.DemoData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertSame
import kotlin.test.assertTrue

class LedgerLoaderTest {

    @Test
    fun `a healthy store loads and calculates`() {
        val outcome = LedgerLoader.load({ DemoData.snapshot() }, DemoData.ZONE)
        val loaded = assertIs<LoadOutcome.Loaded>(outcome)
        assertTrue(loaded.ledger.trips.isNotEmpty())
        assertTrue(loaded.ledger.overall().netProfit.cents != 0L)
    }

    @Test
    fun `an empty store loads to an empty ledger, not an error`() {
        val outcome = LedgerLoader.load({ LedgerSnapshot() })
        val loaded = assertIs<LoadOutcome.Loaded>(outcome)
        assertTrue(loaded.ledger.trips.isEmpty())
        assertTrue(loaded.ledger.overall().isEmpty)
    }

    // ---- the failure path ---------------------------------------------------

    @Test
    fun `a storage failure is reported, not thrown at the screen`() {
        val boom = StorageFailure("The database file is locked by another process.")
        val outcome = LedgerLoader.load({ throw boom })

        val failed = assertIs<LoadOutcome.Failed>(outcome)
        assertEquals("The database file is locked by another process.", failed.message)
        assertSame(boom, failed.cause)
    }

    @Test
    fun `a storage failure with no message still produces something readable`() {
        val outcome = LedgerLoader.load({ throw StorageFailure("") })
        val failed = assertIs<LoadOutcome.Failed>(outcome)
        assertTrue(failed.message.isNotBlank())
    }

    @Test
    fun `a corrupted row is reported and nothing is silently dropped`() {
        // A row whose stored values cannot make a valid record: exactly what a
        // half-written database or a bad restore produces.
        val outcome = LedgerLoader.load({
            throw IllegalArgumentException("Offered pay cannot be negative")
        })

        val failed = assertIs<LoadOutcome.Failed>(outcome)
        assertTrue(failed.message.contains("Offered pay cannot be negative"))
        assertTrue(failed.message.contains("Nothing has been changed"))
    }

    @Test
    fun `a failure never comes back as an empty ledger`() {
        // An empty dashboard is indistinguishable from "you earned nothing",
        // so a read failure must never be presented as no records.
        val outcome = LedgerLoader.load({ throw StorageFailure("disk gone") })
        assertIs<LoadOutcome.Failed>(outcome)
    }

    @Test
    fun `an error that is not a storage problem is not swallowed`() {
        // Errors, as opposed to exceptions, mean the process is in trouble and
        // must not be hidden behind a friendly message.
        try {
            LedgerLoader.load({ throw OutOfMemoryError("heap") })
            kotlin.test.fail("an OutOfMemoryError should not be caught")
        } catch (expected: OutOfMemoryError) {
            assertEquals("heap", expected.message)
        }
    }
}
