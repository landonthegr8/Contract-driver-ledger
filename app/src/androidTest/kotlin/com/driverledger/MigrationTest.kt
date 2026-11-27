package com.driverledger

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.driverledger.data.DriverLedgerDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A tripwire for the database version.
 *
 * At version 1 there is nothing to migrate, so there is no migration to test
 * yet. What there is worth guarding is the rule: a driver's records must
 * survive every update. This test fails the moment the version is raised
 * without a migration being added alongside it, which is exactly when someone
 * is most likely to reach for `fallbackToDestructiveMigration` and quietly
 * empty a year of someone's work.
 *
 * When version 2 arrives, add the real migration test next to this one,
 * following the pattern in the Room documentation: create the version 1
 * database with [helper], write a row, run the migration, read the row back.
 *
 * Note: `MigrationTestHelper`'s constructor has changed shape between Room
 * releases, and this file has not been compiled (see docs/SETUP.md). If it
 * does not compile on the first Android build, check the signature for the
 * Room version in `gradle/libs.versions.toml`; the two tests below that use
 * only `Room.inMemoryDatabaseBuilder` do not depend on it.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        DriverLedgerDatabase::class.java,
        emptyList(),
        FrameworkSQLiteOpenHelperFactory(),
    )

    @Test
    fun everyVersionAfterTheFirstHasAMigration() {
        // One migration per version step, starting from version 2.
        val expectedMigrations = DriverLedgerDatabase.VERSION - 1
        assertEquals(
            "Raising the database version needs a migration added to " +
                "DriverLedgerDatabase.MIGRATIONS. Never use " +
                "fallbackToDestructiveMigration: it would erase a driver's records.",
            expectedMigrations,
            DriverLedgerDatabase.MIGRATIONS.size,
        )
    }

    @Test
    fun theDatabaseOpensAtTheCurrentVersion() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, DriverLedgerDatabase::class.java)
            .build()
        database.openHelper.writableDatabase.use { open ->
            assertEquals(DriverLedgerDatabase.VERSION, open.version)
        }
        database.close()
    }

    @Test
    fun allSixTablesExist() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val database = Room.inMemoryDatabaseBuilder(context, DriverLedgerDatabase::class.java)
            .build()
        val names = mutableListOf<String>()
        database.openHelper.writableDatabase.query(
            "SELECT name FROM sqlite_master WHERE type='table'"
        ).use { cursor ->
            while (cursor.moveToNext()) names.add(cursor.getString(0))
        }
        listOf("trips", "fuel_purchases", "shifts", "services", "vehicles", "cost_rules")
            .forEach { table ->
                assertTrue("table $table should exist, found $names", table in names)
            }
        database.close()
    }
}
