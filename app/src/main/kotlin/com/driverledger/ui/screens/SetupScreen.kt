package com.driverledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.driverledger.ui.SectionCard
import com.driverledger.ui.Strings

/**
 * Everything that is configuration rather than a record.
 *
 * Each door leads to one job: which platforms you work, what the car costs to
 * run, and what to do with the data. The honest note about integrations lives
 * here too, where someone looking for a "connect my accounts" button will
 * find it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupScreen(
    onOpenHowTo: () -> Unit,
    onOpenServices: () -> Unit,
    onOpenVehicles: () -> Unit,
    onOpenMeasuringCheck: () -> Unit,
    onOpenCosts: () -> Unit,
    onOpenData: () -> Unit,
) {
    Column {
        TopAppBar(title = { Text(Strings.TAB_SETTINGS) })
        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // First, because the order of everything below it is the one
            // thing a new driver cannot work out by looking.
            SectionCard(title = Strings.HOWTO_TITLE) {
                Text(
                    text = Strings.HOWTO_INTRO,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onOpenHowTo, modifier = Modifier.fillMaxWidth()) {
                    Text(Strings.HOWTO_OPEN)
                }
            }

            SectionCard(title = Strings.SERVICES_TITLE) {
                Text(
                    text = Strings.SERVICES_INTRO,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onOpenServices, modifier = Modifier.fillMaxWidth()) {
                    Text(Strings.SERVICES_TITLE)
                }
            }

            SectionCard(title = Strings.VEHICLES_TITLE) {
                Text(
                    text = Strings.VEHICLES_INTRO,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onOpenVehicles, modifier = Modifier.fillMaxWidth()) {
                    Text(Strings.VEHICLES_TITLE)
                }
            }

            SectionCard(title = Strings.CHECK_TITLE) {
                Text(
                    text = Strings.CHECK_INTRO,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = onOpenMeasuringCheck,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(Strings.CHECK_TITLE)
                }
            }

            SectionCard(title = Strings.COSTS_TITLE) {
                Text(
                    text = Strings.COSTS_INTRO,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onOpenCosts, modifier = Modifier.fillMaxWidth()) {
                    Text("Set my running costs")
                }
            }

            SectionCard(title = Strings.DATA_TITLE) {
                Text(
                    text = Strings.EXPORT_BODY,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onOpenData, modifier = Modifier.fillMaxWidth()) {
                    Text("Export, import and demo data")
                }
            }

            SectionCard(title = Strings.NO_INTEGRATIONS_TITLE) {
                Text(
                    text = Strings.NO_INTEGRATIONS_BODY,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(title = "About") {
                Text(
                    text = "Contract Driver Ledger " + com.driverledger.BuildConfig.VERSION_NAME +
                        "\n\nEverything you enter stays on this phone. The app has no " +
                        "internet permission, so it cannot send your records anywhere, " +
                        "and no account to sign in to. Exporting a spreadsheet is the only " +
                        "way data leaves, and you choose when.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
