package com.driverledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import com.driverledger.core.model.DeliveryService
import com.driverledger.core.model.Ids
import com.driverledger.core.model.Trip
import com.driverledger.core.model.TripStatus
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.data.LedgerRepository
import com.driverledger.ui.ConfirmDialog
import com.driverledger.ui.DecimalField
import com.driverledger.ui.Format
import com.driverledger.ui.PickerField
import com.driverledger.ui.PlainField
import com.driverledger.ui.SectionCard
import com.driverledger.ui.Strings
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * The form for one offer, and the trip it became.
 *
 * It is laid out in the order the evening actually happens: what the offer
 * said, what the driver decided, and then — only if they took it — what it
 * really paid and how far it really was. A driver stopped at a light can save
 * after the first group and come back later; nothing below is required.
 *
 * Every number is validated as it is read, and a field that cannot be read
 * says why underneath itself rather than failing on save with one vague
 * message.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripEditScreen(
    repository: LedgerRepository,
    tripId: String?,
    snackbarHostState: SnackbarHostState,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }

    var services by remember { mutableStateOf<List<DeliveryService>>(emptyList()) }
    var vehicles by remember { mutableStateOf<List<Vehicle>>(emptyList()) }
    var existing by remember { mutableStateOf<Trip?>(null) }
    var loaded by remember { mutableStateOf(false) }

    // form state
    var serviceId by rememberSaveable { mutableStateOf<String?>(null) }
    var vehicleId by rememberSaveable { mutableStateOf<String?>(null) }
    var shiftId by rememberSaveable { mutableStateOf<String?>(null) }
    var status by rememberSaveable { mutableStateOf(TripStatus.COMPLETED) }
    var offeredAtText by rememberSaveable { mutableStateOf("") }
    var completedAtText by rememberSaveable { mutableStateOf("") }
    var offeredPay by rememberSaveable { mutableStateOf("") }
    var offeredMiles by rememberSaveable { mutableStateOf("") }
    var basePay by rememberSaveable { mutableStateOf("") }
    var tips by rememberSaveable { mutableStateOf("") }
    var incentives by rememberSaveable { mutableStateOf("") }
    var actualMiles by rememberSaveable { mutableStateOf("") }
    var pickupMiles by rememberSaveable { mutableStateOf("") }
    var returnMiles by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var dirty by rememberSaveable { mutableStateOf(false) }

    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(tripId) {
        services = repository.services().filter { it.active }
        vehicles = repository.vehicles().filter { it.active }
        val defaults = repository.entryDefaults()

        if (tripId != null) {
            repository.trip(tripId)?.let { trip ->
                existing = trip
                serviceId = trip.serviceId
                vehicleId = trip.vehicleId
                shiftId = trip.shiftId
                status = trip.status
                offeredAtText = Format.dateField(trip.offeredAt, zone)
                completedAtText = Format.dateField(trip.completedAt, zone)
                offeredPay = trip.offeredPay.takeIf { !it.isZero }?.toPlainString() ?: ""
                offeredMiles = trip.offeredMiles?.toBigDecimal()?.stripTrailingZeros()
                    ?.toPlainString() ?: ""
                basePay = trip.basePay?.toPlainString() ?: ""
                tips = trip.tips?.toPlainString() ?: ""
                incentives = trip.incentives?.toPlainString() ?: ""
                actualMiles = trip.actualMiles?.toBigDecimal()?.stripTrailingZeros()
                    ?.toPlainString() ?: ""
                pickupMiles = trip.pickupMiles?.toBigDecimal()?.stripTrailingZeros()
                    ?.toPlainString() ?: ""
                returnMiles = trip.returnMiles?.toBigDecimal()?.stripTrailingZeros()
                    ?.toPlainString() ?: ""
                notes = trip.notes ?: ""
            }
        } else {
            // Reuse of prior values: the platform and the car are almost
            // always the same as last time, and the clock is now. Nothing that
            // affects the money is ever pre-filled.
            serviceId = defaults.serviceId
            vehicleId = defaults.vehicleId ?: vehicles.firstOrNull { it.isDefault }?.id
            shiftId = defaults.shiftId
            offeredAtText = Format.dateField(Instant.now(), zone)
        }
        loaded = true
    }

    fun markDirty() {
        dirty = true
    }

    val offeredPayProblem = offeredPay.problemAsMoney()
    val basePayProblem = basePay.problemAsMoney()
    val tipsProblem = tips.problemAsMoney()
    val incentivesProblem = incentives.problemAsMoney()
    val offeredMilesProblem = offeredMiles.problemAsMiles()
    val actualMilesProblem = actualMiles.problemAsMiles()
    val pickupMilesProblem = pickupMiles.problemAsMiles()
    val returnMilesProblem = returnMiles.problemAsMiles()
    val offeredAtProblem = when {
        offeredAtText.isBlank() -> "Needed. When did the offer come in?"
        Format.parseDateField(offeredAtText, zone) == null ->
            "Use the shape 2026-11-27 18:40"
        else -> null
    }
    val completedAtProblem = when {
        completedAtText.isBlank() -> null
        Format.parseDateField(completedAtText, zone) == null ->
            "Use the shape 2026-11-27 18:40"
        else -> null
    }
    val serviceProblem = if (serviceId == null) "Choose which platform this was" else null

    val canSave = loaded && listOf(
        offeredPayProblem, basePayProblem, tipsProblem, incentivesProblem,
        offeredMilesProblem, actualMilesProblem, pickupMilesProblem, returnMilesProblem,
        offeredAtProblem, completedAtProblem,
        serviceProblem,
    ).all { it == null }

    fun leave() {
        if (dirty) confirmDiscard = true else onDone()
    }

    BackHandler(enabled = dirty) { confirmDiscard = true }

    Column {
        TopAppBar(
            title = {
                Text(if (tripId == null) Strings.NEW_TRIP_TITLE else Strings.EDIT_TRIP_TITLE)
            },
            navigationIcon = {
                IconButton(onClick = { leave() }) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = Strings.BACK)
                }
            },
            actions = {
                if (tripId != null) {
                    IconButton(onClick = { confirmDelete = true }) {
                        Icon(
                            imageVector = Icons.Filled.Delete,
                            contentDescription = Strings.DELETE,
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
        )

        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SectionCard(title = "What the offer said") {
                PickerField(
                    label = Strings.FIELD_SERVICE,
                    selected = services.firstOrNull { it.id == serviceId },
                    options = services,
                    optionLabel = { it.name },
                    onSelect = { serviceId = it.id; markDirty() },
                    problem = serviceProblem,
                )
                PlainField(
                    label = Strings.FIELD_OFFERED_AT,
                    value = offeredAtText,
                    onValueChange = { offeredAtText = it; markDirty() },
                    problem = offeredAtProblem,
                )
                DecimalField(
                    label = Strings.FIELD_OFFERED_PAY + " ($)",
                    value = offeredPay,
                    onValueChange = { offeredPay = it; markDirty() },
                    problem = offeredPayProblem,
                )
                DecimalField(
                    label = Strings.FIELD_OFFERED_MILES,
                    value = offeredMiles,
                    onValueChange = { offeredMiles = it; markDirty() },
                    problem = offeredMilesProblem,
                    supporting = Strings.OPTIONAL_HINT,
                )
            }

            SectionCard(title = Strings.FIELD_STATUS) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        TripStatus.COMPLETED to "Finished",
                        TripStatus.DECLINED to "Declined",
                        TripStatus.CANCELLED to "Cancelled",
                        TripStatus.OFFERED to "Not decided",
                    ).forEach { (option, label) ->
                        FilterChip(
                            selected = status == option,
                            onClick = { status = option; markDirty() },
                            label = { Text(label) },
                        )
                    }
                }
            }

            if (status.countsInEarnings) {
                SectionCard(
                    title = "What it really paid",
                    help = "Leave anything you do not know yet. The app will tell you " +
                        "which trips still need filling in rather than treating a blank " +
                        "as a zero.",
                ) {
                    DecimalField(
                        label = Strings.FIELD_BASE_PAY + " ($)",
                        value = basePay,
                        onValueChange = { basePay = it; markDirty() },
                        problem = basePayProblem,
                    )
                    DecimalField(
                        label = Strings.FIELD_TIPS + " ($)",
                        value = tips,
                        onValueChange = { tips = it; markDirty() },
                        problem = tipsProblem,
                    )
                    DecimalField(
                        label = Strings.FIELD_INCENTIVES + " ($)",
                        value = incentives,
                        onValueChange = { incentives = it; markDirty() },
                        problem = incentivesProblem,
                    )
                    PlainField(
                        label = Strings.FIELD_COMPLETED_AT,
                        value = completedAtText,
                        onValueChange = { completedAtText = it; markDirty() },
                        problem = completedAtProblem,
                        supporting = Strings.OPTIONAL_HINT,
                    )
                }
            }

            if (status.countsInEarnings) {
                SectionCard(
                    title = Strings.DRIVING_SECTION,
                    help = Strings.DRIVING_HELP,
                ) {
                    DecimalField(
                        label = Strings.FIELD_PICKUP_MILES,
                        value = pickupMiles,
                        onValueChange = { pickupMiles = it; markDirty() },
                        problem = pickupMilesProblem,
                        supporting = Strings.PICKUP_HINT,
                    )
                    DecimalField(
                        label = Strings.FIELD_ACTUAL_MILES,
                        value = actualMiles,
                        onValueChange = { actualMiles = it; markDirty() },
                        problem = actualMilesProblem,
                        supporting = Strings.DELIVERY_HINT,
                    )
                    DecimalField(
                        label = Strings.FIELD_RETURN_MILES,
                        value = returnMiles,
                        onValueChange = { returnMiles = it; markDirty() },
                        problem = returnMilesProblem,
                        supporting = Strings.RETURN_HINT,
                    )
                    // The running total, so the unpaid share is visible while
                    // typing rather than only afterwards on a report.
                    val legs = listOf(pickupMiles, actualMiles, returnMiles)
                        .mapNotNull { Miles.parseOrNull(it) }
                    if (legs.isNotEmpty()) {
                        val all = Miles.sum(legs)
                        val unpaid = Miles.sum(
                            listOf(pickupMiles, returnMiles).mapNotNull { Miles.parseOrNull(it) }
                        )
                        com.driverledger.ui.KeyValueRow(
                            label = Strings.ALL_MILES,
                            value = com.driverledger.ui.Format.miles(all),
                            emphasise = true,
                        )
                        if (unpaid.isPositive && all.isPositive) {
                            com.driverledger.ui.KeyValueRow(
                                label = Strings.UNPAID_MILES,
                                value = com.driverledger.ui.Format.miles(unpaid),
                            )
                        }
                    }
                }
            }

            SectionCard(title = "Anything else") {
                PickerField(
                    label = Strings.FIELD_VEHICLE,
                    selected = vehicles.firstOrNull { it.id == vehicleId },
                    options = vehicles,
                    optionLabel = { it.label },
                    onSelect = { vehicleId = it.id; markDirty() },
                )
                PlainField(
                    label = Strings.FIELD_NOTES,
                    value = notes,
                    onValueChange = { notes = it; markDirty() },
                    singleLine = false,
                    minLines = 2,
                )
            }

            Button(
                onClick = {
                    val service = serviceId ?: return@Button
                    val offeredAt = Format.parseDateField(offeredAtText, zone) ?: return@Button
                    val completedAt = Format.parseDateField(completedAtText, zone)
                    val trip = Trip(
                        id = existing?.id ?: Ids.newId(),
                        serviceId = service,
                        status = status,
                        offeredAt = offeredAt,
                        offeredPay = Money.parseOrNull(offeredPay) ?: Money.ZERO,
                        offeredMiles = Miles.parseOrNull(offeredMiles),
                        acceptedAt = existing?.acceptedAt
                            ?: offeredAt.takeIf { status.wasAccepted },
                        startedAt = existing?.startedAt
                            ?: offeredAt.takeIf { status.wasAccepted },
                        completedAt = completedAt,
                        basePay = Money.parseOrNull(basePay),
                        tips = Money.parseOrNull(tips),
                        incentives = Money.parseOrNull(incentives),
                        actualMiles = Miles.parseOrNull(actualMiles),
                        pickupMiles = Miles.parseOrNull(pickupMiles),
                        returnMiles = Miles.parseOrNull(returnMiles),
                        vehicleId = vehicleId,
                        shiftId = existing?.shiftId ?: shiftId,
                        notes = notes.takeIf { it.isNotBlank() },
                        deletedAt = existing?.deletedAt,
                        createdAt = existing?.createdAt ?: offeredAt,
                    )
                    scope.launch {
                        report(snackbarHostState, repository.saveTrip(trip))
                        dirty = false
                        onDone()
                    }
                },
                enabled = canSave,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 32.dp),
            ) {
                Text(Strings.SAVE)
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = Strings.CONFIRM_DELETE_TRIP_TITLE,
            body = Strings.CONFIRM_DELETE_TRIP_BODY,
            confirmLabel = Strings.DELETE,
            dismissLabel = Strings.CANCEL,
            destructive = true,
            onConfirm = {
                confirmDelete = false
                val id = tripId ?: return@ConfirmDialog
                scope.launch {
                    report(snackbarHostState, repository.deleteTrip(id))
                    dirty = false
                    onDone()
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }

    if (confirmDiscard) {
        ConfirmDialog(
            title = Strings.CONFIRM_DISCARD_TITLE,
            body = Strings.CONFIRM_DISCARD_BODY,
            confirmLabel = Strings.DISCARD,
            dismissLabel = Strings.KEEP_EDITING,
            destructive = true,
            onConfirm = { confirmDiscard = false; dirty = false; onDone() },
            onDismiss = { confirmDiscard = false },
        )
    }
}

/**
 * Validation for a money field, written as the message the driver will read.
 *
 * Blank is allowed everywhere: an unknown figure stays unknown rather than
 * becoming a zero that looks like a fact.
 */
internal fun String.problemAsMoney(): String? {
    if (isBlank()) return null
    val amount = Money.parseOrNull(this) ?: return "That is not an amount of money"
    if (amount.isNegative) return "This cannot be less than nothing"
    return null
}

internal fun String.problemAsMiles(): String? {
    if (isBlank()) return null
    val distance = Miles.parseOrNull(this) ?: return "That is not a number of miles"
    if (distance.isNegative) return "This cannot be less than nothing"
    return null
}
