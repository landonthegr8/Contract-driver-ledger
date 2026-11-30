package com.driverledger.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.driverledger.core.money.Miles
import com.driverledger.core.track.MeasurementCheck
import com.driverledger.data.LedgerRepository
import com.driverledger.track.DriveRecorder
import com.driverledger.track.RecordingState
import com.driverledger.ui.DecimalField
import com.driverledger.ui.Format
import com.driverledger.ui.KeyValueRow
import com.driverledger.ui.SectionCard
import com.driverledger.ui.Strings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

/**
 * Holding the phone's measuring against the car's own odometer.
 *
 * This screen exists because of a gap nothing else could close. The distance
 * arithmetic is tested against figures worked out independently; the filtering
 * is deliberately biased to measure short; the whole thing compiles, passes
 * lint and has never been near a road. Whether it reads like a real journey is
 * unknown, and no test anywhere can establish it.
 *
 * So: drive, watch the trip meter, put both numbers in. Nothing recorded here
 * touches a single figure in the app — a check belongs to no trip and no
 * shift, and never appears in a mileage total.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MeasuringCheckScreen(
    repository: LedgerRepository,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recording by DriveRecorder.state.collectAsState()

    val checksFlow: Flow<List<MeasurementCheck>> = remember { repository.observeMeasurementChecks() }
    val checks by checksFlow.collectAsState(initial = emptyList())

    // The measurement waiting for the driver to say what the car made it.
    var finished by remember { mutableStateOf<RecordingState?>(null) }
    var actualText by rememberSaveable { mutableStateOf("") }

    val askPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val blocked = DriveRecorder.blockedReason(context)
        if (blocked == null) {
            DriveRecorder.start(context, leg = null, tripId = null)
                ?.let { refusal -> scope.launch { snackbarHostState.showSnackbar(refusal) } }
        } else {
            scope.launch { snackbarHostState.showSnackbar(blocked) }
        }
    }

    val actual = Miles.parseOrNull(actualText)
    val actualProblem = when {
        actualText.isBlank() -> null
        actual == null -> "That is not a number of miles"
        !actual.isPositive -> "There is nothing to compare against without a real figure"
        else -> null
    }

    Column {
        TopAppBar(
            title = { Text(Strings.CHECK_TITLE) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = Strings.BACK)
                }
            },
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionCard(title = Strings.CHECK_TITLE, help = Strings.CHECK_HELP) {
                    Text(
                        text = Strings.CHECK_INTRO,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    val live = recording
                    when {
                        // Someone is recording a trip leg elsewhere in the
                        // app. One GPS, one recording: taking it over here
                        // would silently ruin their mileage.
                        live != null && live.leg != null -> Text(
                            text = "A drive is being recorded for a trip at the moment. " +
                                "Finish that first.",
                            style = MaterialTheme.typography.bodyMedium,
                        )

                        live != null -> {
                            KeyValueRow(
                                label = Strings.RECORDING_NOW,
                                value = if (live.measurement.countedFixes == 0) {
                                    Strings.RECORDING_WAITING
                                } else {
                                    Format.miles(live.miles)
                                },
                                emphasise = true,
                            )
                            Text(
                                text = "${live.measurement.countedFixes} positions used, " +
                                    "${live.measurement.discardedFixes} thrown away",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = {
                                    finished = DriveRecorder.stop(context)
                                    actualText = ""
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(Strings.CHECK_STOP)
                            }
                        }

                        else -> Button(
                            onClick = {
                                val blocked = DriveRecorder.blockedReason(context)
                                if (blocked == null) {
                                    DriveRecorder.start(context, leg = null, tripId = null)
                                        ?.let { refusal ->
                                            scope.launch {
                                                snackbarHostState.showSnackbar(refusal)
                                            }
                                        }
                                } else {
                                    askPermissions.launch(DriveRecorder.permissionsNeeded())
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(Strings.CHECK_START)
                        }
                    }
                }
            }

            // What was measured, waiting for the driver's own figure.
            finished?.let { measured ->
                item {
                    SectionCard(title = Strings.CHECK_MEASURED) {
                        KeyValueRow(
                            label = Strings.CHECK_MEASURED,
                            value = Format.miles(measured.measurement.miles),
                            emphasise = true,
                        )
                        DecimalField(
                            label = Strings.CHECK_ACTUAL,
                            value = actualText,
                            onValueChange = { actualText = it },
                            supporting = Strings.CHECK_ACTUAL_HINT,
                            problem = actualProblem,
                        )
                        Button(
                            enabled = actual != null && actual.isPositive,
                            onClick = {
                                val realDistance = actual ?: return@Button
                                val toSave = measured
                                finished = null
                                actualText = ""
                                scope.launch {
                                    report(
                                        snackbarHostState,
                                        repository.saveMeasurementCheck(
                                            measurement = toSave.measurement,
                                            actual = realDistance,
                                            startedAtMillis = toSave.startedAtMillis,
                                        ),
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(Strings.CHECK_SAVE)
                        }
                    }
                }
            }

            // The combined picture: totals, not an average of the ratios, so
            // a half-mile hop cannot outweigh a twenty-mile drive.
            MeasurementCheck.combined(checks)?.let { overall ->
                item {
                    SectionCard(title = Strings.CHECK_OVERALL) {
                        KeyValueRow(
                            label = Strings.CHECK_OVERALL,
                            value = verdict(overall),
                            emphasise = true,
                        )
                        KeyValueRow(
                            label = "Measured in total",
                            value = Format.miles(overall.measured),
                        )
                        KeyValueRow(
                            label = "Really driven in total",
                            value = Format.miles(overall.actual),
                        )
                        if (overall.isConcerning) {
                            Text(
                                text = Strings.CHECK_CONCERNING,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }

            if (checks.isEmpty()) {
                item {
                    com.driverledger.ui.EmptyState(
                        title = Strings.CHECK_NONE_YET,
                        body = Strings.CHECK_NONE_YET_BODY,
                    )
                }
            } else {
                items(checks.size) { index ->
                    val check = checks[index]
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = verdict(check),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (check.readsLong) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                            KeyValueRow(Strings.CHECK_MEASURED, Format.miles(check.measured))
                            KeyValueRow(Strings.CHECK_ACTUAL, Format.miles(check.actual))
                        }
                    }
                }
            }
        }
    }
}

/** One check in a few words, with the direction said plainly. */
private fun verdict(check: MeasurementCheck): String {
    val percent = check.percentOut
    return when {
        check.readsLong -> percent.abs().toPlainString() + "% over — " + Strings.CHECK_READS_LONG
        check.readsShort -> percent.abs().toPlainString() + "% " + Strings.CHECK_READS_SHORT
        else -> Strings.CHECK_EXACT
    }
}
