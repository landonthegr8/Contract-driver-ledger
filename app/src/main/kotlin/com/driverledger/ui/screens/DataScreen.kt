package com.driverledger.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.driverledger.core.importer.ColumnMapping
import com.driverledger.core.importer.Csv
import com.driverledger.core.importer.ImportResult
import com.driverledger.core.importer.TripField
import com.driverledger.core.importer.TripImporter
import com.driverledger.core.model.DeliveryService
import com.driverledger.data.LedgerRepository
import com.driverledger.export.ExportWriter
import com.driverledger.ui.ConfirmDialog
import com.driverledger.ui.KeyValueRow
import com.driverledger.ui.PickerField
import com.driverledger.ui.PlainField
import com.driverledger.ui.SectionCard
import com.driverledger.ui.Strings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.ZoneId

/**
 * Export, import, demo data and the delete-everything button.
 *
 * The export is the backup story: there is no cloud copy, so this screen is
 * how a driver keeps their year of records safe. It says so plainly rather
 * than hiding behind the word "export".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DataScreen(
    repository: LedgerRepository,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }

    var importText by remember { mutableStateOf<String?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }
    var deleteConfirmationText by remember { mutableStateOf("") }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(ExportWriter.MIME_TYPE),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val ledger = repository.ledgerForExport()
                ExportWriter.write(
                    context = context,
                    uri = uri,
                    ledger = ledger,
                    measuredLegs = repository.measuredLegsByTrip(),
                )
            }
            when (outcome) {
                is ExportWriter.Result.Written -> snackbarHostState.showSnackbar(
                    "Exported ${outcome.sheets} sheets, ${outcome.bytes / 1024} KB."
                )
                is ExportWriter.Result.Failed ->
                    snackbarHostState.showSnackbar(outcome.message)
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val read = withContext(Dispatchers.IO) { ExportWriter.readText(context, uri) }
            when (read) {
                is ExportWriter.ReadResult.Read -> importText = read.text
                is ExportWriter.ReadResult.Failed ->
                    snackbarHostState.showSnackbar(read.message)
            }
        }
    }

    Column {
        TopAppBar(
            title = { Text(Strings.DATA_TITLE) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = Strings.BACK)
                }
            },
        )

        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionCard(
                title = Strings.EXPORT_TITLE,
                help = "Your records live only on this phone. An export is how you keep " +
                    "a copy somewhere else, and how you hand figures to an accountant.",
            ) {
                Text(
                    text = Strings.EXPORT_BODY,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Button(
                    onClick = {
                        exportLauncher.launch(ExportWriter.suggestedFileName(zone = zone))
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(Strings.EXPORT_BUTTON)
                }
            }

            SectionCard(title = Strings.IMPORT_TITLE) {
                Text(
                    text = Strings.IMPORT_BODY,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = {
                        importLauncher.launch(
                            arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(Strings.IMPORT_BUTTON)
                }
            }

            SectionCard(title = Strings.NO_INTEGRATIONS_TITLE) {
                Text(
                    text = Strings.NO_INTEGRATIONS_BODY,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            SectionCard(title = "Delete everything") {
                Text(
                    text = Strings.DELETE_ALL_CONFIRM,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { confirmDeleteAll = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 32.dp),
                ) {
                    Text(Strings.DELETE_ALL, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    importText?.let { text ->
        ImportDialog(
            text = text,
            repository = repository,
            zone = zone,
            onDismiss = { importText = null },
            onImported = { message ->
                importText = null
                scope.launch { snackbarHostState.showSnackbar(message) }
            },
        )
    }

    if (confirmDeleteAll) {
        ConfirmDialog(
            title = Strings.DELETE_ALL,
            body = Strings.DELETE_ALL_CONFIRM,
            confirmLabel = Strings.DELETE,
            dismissLabel = Strings.CANCEL,
            destructive = true,
            onConfirm = {
                confirmDeleteAll = false
                scope.launch {
                    report(snackbarHostState, repository.deleteAllRecords())
                }
            },
            onDismiss = { confirmDeleteAll = false },
        )
    }
}

/**
 * Matching up the columns of someone else's file.
 *
 * Nothing is assumed about the layout, because no platform promises one. The
 * driver sees the headings that were found and points each one at a field.
 * The result is shown — how many rows read, how many could not be, and why —
 * and only then is there a button to save.
 */
@Composable
private fun ImportDialog(
    text: String,
    repository: LedgerRepository,
    zone: ZoneId,
    onDismiss: () -> Unit,
    onImported: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()

    val headers = remember(text) {
        try {
            Csv.parse(text).firstOrNull()?.fields ?: emptyList()
        } catch (_: Csv.MalformedCsv) {
            emptyList()
        }
    }
    // A heading whose name obviously matches a field is matched up as a
    // starting point. It is only a suggestion and every one is changeable.
    var mapping by remember(text) {
        mutableStateOf(
            TripField.entries.mapNotNull { field ->
                val index = headers.indexOfFirst { heading ->
                    heading.trim().equals(field.label, ignoreCase = true)
                }
                if (index >= 0) field to index else null
            }.toMap()
        )
    }
    var defaultService by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<ImportResult?>(null) }
    // Service names in the file that the driver does not use yet. They are
    // named during the preview but not written until the import is confirmed,
    // so backing out of a preview leaves nothing behind.
    var newServices by remember(text) {
        mutableStateOf<List<DeliveryService>>(emptyList())
    }

    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Strings.IMPORT_TITLE) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (headers.isEmpty()) {
                    Text("No column headings could be read from that file.")
                } else {
                    Text(
                        text = "Found ${headers.size} columns. Point the ones you want at a " +
                            "field; leave the rest alone.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TripField.entries.forEach { field ->
                        PickerField(
                            label = field.label + if (field.required) " (needed)" else "",
                            selected = mapping[field]?.let { headers.getOrNull(it) },
                            options = headers,
                            optionLabel = { it.ifBlank { "(unnamed column)" } },
                            onSelect = { heading ->
                                val index = headers.indexOf(heading)
                                mapping = mapping + (field to index)
                            },
                        )
                    }
                    PlainField(
                        label = "Platform for every row",
                        value = defaultService,
                        onValueChange = { defaultService = it },
                        supporting = "Used when the file has no platform column",
                    )
                }

                result?.let { outcome ->
                    SectionCard(title = "What was read") {
                        KeyValueRow("Rows read", outcome.rowsRead.toString())
                        KeyValueRow("Trips understood", outcome.importedCount.toString())
                        KeyValueRow("Rows skipped", outcome.skippedCount.toString())
                        outcome.problems.take(8).forEach { problem ->
                            Text(
                                text = "Line ${problem.lineNumber}" +
                                    (problem.column?.let { ", $it" } ?: "") +
                                    ": ${problem.detail}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (outcome.problems.size > 8) {
                            Text(
                                text = "and ${outcome.problems.size - 8} more",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            val outcome = result
            if (outcome == null) {
                androidx.compose.material3.TextButton(
                    onClick = {
                        scope.launch {
                            val columns = ColumnMapping(
                                columns = mapping,
                                defaultService = defaultService.takeIf { it.isNotBlank() },
                                zone = zone,
                            )
                            // The importer is a plain synchronous parse, so it
                            // cannot call a suspending lookup. It names services
                            // against a snapshot taken here instead.
                            val naming = repository.serviceNaming()
                            val importer = TripImporter(
                                mapping = columns,
                                serviceIdFor = naming::idFor,
                                vehicleId = repository.entryDefaults().vehicleId,
                            )
                            val outcome = withContext(Dispatchers.Default) {
                                importer.import(text)
                            }
                            // The new service names are recorded BEFORE the
                            // result, because setting the result is what draws
                            // the confirm button. The other order leaves a
                            // frame in which confirming would save trips
                            // pointing at services that were never created.
                            newServices = naming.newServices
                            result = outcome
                        }
                    },
                ) {
                    Text("See what it reads")
                }
            } else {
                androidx.compose.material3.TextButton(
                    enabled = outcome.importedCount > 0,
                    onClick = {
                        scope.launch {
                            val write = repository.saveImport(newServices, outcome.trips)
                            onImported(
                                when (write) {
                                    is com.driverledger.data.WriteOutcome.Saved -> write.message
                                    is com.driverledger.data.WriteOutcome.Refused -> write.message
                                    is com.driverledger.data.WriteOutcome.Failed -> write.message
                                }
                            )
                        }
                    },
                ) {
                    Text(Strings.IMPORT_CONFIRM)
                }
            }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text(Strings.CANCEL)
            }
        },
    )
}
