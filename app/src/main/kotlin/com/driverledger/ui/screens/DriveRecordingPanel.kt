package com.driverledger.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import com.driverledger.core.money.Miles
import com.driverledger.core.track.DriveLeg
import com.driverledger.data.LedgerRepository
import com.driverledger.track.DriveRecorder
import com.driverledger.track.RecordingState
import com.driverledger.ui.ConfirmDialog
import com.driverledger.ui.Format
import com.driverledger.ui.KeyValueRow
import com.driverledger.ui.SectionCard
import com.driverledger.ui.Strings
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/**
 * What a leg of the drive is called.
 *
 * The words come from [DriveLeg] itself rather than from [Strings], against
 * this app's usual rule, because the spreadsheet has to label the same legs
 * and two lists of the same four names would drift. A mismatch there would be
 * quiet: the chips would say one thing and the export another, and nothing
 * would fail.
 */
internal fun legLabel(leg: DriveLeg): String = leg.exportLabel

/**
 * Start and stop a measured drive, and decide what to do with the figure.
 *
 * The measurement itself happens somewhere else entirely: a foreground service
 * reads the device's GPS and hands each position to [DriveRecorder], which
 * turns the lot into a distance with the arithmetic in `:core`. This is only
 * the controls and the decision — nothing is written anywhere until the driver
 * looks at a number and says to keep it.
 *
 * The leg is suggested rather than chosen. Whichever mileage box is still
 * empty is almost always the drive about to happen: nothing recorded yet means
 * the drive to the store, the pickup filled in means the delivery, both filled
 * in means the drive away. The chips are there because a suggestion that
 * cannot be overruled is just a guess with extra steps.
 *
 * A recording survives leaving this screen, because [DriveRecorder] is
 * process-wide and the service is not bound to a screen. A driver can start
 * recording, put the phone down, drive, and come back to a running
 * measurement.
 */
@Composable
fun DriveRecordingPanel(
    tripId: String,
    shiftId: String?,
    suggestedLeg: DriveLeg,
    repository: LedgerRepository,
    snackbarHostState: SnackbarHostState,
    onMeasured: (DriveLeg, Miles) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recording by DriveRecorder.state.collectAsState()

    // Miles the shift has measured that no trip has taken yet. The common
    // case this exists for: an offer arrives while the driver is already
    // driving, so the run to the pickup was measured before the trip existed.
    val shiftMilesFlow = remember(repository, shiftId) {
        shiftId?.let { repository.observeUnclaimedShiftMiles(it) }
    }
    val shiftMiles by (shiftMilesFlow ?: emptyFlow()).collectAsState(initial = Miles.ZERO)

    // Null until the driver overrules the suggestion, so that until they do,
    // the selection follows what they type into the mileage boxes. Stored as
    // a name rather than the enum so it survives the process being killed.
    var chosenLegName by rememberSaveable { mutableStateOf<String?>(null) }
    val leg = chosenLegName
        ?.let { name -> DriveLeg.entries.firstOrNull { it.name == name } }
        ?: suggestedLeg

    // Held outside the recorder: stopping clears its state, and this is the
    // measurement the driver is still looking at.
    var finished by remember { mutableStateOf<RecordingState?>(null) }

    fun begin(which: DriveLeg) {
        val refusal = DriveRecorder.start(context, which, tripId)
        if (refusal != null) {
            scope.launch { snackbarHostState.showSnackbar(refusal) }
        }
    }

    val askPermissions = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        // What the driver tapped in the system dialog does not matter here;
        // what matters is whether recording is allowed now. The recorder says
        // so in words written for a driver, and those words are shown exactly
        // as it wrote them rather than reworded into something vaguer.
        val blocked = DriveRecorder.blockedReason(context)
        if (blocked == null) {
            begin(leg)
        } else {
            scope.launch { snackbarHostState.showSnackbar(blocked) }
        }
    }

    SectionCard(title = Strings.RECORD_DRIVE, help = Strings.RECORD_DRIVE_HELP) {
        val live = recording
        if (live != null) {
            val measurement = live.measurement
            KeyValueRow(
                label = Strings.RECORDING_NOW +
                    (live.leg?.let { ": " + legLabel(it) } ?: ""),
                value = if (measurement.countedFixes == 0) {
                    Strings.RECORDING_WAITING
                } else {
                    Format.miles(live.miles)
                },
                emphasise = true,
            )
            Text(
                text = "${measurement.countedFixes} positions used, " +
                    "${measurement.discardedFixes} thrown away",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = { finished = DriveRecorder.stop(context) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(Strings.STOP_RECORDING)
            }
        } else {
            Text(
                text = Strings.RECORD_WHICH_LEG,
                style = MaterialTheme.typography.bodyMedium,
            )
            // See the note in TripEditScreen: a scrolling row hid the last
            // chip behind the screen edge with nothing to hint at it.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(DriveLeg.PICKUP, DriveLeg.DELIVERY, DriveLeg.RETURN).forEach { option ->
                    FilterChip(
                        selected = leg == option,
                        onClick = { chosenLegName = option.name },
                        label = { Text(legLabel(option)) },
                    )
                }
            }
            // Offered first, because when it applies it is the right
            // answer and needs no driving at all: the miles are already
            // measured and sitting on the shift.
            if (shiftId != null && shiftMiles.isPositive) {
                Button(
                    onClick = {
                        val takeFor = leg
                        scope.launch {
                            val outcome = repository.claimShiftMiles(
                                shiftId = shiftId,
                                tripId = tripId,
                                leg = takeFor.name,
                                miles = shiftMiles,
                            )
                            report(snackbarHostState, outcome)
                            if (outcome is com.driverledger.data.WriteOutcome.Saved) {
                                onMeasured(takeFor, shiftMiles)
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(Strings.USE_SHIFT_MILES.format(Format.miles(shiftMiles)))
                }
            }

            OutlinedButton(
                onClick = {
                    val blocked = DriveRecorder.blockedReason(context)
                    if (blocked == null) {
                        begin(leg)
                    } else {
                        // Ask first. The reason is only worth showing once the
                        // driver has had the chance to say yes.
                        askPermissions.launch(DriveRecorder.permissionsNeeded())
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(Strings.RECORD_DRIVE)
            }
        }
    }

    // Null only for a run that belongs to no trip, which this panel never
    // starts -- the measuring check has its own screen for that.
    val measured = finished?.takeIf { it.leg != null }
    if (measured != null) {
        val leg = measured.leg!!
        val measurement = measured.measurement
        val details = buildList {
            add(
                "${measurement.countedFixes} positions were used and " +
                    "${measurement.discardedFixes} were thrown away, over " +
                    Format.duration(
                        java.time.Duration.ofSeconds(measurement.elapsedSeconds)
                    ) + "."
            )
            if (measurement.isDoubtful) add(Strings.MEASURED_DOUBTFUL)
            add(
                "Keeping it puts ${Format.miles(measurement.miles)} in the " +
                    "\"${legLabel(leg)}\" box, where you can still change it " +
                    "before saving. The app remembers that this figure was measured " +
                    "rather than typed, and says so in your spreadsheet."
            )
            add("Nowhere you drove has been saved. Only the distance.")
        }

        ConfirmDialog(
            title = Strings.MEASURED_TITLE,
            body = "${Format.miles(measurement.miles)} on the drive " +
                legLabel(leg).lowercase() + ".",
            details = details,
            confirmLabel = Strings.USE_THIS_FIGURE,
            dismissLabel = Strings.DISCARD_FIGURE,
            onConfirm = {
                finished = null
                onMeasured(leg, measurement.miles)
                scope.launch {
                    report(
                        snackbarHostState,
                        repository.recordMeasuredDrive(
                            tripId = tripId,
                            leg = leg.name,
                            measurement = measurement,
                            startedAtMillis = measured.startedAtMillis,
                            shiftId = shiftId,
                        ),
                    )
                }
            },
            onDismiss = { finished = null },
        )
    }
}
