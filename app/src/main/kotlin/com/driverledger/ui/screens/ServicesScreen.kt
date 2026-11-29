package com.driverledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.driverledger.core.model.DeliveryService
import com.driverledger.core.model.Ids
import com.driverledger.data.LedgerRepository
import com.driverledger.ui.Format
import com.driverledger.ui.KeyValueRow
import com.driverledger.ui.LedgerContent
import com.driverledger.ui.PlainField
import com.driverledger.ui.Strings
import kotlinx.coroutines.launch

/**
 * The platforms the driver takes offers from.
 *
 * The list is the driver's own, not a fixed menu. Someone may work a regional
 * platform this app has never heard of, may stop working one for months, and
 * may need to correct a name an imported file spelled wrong. All three of
 * those were impossible before this screen existed: the eleven starting names
 * were all there was.
 *
 * There is deliberately no delete. A platform can be **turned off**, which
 * takes it out of the picker when recording a trip and leaves every trip
 * already recorded for it exactly as it is. Deleting the row would leave those
 * trips naming an id with nothing behind it, which would show the raw id in
 * the app and in the export. Turning off does everything deleting would do
 * without costing anyone their history.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServicesScreen(
    repository: LedgerRepository,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<DeliveryService?>(null) }
    var creating by remember { mutableStateOf(false) }

    Column {
        TopAppBar(
            title = { Text(Strings.SERVICES_TITLE) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = Strings.BACK)
                }
            },
        )

        LedgerContent(repository = repository) { ledger ->
            val byService = ledger.byService()

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        text = Strings.SERVICES_INTRO,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                items(ledger.services, key = { it.id }) { service ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = service.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )

                            // What this platform has actually been worth, so
                            // the screen is worth opening for more than
                            // housekeeping.
                            val summary = byService[service.id]
                            if (summary == null) {
                                Text(
                                    text = Strings.SERVICE_NO_TRIPS,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                KeyValueRow("Trips", summary.completedCount.toString())
                                KeyValueRow("Net profit", Format.money(summary.netProfit))
                            }

                            if (!service.active) {
                                Text(
                                    text = Strings.SERVICE_TURNED_OFF,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            OutlinedButton(
                                onClick = { editing = service },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(Strings.EDIT)
                            }
                        }
                    }
                }

                item {
                    OutlinedButton(
                        onClick = { creating = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 32.dp),
                    ) {
                        Text(Strings.ADD_SERVICE)
                    }
                }
            }
        }
    }

    if (editing != null || creating) {
        ServiceDialog(
            existing = editing,
            onDismiss = { editing = null; creating = false },
            onSave = { service ->
                editing = null
                creating = false
                scope.launch { report(snackbarHostState, repository.saveService(service)) }
            },
        )
    }
}

/** The one form for adding a platform, renaming it, or turning it off. */
@Composable
private fun ServiceDialog(
    existing: DeliveryService?,
    onDismiss: () -> Unit,
    onSave: (DeliveryService) -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(existing?.name ?: "") }
    // An empty name is obvious; a red box around it before the driver has
    // typed anything is the app telling them off for opening a dialog.
    var nameTouched by rememberSaveable { mutableStateOf(existing != null) }
    var active by rememberSaveable { mutableStateOf(existing?.active ?: true) }

    val trimmed = name.trim()
    val problem = when {
        trimmed.isEmpty() -> if (nameTouched) Strings.SERVICE_NAME_NEEDED else null
        trimmed.length > DeliveryService.MAX_NAME_LENGTH ->
            "That is longer than ${DeliveryService.MAX_NAME_LENGTH} characters"
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (existing == null) Strings.ADD_SERVICE else Strings.EDIT_SERVICE_TITLE)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PlainField(
                    label = Strings.SERVICE_NAME,
                    value = name,
                    onValueChange = { name = it; nameTouched = true },
                    supporting = Strings.SERVICE_NAME_HELP,
                    problem = problem,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = active, onCheckedChange = { active = it })
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (active) {
                                Strings.SERVICE_ON
                            } else {
                                Strings.SERVICE_OFF
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = Strings.SERVICE_OFF_HELP,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (existing != null) {
                    Text(
                        text = Strings.SERVICE_RENAME_HELP,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = trimmed.isNotEmpty() && problem == null,
                onClick = {
                    val service = existing?.copy(name = trimmed, active = active)
                        ?: DeliveryService(id = Ids.newId(), name = trimmed, active = active)
                    onSave(service)
                },
            ) {
                Text(Strings.SAVE)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Strings.CANCEL) }
        },
    )
}
