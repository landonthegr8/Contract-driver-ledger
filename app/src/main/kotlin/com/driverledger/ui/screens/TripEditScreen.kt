package com.driverledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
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
import com.driverledger.core.model.TripEndReason
import com.driverledger.core.model.TripStatus
import com.driverledger.core.model.TripTimes
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.Miles
import com.driverledger.core.track.DriveLeg
import com.driverledger.core.money.Money
import com.driverledger.data.LedgerRepository
import com.driverledger.ui.ConfirmDialog
import com.driverledger.ui.DecimalField
import com.driverledger.ui.ExplainedField
import com.driverledger.ui.Format
import com.driverledger.ui.PickerField
import com.driverledger.ui.PlainField
import com.driverledger.ui.SectionCard
import com.driverledger.ui.WholeNumberField
import com.driverledger.ui.Strings
import kotlinx.coroutines.launch
import java.time.Duration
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
    var shoppingStartedAtText by rememberSaveable { mutableStateOf("") }
    var leftStoreAtText by rememberSaveable { mutableStateOf("") }
    var itemCountText by rememberSaveable { mutableStateOf("") }
    var offeredPay by rememberSaveable { mutableStateOf("") }
    var offeredMiles by rememberSaveable { mutableStateOf("") }
    var offeredMinutes by rememberSaveable { mutableStateOf("") }
    var basePay by rememberSaveable { mutableStateOf("") }
    var tips by rememberSaveable { mutableStateOf("") }
    var incentives by rememberSaveable { mutableStateOf("") }
    var actualMiles by rememberSaveable { mutableStateOf("") }
    var pickupMiles by rememberSaveable { mutableStateOf("") }
    var returnMiles by rememberSaveable { mutableStateOf("") }
    var notes by rememberSaveable { mutableStateOf("") }
    var endReason by rememberSaveable { mutableStateOf<String?>(null) }
    var dirty by rememberSaveable { mutableStateOf(false) }

    // The id this form is editing, settled before anything is saved.
    //
    // A drive can be recorded and attached to the trip while the form is still
    // open and unsaved, and that note has to name the trip it belongs to. So
    // the id is minted when the form opens rather than when Save is pressed.
    val workingTripId = rememberSaveable(tripId) { tripId ?: Ids.newId() }

    var confirmDelete by remember { mutableStateOf(false) }
    // Which terminate button was pressed, while its confirmation is open.
    var terminating by remember { mutableStateOf<TripEndReason?>(null) }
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
                shoppingStartedAtText = Format.dateField(trip.shoppingStartedAt, zone)
                // Only shown as "left the store" when there was shopping. On an
                // ordinary delivery startedAt is not a time the driver typed and
                // showing it would invite them to treat it as one.
                leftStoreAtText = if (trip.shoppingStartedAt != null) {
                    Format.dateField(trip.startedAt, zone)
                } else {
                    ""
                }
                itemCountText = trip.itemCount?.toString() ?: ""
                offeredPay = trip.offeredPay.takeIf { !it.isZero }?.toPlainString() ?: ""
                offeredMiles = trip.offeredMiles?.toBigDecimal()?.stripTrailingZeros()
                    ?.toPlainString() ?: ""
                offeredMinutes = trip.offeredDuration?.toMinutes()?.toString() ?: ""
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
                endReason = trip.endReason?.name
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

    // The three timestamps, parsed once, so every message below and the save
    // itself are reading the same values.
    val offeredAt = Format.parseDateField(offeredAtText, zone)
    val completedAt = Format.parseDateField(completedAtText, zone)
    val shoppingStartedAt = Format.parseDateField(shoppingStartedAtText, zone)
    val leftStoreAt = Format.parseDateField(leftStoreAtText, zone)

    val completedAtProblem = when {
        completedAtText.isBlank() -> null
        completedAt == null -> "Use the shape 2026-11-27 18:40"
        // The model refuses a trip that finished before it was accepted. Said
        // here instead, because a refusal the driver reads while looking at the
        // field is worth more than one they read after pressing Save.
        offeredAt != null && completedAt.isBefore(offeredAt) ->
            "You cannot have finished before the offer came in"
        shoppingStartedAt != null && completedAt.isBefore(shoppingStartedAt) ->
            "You cannot have finished before you walked into the store"
        else -> null
    }
    val shoppingStartedAtProblem = when {
        shoppingStartedAtText.isBlank() -> null
        shoppingStartedAt == null -> "Use the shape 2026-11-27 18:40"
        offeredAt != null && shoppingStartedAt.isBefore(offeredAt) ->
            "You cannot have been in the store before the offer came in"
        else -> null
    }
    val leftStoreAtProblem = when {
        leftStoreAtText.isBlank() -> null
        leftStoreAt == null -> "Use the shape 2026-11-27 18:40"
        shoppingStartedAtText.isBlank() ->
            "Fill in when you walked in first, or leave this blank"
        shoppingStartedAt != null && leftStoreAt.isBefore(shoppingStartedAt) ->
            "You cannot have left the store before you walked in"
        else -> null
    }
    val offeredMinutesProblem = when {
        offeredMinutes.isBlank() -> null
        offeredMinutes.trim().toIntOrNull() == null -> "That is not a number of minutes"
        offeredMinutes.trim().toInt() < 0 -> "This cannot be less than nothing"
        else -> null
    }
    val itemCountProblem = when {
        itemCountText.isBlank() -> null
        itemCountText.trim().toIntOrNull() == null -> "That is not a whole number of items"
        itemCountText.trim().toInt() < 0 -> "This cannot be less than nothing"
        else -> null
    }
    val serviceProblem = if (serviceId == null) "Choose which platform this was" else null

    val canSave = loaded && listOf(
        offeredPayProblem, basePayProblem, tipsProblem, incentivesProblem,
        offeredMilesProblem, actualMilesProblem, pickupMilesProblem, returnMilesProblem,
        offeredAtProblem, completedAtProblem, offeredMinutesProblem,
        shoppingStartedAtProblem, leftStoreAtProblem, itemCountProblem,
        serviceProblem,
    ).all { it == null }

    // Which drive the record button offers to measure: the first leg with
    // nothing in it, which is almost always the one about to be driven.
    val suggestedLeg = when {
        // A job terminated with a return has exactly one drive left in it,
        // and it is the drive back to the store. Suggesting the delivery leg
        // here -- which is what the empty-box rule would do, since the
        // delivery never happened -- would point at a drive that is not going
        // to take place.
        endReason == TripEndReason.TERMINATED_WITH_RETURN.name -> DriveLeg.RETURN
        pickupMiles.isBlank() -> DriveLeg.PICKUP
        actualMiles.isBlank() -> DriveLeg.DELIVERY
        else -> DriveLeg.RETURN
    }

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
                // The offer's other claim. Recorded for the same reason as
                // its mileage: so it can be held against what happened.
                ExplainedField(
                    label = Strings.FIELD_OFFERED_MINUTES,
                    value = offeredMinutes,
                    onValueChange = { offeredMinutes = it; markDirty() },
                    helpTitle = Strings.FIELD_OFFERED_MINUTES,
                    helpBody = Strings.OFFERED_MINUTES_HELP,
                    supporting = Strings.OFFERED_MINUTES_SHORT,
                    problem = offeredMinutesProblem,
                )
            }

            SectionCard(title = Strings.FIELD_STATUS) {
                // FlowRow, not a horizontally scrolling Row. A row that
                // scrolls sideways with nothing to say so hides its last
                // option completely: on a phone the final chip was simply cut
                // off at the screen edge, and a choice nobody can see is a
                // choice nobody has.
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
                    title = Strings.SHOPPING_SECTION,
                    help = Strings.SHOPPING_HELP,
                ) {
                    PlainField(
                        label = Strings.FIELD_SHOPPING_STARTED_AT,
                        value = shoppingStartedAtText,
                        onValueChange = { shoppingStartedAtText = it; markDirty() },
                        problem = shoppingStartedAtProblem,
                        supporting = Strings.SHOPPING_STARTED_HINT,
                    )
                    PlainField(
                        label = Strings.FIELD_LEFT_STORE_AT,
                        value = leftStoreAtText,
                        onValueChange = { leftStoreAtText = it; markDirty() },
                        problem = leftStoreAtProblem,
                        supporting = Strings.LEFT_STORE_HINT,
                    )
                    WholeNumberField(
                        label = Strings.FIELD_ITEM_COUNT,
                        value = itemCountText,
                        onValueChange = { itemCountText = it; markDirty() },
                        problem = itemCountProblem,
                        supporting = Strings.ITEM_COUNT_HINT,
                    )

                    // The time in the store, while it is being typed. The whole
                    // reason these fields exist is that this figure is usually a
                    // surprise, and it is no use to anybody on a report later.
                    val shoppingEnd = leftStoreAt ?: completedAt
                    if (shoppingStartedAt != null && shoppingEnd != null &&
                        !shoppingEnd.isBefore(shoppingStartedAt)
                    ) {
                        val shopping = Duration.between(shoppingStartedAt, shoppingEnd)
                        com.driverledger.ui.KeyValueRow(
                            label = Strings.SHOPPING_TIME,
                            value = Format.duration(shopping),
                            emphasise = true,
                        )
                        val items = itemCountText.trim().toIntOrNull() ?: 0
                        if (items > 0) {
                            com.driverledger.ui.KeyValueRow(
                                label = Strings.SHOPPING_PER_ITEM,
                                value = (shopping.seconds / items).toString(),
                            )
                        }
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

            if (status.countsInEarnings) {
                DriveRecordingPanel(
                    tripId = workingTripId,
                    shiftId = existing?.shiftId ?: shiftId,
                    suggestedLeg = suggestedLeg,
                    repository = repository,
                    snackbarHostState = snackbarHostState,
                    onMeasured = { leg, miles ->
                        val text = Format.milesPlain(miles)
                        when (leg) {
                            DriveLeg.PICKUP -> pickupMiles = text
                            DriveLeg.DELIVERY -> actualMiles = text
                            DriveLeg.RETURN -> returnMiles = text
                            // Not offered on this screen: the drive home
                            // belongs to the shift, not to one trip.
                            DriveLeg.HOME -> Unit
                        }
                        markDirty()
                    },
                )
            }

            // Only for a job that was actually taken on. There is nothing to
            // terminate about an offer that was declined or not decided.
            if (status.wasAccepted) {
                SectionCard(
                    title = Strings.TERMINATE_SECTION,
                    help = Strings.TERMINATE_HELP,
                ) {
                    val already = endReason?.let { name ->
                        TripEndReason.entries.firstOrNull { it.name == name }
                    }
                    if (already != null) {
                        com.driverledger.ui.KeyValueRow(
                            label = Strings.TERMINATED_LABEL,
                            value = already.label,
                            emphasise = true,
                        )
                    }
                    OutlinedButton(
                        onClick = { terminating = TripEndReason.TERMINATED_NO_PAY },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(Strings.TERMINATE_NO_PAY)
                    }
                    OutlinedButton(
                        onClick = { terminating = TripEndReason.TERMINATED_WITH_RETURN },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(Strings.TERMINATE_WITH_RETURN)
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
                    val offered = offeredAt ?: return@Button
                    val acceptedAt = existing?.acceptedAt
                        ?: offered.takeIf { status.wasAccepted }
                    // When the delivery leg began. The rule, and the reason
                    // it is not simply "when the offer arrived", are in
                    // TripTimes, where they can be tested.
                    val startedAt = TripTimes.deliveryStart(
                        offeredAt = offered,
                        wasAccepted = status.wasAccepted,
                        existingStartedAt = existing?.startedAt,
                        leftStoreAt = leftStoreAt,
                        shoppingStartedAt = shoppingStartedAt,
                    )
                    val trip = try {
                        Trip(
                            id = workingTripId,
                            serviceId = service,
                            status = status,
                            offeredAt = offered,
                            offeredPay = Money.parseOrNull(offeredPay) ?: Money.ZERO,
                            offeredMiles = Miles.parseOrNull(offeredMiles),
                            offeredDuration = offeredMinutes.trim().toIntOrNull()
                                ?.let { Duration.ofMinutes(it.toLong()) },
                            acceptedAt = acceptedAt,
                            shoppingStartedAt = shoppingStartedAt,
                            itemCount = itemCountText.trim().toIntOrNull(),
                            startedAt = startedAt,
                            completedAt = completedAt,
                            basePay = Money.parseOrNull(basePay),
                            tips = Money.parseOrNull(tips),
                            incentives = Money.parseOrNull(incentives),
                            actualMiles = Miles.parseOrNull(actualMiles),
                            pickupMiles = Miles.parseOrNull(pickupMiles),
                            returnMiles = Miles.parseOrNull(returnMiles),
                            vehicleId = vehicleId,
                            shiftId = existing?.shiftId ?: shiftId,
                            endReason = endReason?.let { name ->
                                TripEndReason.entries.firstOrNull { it.name == name }
                            },
                            notes = notes.takeIf { it.isNotBlank() },
                            deletedAt = existing?.deletedAt,
                            createdAt = existing?.createdAt ?: offered,
                        )
                    } catch (refused: IllegalArgumentException) {
                        // Every rule the model enforces is also checked above,
                        // field by field, so this should be unreachable. It is
                        // here because "should be" is not "is", and the
                        // alternative to catching it is the form closing itself
                        // and taking the driver's typing with it.
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                refused.message ?: "That cannot be saved as it is."
                            )
                        }
                        return@Button
                    }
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

    terminating?.let { reason ->
        val withReturn = reason == TripEndReason.TERMINATED_WITH_RETURN
        ConfirmDialog(
            title = if (withReturn) {
                Strings.TERMINATE_RETURN_TITLE
            } else {
                Strings.TERMINATE_NO_PAY_TITLE
            },
            body = if (withReturn) Strings.TERMINATE_RETURN_BODY else Strings.TERMINATE_NO_PAY_BODY,
            details = buildList {
                if (withReturn) add(Strings.TERMINATE_RETURN_DRIVE)
                add(Strings.TERMINATE_KEEPS_RECORD)
            },
            confirmLabel = Strings.TERMINATE_CONFIRM,
            dismissLabel = Strings.CANCEL,
            destructive = true,
            onConfirm = {
                terminating = null
                endReason = reason.name
                status = TripStatus.CANCELLED
                // The tip goes either way; the base pay only goes when
                // nothing was paid at all. Both are left editable, because
                // the driver can see their own statement and this app cannot.
                tips = "0"
                if (!withReturn) {
                    basePay = "0"
                    incentives = "0"
                }
                if (completedAtText.isBlank()) {
                    completedAtText = Format.dateField(Instant.now(), zone)
                }
                markDirty()
            },
            onDismiss = { terminating = null },
        )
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
