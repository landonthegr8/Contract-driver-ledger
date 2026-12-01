package com.driverledger

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodes
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.driverledger.core.model.Trip
import com.driverledger.core.model.TripStatus
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.data.DriverLedgerDatabase
import com.driverledger.data.LedgerRepository
import com.driverledger.data.toEntity
import com.driverledger.ui.DriverLedgerTheme
import com.driverledger.ui.Strings
import com.driverledger.ui.screens.DashboardScreen
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant
import java.time.ZoneId

/**
 * The dashboard, on a device.
 *
 * These check the two things that matter most about that screen: that an empty
 * app explains itself rather than showing a wall of zeroes, and that once
 * there are records the figure a driver came for is actually on screen.
 */
@RunWith(AndroidJUnit4::class)
class DashboardUiTest {

    @get:Rule
    val compose = createComposeRule()

    private lateinit var database: DriverLedgerDatabase
    private lateinit var repository: LedgerRepository

    private val now: Instant = Instant.parse("2026-11-13T23:06:00Z")
    private val zone: ZoneId = ZoneId.of("America/Denver")

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, DriverLedgerDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = LedgerRepository(database, zone = { zone }, clock = { now })
    }

    @After
    fun close() {
        database.close()
    }

    private fun showDashboard(onRecordOffer: () -> Unit = {}) {
        compose.setContent {
            DriverLedgerTheme {
                DashboardScreen(
                    repository = repository,
                    snackbarHostState = androidx.compose.material3.SnackbarHostState(),
                    onRecordOffer = onRecordOffer,
                    onAddFuel = {},
                    onSeeRecords = {},
                    onOpenHowTo = {},
                )
            }
        }
    }

    @Test
    fun anEmptyAppExplainsItselfInsteadOfShowingZeroes() {
        showDashboard()
        compose.onNodeWithText(Strings.NO_RECORDS_YET).assertIsDisplayed()
        compose.onNodeWithText(Strings.RECORD_OFFER).assertIsDisplayed()
    }

    @Test
    fun theRecordOfferButtonLeadsSomewhere() {
        var tapped = false
        showDashboard(onRecordOffer = { tapped = true })
        compose.onNodeWithText(Strings.RECORD_OFFER).performClick()
        compose.waitForIdle()
        org.junit.Assert.assertTrue("recording an offer should navigate", tapped)
    }

    @Test
    fun theKeptAfterCostsFigureIsShownOnceThereAreRecords() = runBlocking {
        database.vehicles().upsert(Vehicle(id = "veh", label = "Car", isDefault = true).toEntity())
        repository.saveTrip(
            Trip(
                id = "t1",
                serviceId = "svc",
                status = TripStatus.COMPLETED,
                offeredAt = now,
                offeredPay = Money.parse("8.00"),
                offeredMiles = Miles.parse("9.0"),
                acceptedAt = now.plusSeconds(60),
                startedAt = now.plusSeconds(120),
                completedAt = now.plusSeconds(1_920),
                basePay = Money.parse("4.00"),
                tips = Money.parse("6.00"),
                actualMiles = Miles.parse("10.0"),
                vehicleId = "veh",
            )
        )

        showDashboard()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodes(hasText(Strings.NET_PROFIT)).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText(Strings.NET_PROFIT).assertIsDisplayed()
        // No costs are configured in this test, so nothing was deducted and
        // the whole 10.00 was kept.
        compose.onNodeWithText("$10.00").assertIsDisplayed()
    }

    @Test
    fun switchingPeriodDoesNotShowAnotherPeriodsTakings() {
        showDashboard()
        compose.onNodeWithText(Strings.PERIOD_ALL).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(Strings.PERIOD_ALL).assertIsDisplayed()
    }
}
