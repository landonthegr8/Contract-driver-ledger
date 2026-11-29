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
import androidx.compose.material3.FilterChip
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
import com.driverledger.core.model.FuelUnit
import com.driverledger.core.model.Ids
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.FuelEfficiency
import com.driverledger.core.money.Gallons
import com.driverledger.core.calc.displayMpg
import com.driverledger.data.LedgerRepository
import com.driverledger.ui.DecimalField
import com.driverledger.ui.ExplainedField
import com.driverledger.ui.Format
import com.driverledger.ui.KeyValueRow
import com.driverledger.ui.LedgerContent
import com.driverledger.ui.PlainField
import com.driverledger.ui.Strings
import kotlinx.coroutines.launch
import java.math.BigDecimal

/**
 * The cars the driver works in.
 *
 * Until this screen existed there was no way to add one, rename one, correct a
 * wrong fuel figure, or retire one that had been sold — the app shipped with a
 * single seeded vehicle and `saveVehicle` was called from nowhere at all. A
 * driver who changed car had no way to say so, and every fuel calculation
 * would have gone on using the old car's measured economy.
 *
 * As with platforms, there is no delete, only **turn off**. A trip or a fuel
 * receipt naming a vehicle that had been removed would show a raw id, in the
 * app and in the spreadsheet. Turning one off keeps all of that and takes it
 * off new records.
 *
 * Nothing identifying the car is asked for. No plate, no VIN, no insurance
 * number: none of it is needed to work out a cost per mile, so none of it is
 * stored, and a lost phone gives up nothing about the vehicle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VehiclesScreen(
    repository: LedgerRepository,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Vehicle?>(null) }
    var creating by remember { mutableStateOf(false) }

    Column {
        TopAppBar(
            title = { Text(Strings.VEHICLES_TITLE) },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = Strings.BACK)
                }
            },
        )

        LedgerContent(repository = repository) { ledger ->
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        text = Strings.VEHICLES_INTRO,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                items(ledger.vehicles, key = { it.id }) { vehicle ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = vehicle.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (vehicle.isDefault) {
                                Text(
                                    text = Strings.VEHICLE_IS_DEFAULT,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            if (!vehicle.active) {
                                Text(
                                    text = Strings.VEHICLE_TURNED_OFF,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }

                            // What the app has actually measured, against what
                            // the driver said. The measured figure is the one
                            // every fuel cost uses once it exists, so seeing
                            // both is how a driver knows which is in play.
                            val model = ledger.fuelModels[vehicle.id]
                            KeyValueRow(
                                label = Strings.VEHICLE_MEASURED_MPG,
                                value = model?.rollingEfficiency
                                    ?.let { Format.mpg(it) }
                                    ?: Strings.VEHICLE_NOT_MEASURED_YET,
                                emphasise = model?.rollingEfficiency != null,
                            )
                            KeyValueRow(
                                label = Strings.VEHICLE_STATED_MPG,
                                value = vehicle.nominalEfficiency?.let { Format.mpg(it) }
                                    ?: Strings.NOT_KNOWN,
                            )
                            KeyValueRow(
                                label = Strings.VEHICLE_TANK_SIZE,
                                value = vehicle.tankSize?.let { tank ->
                                    Format.volume(tank, vehicle.fuelUnit)
                                } ?: Strings.VEHICLE_TANK_UNKNOWN,
                            )

                            // How many of this vehicle's fill-ups produced no
                            // economy figure, and so are worth a look. Until
                            // now the app worked this out and told nobody.
                            val notCounted = model?.skipped?.size ?: 0
                            if (notCounted > 0) {
                                KeyValueRow(
                                    label = "Fill-ups that did not measure",
                                    value = notCounted.toString(),
                                )
                            }

                            OutlinedButton(
                                onClick = { editing = vehicle },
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
                        Text(Strings.ADD_VEHICLE)
                    }
                }
            }
        }
    }

    if (editing != null || creating) {
        VehicleDialog(
            existing = editing,
            onDismiss = { editing = null; creating = false },
            onSave = { vehicle ->
                editing = null
                creating = false
                scope.launch { report(snackbarHostState, repository.saveVehicle(vehicle)) }
            },
        )
    }
}

/** The one form for adding a vehicle, renaming it, re-rating it or retiring it. */
@Composable
private fun VehicleDialog(
    existing: Vehicle?,
    onDismiss: () -> Unit,
    onSave: (Vehicle) -> Unit,
) {
    var label by rememberSaveable { mutableStateOf(existing?.label ?: "") }
    var labelTouched by rememberSaveable { mutableStateOf(existing != null) }
    var unit by rememberSaveable {
        mutableStateOf((existing?.fuelUnit ?: FuelUnit.GALLONS).name)
    }
    var mpgText by rememberSaveable {
        mutableStateOf(
            existing?.nominalEfficiency?.displayMpg(1)?.stripTrailingZeros()?.toPlainString() ?: ""
        )
    }
    var tankText by rememberSaveable {
        mutableStateOf(
            existing?.tankSize?.toBigDecimal()?.stripTrailingZeros()?.toPlainString() ?: ""
        )
    }
    var isDefault by rememberSaveable { mutableStateOf(existing?.isDefault ?: false) }
    var active by rememberSaveable { mutableStateOf(existing?.active ?: true) }

    val trimmed = label.trim()
    val labelProblem = when {
        trimmed.isEmpty() -> if (labelTouched) Strings.VEHICLE_LABEL_NEEDED else null
        trimmed.length > Vehicle.MAX_LABEL_LENGTH ->
            "That is longer than ${Vehicle.MAX_LABEL_LENGTH} characters"
        else -> null
    }
    // Parsed here rather than at save, so an unreadable figure is named under
    // the field instead of refusing the whole form with one vague message.
    val mpg: FuelEfficiency? = mpgText.trim().takeIf { it.isNotEmpty() }?.let { text ->
        try {
            FuelEfficiency.fromBigDecimal(BigDecimal(text))
        } catch (notANumber: NumberFormatException) {
            null
        } catch (absurd: ArithmeticException) {
            // A figure so large it will not fit, which is not a number of
            // miles per gallon either.
            null
        }
    }
    val mpgProblem = when {
        mpgText.isBlank() -> null
        mpg == null -> "That is not a number of miles per gallon"
        !mpg.isPositive -> "This has to be more than nothing"
        else -> null
    }

    val chosenUnit = FuelUnit.entries.firstOrNull { it.name == unit } ?: FuelUnit.GALLONS
    val tank: Gallons? = tankText.trim().takeIf { it.isNotEmpty() }
        ?.let { Gallons.parseOrNull(it) }
    val tankProblem = when {
        tankText.isBlank() -> null
        tank == null -> Strings.VEHICLE_TANK_NOT_A_NUMBER
        !tank.isPositive -> Strings.VEHICLE_TANK_TOO_SMALL
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (existing == null) Strings.ADD_VEHICLE else Strings.EDIT_VEHICLE_TITLE)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PlainField(
                    label = Strings.VEHICLE_LABEL,
                    value = label,
                    onValueChange = { label = it; labelTouched = true },
                    supporting = Strings.VEHICLE_LABEL_HELP,
                    problem = labelProblem,
                )

                Text(
                    text = Strings.VEHICLE_FUEL_UNIT,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FuelUnit.entries.forEach { option ->
                        FilterChip(
                            selected = unit == option.name,
                            onClick = { unit = option.name },
                            label = { Text(option.label) },
                        )
                    }
                }

                // The long explanations live behind the "What's this?"
                // button, not under the field. Shipped the other way round
                // once, and four paragraphs of supporting text pushed the
                // switches below off the bottom of a phone screen.
                ExplainedField(
                    label = Strings.VEHICLE_STATED_MPG,
                    value = mpgText,
                    onValueChange = { mpgText = it },
                    helpTitle = Strings.VEHICLE_STATED_MPG,
                    helpBody = Strings.VEHICLE_STATED_MPG_HELP,
                    supporting = Strings.VEHICLE_STATED_MPG_SHORT,
                    problem = mpgProblem,
                )

                ExplainedField(
                    label = Strings.VEHICLE_TANK_SIZE +
                        " (" + chosenUnit.shortLabel + ")",
                    value = tankText,
                    onValueChange = { tankText = it },
                    helpTitle = Strings.VEHICLE_TANK_SIZE,
                    helpBody = Strings.VEHICLE_TANK_HELP,
                    supporting = Strings.VEHICLE_TANK_SHORT,
                    problem = tankProblem,
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = isDefault,
                        onCheckedChange = { isDefault = it },
                        // A vehicle that is off cannot be the one chosen by
                        // default: nothing would be able to select it.
                        enabled = active,
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = Strings.VEHICLE_DEFAULT_LABEL,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = Strings.VEHICLE_DEFAULT_HELP,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = active, onCheckedChange = { active = it })
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (active) {
                                Strings.VEHICLE_ON
                            } else {
                                Strings.VEHICLE_OFF
                            },
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = Strings.VEHICLE_OFF_HELP,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Text(
                    text = Strings.VEHICLE_NO_IDENTIFIERS,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = trimmed.isNotEmpty() &&
                    labelProblem == null && mpgProblem == null && tankProblem == null,
                onClick = {
                    val vehicle = Vehicle(
                        id = existing?.id ?: Ids.newId(),
                        label = trimmed,
                        fuelUnit = chosenUnit,
                        nominalEfficiency = mpg,
                        tankSize = tank,
                        isDefault = isDefault,
                        active = active,
                    )
                    onSave(vehicle)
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
