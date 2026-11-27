package com.driverledger

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.driverledger.ui.DriverLedgerApp
import com.driverledger.ui.DriverLedgerTheme

/**
 * The only activity.
 *
 * One activity, one Compose tree, one back stack. Back therefore behaves the
 * same everywhere, including the Android back gesture, because navigation is
 * a single [androidx.navigation.NavHostController] rather than a pile of
 * activities with their own ideas.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        // Drawing behind the status and navigation bars is required from
        // Android 15 onwards; the screens add their own insets padding.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val repository = (application as DriverLedgerApplication).repository

        setContent {
            DriverLedgerTheme {
                DriverLedgerApp(repository = repository)
            }
        }
    }
}
