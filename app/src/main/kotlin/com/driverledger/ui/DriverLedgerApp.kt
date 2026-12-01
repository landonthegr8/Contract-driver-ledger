package com.driverledger.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.driverledger.data.LedgerRepository
import com.driverledger.ui.screens.CostsScreen
import com.driverledger.ui.screens.DashboardScreen
import com.driverledger.ui.screens.DataScreen
import com.driverledger.ui.screens.FuelEditScreen
import com.driverledger.ui.screens.FuelListScreen
import com.driverledger.ui.screens.HowToScreen
import com.driverledger.ui.screens.MeasuringCheckScreen
import com.driverledger.ui.screens.RecordsScreen
import com.driverledger.ui.screens.ServicesScreen
import com.driverledger.ui.screens.SetupScreen
import com.driverledger.ui.screens.TripEditScreen
import com.driverledger.ui.screens.VehiclesScreen

/** Every place the app can be. */
object Routes {
    const val DASHBOARD = "dashboard"
    const val RECORDS = "records"
    const val FUEL = "fuel"
    const val SETUP = "setup"

    const val TRIP_NEW = "trip/new"
    const val TRIP_EDIT = "trip/edit"
    const val FUEL_NEW = "fuel/new"
    const val FUEL_EDIT = "fuel/edit"
    const val SERVICES = "services"
    const val VEHICLES = "vehicles"
    const val MEASURING_CHECK = "measuring-check"
    const val HOW_TO = "how-to"
    const val COSTS = "costs"
    const val DATA = "data"

    fun tripEdit(id: String): String = "$TRIP_EDIT/$id"
    fun fuelEdit(id: String): String = "$FUEL_EDIT/$id"
}

private data class Tab(
    val route: String,
    val label: String,
    val icon: ImageVector,
)

private val tabs = listOf(
    Tab(Routes.DASHBOARD, Strings.TAB_DASHBOARD, Icons.Filled.Timeline),
    Tab(Routes.RECORDS, Strings.TAB_RECORDS, Icons.Filled.DateRange),
    Tab(Routes.FUEL, Strings.TAB_FUEL, Icons.Filled.LocalGasStation),
    Tab(Routes.SETUP, Strings.TAB_SETTINGS, Icons.Filled.Settings),
)

/**
 * The whole app.
 *
 * Four tabs, each doing one job, and forms opened on top of them. The
 * dashboard answers "how is it going", Records holds the detail, Fuel holds
 * the receipts, Setup holds everything that is configuration rather than a
 * record. Nothing asks the driver to do two jobs on one screen.
 */
@Composable
fun DriverLedgerApp(repository: LedgerRepository) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            // The tab bar is hidden on forms, so a half-finished entry cannot
            // be navigated away from by accident.
            val onATab = tabs.any { tab ->
                currentRoute?.hierarchy?.any { it.route == tab.route } == true
            }
            if (onATab) {
                NavigationBar {
                    tabs.forEach { tab ->
                        val selected =
                            currentRoute?.hierarchy?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.DASHBOARD,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.DASHBOARD) {
                DashboardScreen(
                    repository = repository,
                    snackbarHostState = snackbarHostState,
                    onRecordOffer = { navController.navigate(Routes.TRIP_NEW) },
                    onAddFuel = { navController.navigate(Routes.FUEL_NEW) },
                    onSeeRecords = { navController.navigate(Routes.RECORDS) },
                    onOpenHowTo = { navController.navigate(Routes.HOW_TO) },
                )
            }

            composable(Routes.RECORDS) {
                RecordsScreen(
                    repository = repository,
                    snackbarHostState = snackbarHostState,
                    onEditTrip = { id -> navController.navigate(Routes.tripEdit(id)) },
                    onRecordOffer = { navController.navigate(Routes.TRIP_NEW) },
                )
            }

            composable(Routes.FUEL) {
                FuelListScreen(
                    repository = repository,
                    snackbarHostState = snackbarHostState,
                    onAddFuel = { navController.navigate(Routes.FUEL_NEW) },
                    onEditFuel = { id -> navController.navigate(Routes.fuelEdit(id)) },
                )
            }

            composable(Routes.SETUP) {
                SetupScreen(
                    onOpenHowTo = { navController.navigate(Routes.HOW_TO) },
                    onOpenServices = { navController.navigate(Routes.SERVICES) },
                    onOpenVehicles = { navController.navigate(Routes.VEHICLES) },
                    onOpenMeasuringCheck = { navController.navigate(Routes.MEASURING_CHECK) },
                    onOpenCosts = { navController.navigate(Routes.COSTS) },
                    onOpenData = { navController.navigate(Routes.DATA) },
                )
            }

            composable(Routes.TRIP_NEW) {
                TripEditScreen(
                    repository = repository,
                    tripId = null,
                    snackbarHostState = snackbarHostState,
                    onDone = { navController.popBackStack() },
                )
            }

            composable(Routes.TRIP_EDIT + "/{id}") { entry ->
                TripEditScreen(
                    repository = repository,
                    tripId = entry.arguments?.getString("id"),
                    snackbarHostState = snackbarHostState,
                    onDone = { navController.popBackStack() },
                )
            }

            composable(Routes.FUEL_NEW) {
                FuelEditScreen(
                    repository = repository,
                    purchaseId = null,
                    snackbarHostState = snackbarHostState,
                    onDone = { navController.popBackStack() },
                )
            }

            composable(Routes.FUEL_EDIT + "/{id}") { entry ->
                FuelEditScreen(
                    repository = repository,
                    purchaseId = entry.arguments?.getString("id"),
                    snackbarHostState = snackbarHostState,
                    onDone = { navController.popBackStack() },
                )
            }

            composable(Routes.SERVICES) {
                ServicesScreen(
                    repository = repository,
                    snackbarHostState = snackbarHostState,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(Routes.VEHICLES) {
                VehiclesScreen(
                    repository = repository,
                    snackbarHostState = snackbarHostState,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(Routes.HOW_TO) {
                HowToScreen(onBack = { navController.popBackStack() })
            }

            composable(Routes.MEASURING_CHECK) {
                MeasuringCheckScreen(
                    repository = repository,
                    snackbarHostState = snackbarHostState,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(Routes.COSTS) {
                CostsScreen(
                    repository = repository,
                    snackbarHostState = snackbarHostState,
                    onBack = { navController.popBackStack() },
                )
            }

            composable(Routes.DATA) {
                DataScreen(
                    repository = repository,
                    snackbarHostState = snackbarHostState,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
