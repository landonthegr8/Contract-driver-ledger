package com.driverledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.dp
import com.driverledger.core.calc.Aggregator
import com.driverledger.core.calc.HourlyBasis
import com.driverledger.core.calc.Ledger
import com.driverledger.core.calc.PeriodGranularity
import com.driverledger.core.calc.Periods
import com.driverledger.core.calc.Summary
import com.driverledger.core.money.Miles
import com.driverledger.data.LedgerRepository
import com.driverledger.data.WriteOutcome
import com.driverledger.track.DriveRecorder
import com.driverledger.ui.ExplainedField
import com.driverledger.ui.FigureTile
import com.driverledger.ui.Format
import com.driverledger.ui.KeyValueRow
import com.driverledger.ui.LedgerContent
import com.driverledger.ui.SectionCard
import com.driverledger.ui.Strings
import com.driverledger.ui.WarningBanner
import com.driverledger.ui.lossColor
import com.driverledger.ui.profitColor
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch

/** Which stretch of time the dashboard is showing. */
private enum class DashboardPeriod(val label: String, val granularity: PeriodGranularity) {
    TODAY(Strings.PERIOD_TODAY, PeriodGranularity.DAY),
    WEEK(Strings.PERIOD_WEEK, PeriodGranularity.WEEK),
    MONTH(Strings.PERIOD_MONTH, PeriodGranularity.MONTH),
    ALL(Strings.PERIOD_ALL, PeriodGranularity.ALL_TIME),
}

/**
 * The at-a-glance screen.
 *
 * It answers one question before anything else: **what did I keep?** That
 * figure is the largest thing on the screen, and the figures that explain it —
 * what was offered, what was paid, what it cost — sit underneath in that
 * order, because that is the order the money actually moves in.
 *
 * Everything else a driver might want is a tap away rather than on this
 * screen. One job at a time.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    repository: LedgerRepository,
    snackbarHostState: SnackbarHostState,
    onRecordOffer: () -> Unit,
    onAddFuel: () -> Unit,
    onSeeRecords: () -> Unit,
    onOpenHowTo: () -> Unit,
) {
    var period by rememberSaveable { mutableStateOf(DashboardPeriod.TODAY) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val openShiftFlow = remember(repository) { repository.observeOpenShift() }
    val openShift by openShiftFlow.collectAsState(initial = null)
    var endingShift by remember { mutableStateOf(false) }

    // What the shift has measured and no trip has taken yet.
    val measuredFlow = remember(repository, openShift?.id) {
        openShift?.id?.let { repository.observeUnclaimedShiftMiles(it) }
    }
    val measuredSoFar by (measuredFlow ?: emptyFlow()).collectAsState(initial = Miles.ZERO)

    Column {
        TopAppBar(
            title = { Text(Strings.DASHBOARD_TITLE) },
            // On this screen rather than buried in Setup: this is where
            // somebody who has just installed the app is standing, and the
            // thing they need is not a field explained but an order of
            // operations.
            actions = {
                IconButton(onClick = onOpenHowTo) {
                    Icon(
                        imageVector = Icons.Filled.HelpOutline,
                        contentDescription = Strings.HOWTO_TITLE,
                    )
                }
            },
        )

        LedgerContent(repository = repository) { ledger ->
            val summary = summaryFor(ledger, period)

            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item {
                    // Scrolls sideways rather than wrapping, so the four
                    // choices stay on one line on a narrow phone.
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DashboardPeriod.entries.forEach { option ->
                            FilterChip(
                                selected = period == option,
                                onClick = { period = option },
                                label = { Text(option.label) },
                            )
                        }
                    }
                }

                if (ledger.trips.isEmpty()) {
                    item {
                        // No button here. "Right now" sits a couple of
                        // inches below with the same "Record an offer" in it,
                        // and two identical buttons on one screen make a
                        // driver stop and work out whether they do the same
                        // thing. The one in the card stays, because it is
                        // there whether or not anything has been recorded.
                        com.driverledger.ui.EmptyState(
                            title = Strings.NO_RECORDS_YET,
                            body = Strings.NO_RECORDS_BODY,
                            // Not a second "Record an offer", which is the
                            // note above: a way out for somebody who does not
                            // yet know what to record or in what order.
                            action = {
                                TextButton(onClick = onOpenHowTo) {
                                    Text(Strings.HOWTO_OPEN)
                                }
                            },
                        )
                    }
                } else {
                    item { HeadlineCard(summary) }
                    item { WhereItWentCard(summary) }
                    item { RatesCard(summary) }
                    item {
                        TextButton(onClick = onSeeRecords) {
                            Text("See every record")
                        }
                    }
                }

                item {
                    ShiftAndActionsCard(
                        shiftStartedAt = openShift?.startedAt,
                        measuredSoFar = measuredSoFar.takeIf { openShift != null },
                        zone = ledger.zone,
                        onStartShift = {
                            scope.launch {
                                val started = repository.startShift(null, null)
                                report(snackbarHostState, started)
                                // The measuring begins with the shift, which
                                // is the whole point: the drive out happens
                                // before there is any offer to attach it to.
                                if (started is WriteOutcome.Saved) {
                                    val shiftId = repository.openShiftId()
                                    val blocked = DriveRecorder.blockedReason(context)
                                    when {
                                        shiftId == null -> Unit
                                        // Say why, and leave no empty tally
                                        // behind. The shift still works; the
                                        // miles just have to be typed.
                                        blocked != null ->
                                            snackbarHostState.showSnackbar(blocked)
                                        else -> {
                                            repository.beginShiftRecording(shiftId)
                                            DriveRecorder.start(
                                                context = context,
                                                leg = null,
                                                tripId = null,
                                                shiftId = shiftId,
                                            )?.let { refusal ->
                                                snackbarHostState.showSnackbar(refusal)
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        onEndShift = { endingShift = true },
                        onRecordOffer = onRecordOffer,
                        onAddFuel = onAddFuel,
                    )
                }
            }
        }
    }

    if (endingShift) {
        EndShiftDialog(
            onDismiss = { endingShift = false },
            onEnd = { milesHome, milesOffTrip ->
                endingShift = false
                scope.launch {
                    // The last stretch before the recorder is torn down, and
                    // then whatever no trip ever claimed becomes the shift's
                    // own mileage -- unless the driver typed a figure, in
                    // which case theirs wins.
                    val shiftId = openShift?.id
                    var measured: Miles? = null
                    if (shiftId != null) {
                        val state = DriveRecorder.state.value
                        if (state?.shiftId == shiftId) {
                            val unsaved = DriveRecorder.takeUnsavedDistance()
                            if (unsaved.isPositive) {
                                repository.addShiftMiles(shiftId, unsaved, state.measurement)
                            }
                            DriveRecorder.stop(context)
                        }
                        measured = repository.unclaimedShiftMiles(shiftId)
                            .takeIf { it.isPositive }
                    }
                    report(
                        snackbarHostState,
                        repository.endOpenShift(
                            homeMiles = milesHome,
                            unassignedMiles = milesOffTrip ?: measured,
                        ),
                    )
                }
            },
        )
    }
}

/**
 * Asked at the one moment it can be answered honestly: as the shift ends.
 *
 * The driver knows right now whether they are heading straight home or
 * stopping on the way. Asking later, off a list, would get a guess.
 *
 * Both buttons end the shift. The only choice is whether the drive home gets
 * counted, which is why neither of them is a cancel — pressing Back leaves the
 * shift running, which is also a real answer.
 */
@Composable
private fun EndShiftDialog(
    onDismiss: () -> Unit,
    onEnd: (Miles?, Miles?) -> Unit,
) {
    var homeMiles by rememberSaveable { mutableStateOf("") }
    var offTripMiles by rememberSaveable { mutableStateOf("") }
    val homeProblem = homeMiles.problemAsMiles()
    val offTripProblem = offTripMiles.problemAsMiles()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(Strings.END_SHIFT_TITLE) },
        text = {
            // Both explanations live behind their "What's this?" buttons. They
            // are each three paragraphs, and inline they would push the
            // buttons off a phone screen -- which is exactly what happened
            // once already, on the vehicle dialog.
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExplainedField(
                    label = Strings.FIELD_HOME_MILES,
                    value = homeMiles,
                    onValueChange = { homeMiles = it },
                    helpTitle = Strings.FIELD_HOME_MILES,
                    helpBody = Strings.HOME_MILES_HELP,
                    supporting = Strings.HOME_MILES_HINT,
                    problem = homeProblem,
                )
                ExplainedField(
                    label = Strings.FIELD_OFFTRIP_MILES,
                    value = offTripMiles,
                    onValueChange = { offTripMiles = it },
                    helpTitle = Strings.FIELD_OFFTRIP_MILES,
                    helpBody = Strings.OFFTRIP_MILES_HELP,
                    supporting = Strings.OFFTRIP_MILES_SHORT,
                    problem = offTripProblem,
                )
            }
        },
        // One button that ends the shift, and one that goes back. The old
        // dialog had "End shift" and "Don't count it", which with two fields
        // would have meant "don't count" one of two different things.
        confirmButton = {
            TextButton(
                enabled = homeProblem == null && offTripProblem == null,
                onClick = {
                    onEnd(Miles.parseOrNull(homeMiles), Miles.parseOrNull(offTripMiles))
                },
            ) {
                Text(Strings.END_SHIFT)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(Strings.CANCEL) }
        },
    )
}

/**
 * The bucket covering right now.
 *
 * `byPeriod` returns buckets newest first, but the newest bucket is not
 * necessarily the current one: open the app on a quiet Tuesday and the most
 * recent day with records might be Saturday. Showing Saturday's takings under
 * the heading "Today" would be a plain lie, so a period with nothing in it
 * comes back as a bucket of zeroes carrying the right label.
 */
private fun summaryFor(ledger: Ledger, period: DashboardPeriod): Summary {
    if (period == DashboardPeriod.ALL) return ledger.overall()

    val today = java.time.LocalDate.now(ledger.zone)
    val current = ledger.byPeriod(period.granularity).firstOrNull { bucket ->
        val key = bucket.key ?: return@firstOrNull false
        !today.isBefore(key.start) && today.isBefore(key.endExclusive)
    }
    if (current != null) return current

    return Aggregator.overall(emptyList()).copy(
        label = period.label,
        key = Periods.keyFor(today, period.granularity),
    )
}

@Composable
private fun HeadlineCard(summary: Summary) {
    SectionCard(title = summary.label) {
        FigureTile(
            label = Strings.NET_PROFIT,
            value = Format.money(summary.netProfit),
            signedValue = summary.netProfit.cents,
            help = Strings.NET_PROFIT_HELP,
            emphasise = true,
        )
        if (summary.netProfit.isNegative) {
            Text(
                text = "You spent more than you were paid over this period.",
                style = MaterialTheme.typography.bodyMedium,
                color = lossColor,
            )
        }
        WarningBanner(
            messages = summary.warnings.map { it.message },
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

@Composable
private fun WhereItWentCard(summary: Summary) {
    SectionCard(title = "Where it went") {
        KeyValueRow(Strings.OFFERED_PAY, Format.money(summary.offeredPay))
        KeyValueRow(Strings.GROSS_EARNINGS, Format.money(summary.grossEarnings), emphasise = true)
        KeyValueRow("  Base pay", Format.money(summary.basePay))
        KeyValueRow("  Tips", Format.money(summary.tips))
        KeyValueRow("  Bonuses", Format.money(summary.incentives))
        KeyValueRow("Fuel", "-" + Format.moneyMagnitude(summary.fuelCost), valueColor = lossColor)
        KeyValueRow(
            label = "Other running costs",
            value = "-" + Format.moneyMagnitude(summary.directCosts - summary.fuelCost),
            valueColor = lossColor,
        )
        if (summary.standingCharges.isPositive) {
            KeyValueRow(
                label = "Share of standing charges",
                value = "-" + Format.moneyMagnitude(summary.standingCharges),
                valueColor = lossColor,
            )
        }
        if (summary.commuteCosts.isPositive) {
            KeyValueRow(
                label = Strings.COST_OF_DRIVING_HOME,
                value = "-" + Format.moneyMagnitude(summary.commuteCosts),
                valueColor = lossColor,
            )
        }
        KeyValueRow(
            label = Strings.NET_PROFIT,
            value = Format.money(summary.netProfit),
            valueColor = if (summary.netProfit.isNegative) lossColor else profitColor,
            emphasise = true,
        )
    }
}

@Composable
private fun RatesCard(summary: Summary) {
    SectionCard(
        title = "What that works out to",
        help = when (summary.hourlyBasis) {
            HourlyBasis.CLOCKED -> Strings.HOURS_FROM_SHIFTS
            HourlyBasis.ON_TRIP -> Strings.HOURS_FROM_TRIPS
            HourlyBasis.NONE -> Strings.HOURS_NONE
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            FigureTile(
                label = Strings.PER_HOUR,
                value = Format.perHour(summary.netPerHour),
                modifier = Modifier.weight(1f),
            )
            FigureTile(
                label = Strings.PER_MILE,
                value = Format.perMile(summary.netPerMile),
                modifier = Modifier.weight(1f),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            FigureTile(
                label = Strings.TRIPS,
                value = summary.earningTrips.toString(),
                modifier = Modifier.weight(1f),
            )
            FigureTile(
                label = Strings.ACCEPTANCE,
                value = Format.percent(summary.acceptanceRate),
                modifier = Modifier.weight(1f),
            )
        }
        summary.unpaidMileageShare?.let { share ->
            FigureTile(
                label = Strings.UNPAID_SHARE,
                value = Format.percent(share),
                help = Strings.UNPAID_HELP,
            )
        }
        KeyValueRow(Strings.ALL_MILES, Format.miles(summary.totalMiles), emphasise = true)
        KeyValueRow("  Paid leg", Format.miles(summary.actualMiles))
        KeyValueRow("  To pickups (unpaid)", Format.miles(summary.pickupMiles))
        KeyValueRow("  Driving away (unpaid)", Format.miles(summary.returnMiles))
        if (summary.commuteMiles.isPositive) {
            KeyValueRow("  Driving home (unpaid)", Format.miles(summary.commuteMiles))
        }
        if (summary.mileageVariance.isPositive) {
            KeyValueRow(
                label = Strings.MILES_OVER_OFFER,
                value = Format.miles(summary.mileageVariance),
            )
        }
        KeyValueRow("Time counted", Format.duration(summary.hourlyWindow))
    }
}

@Composable
private fun ShiftAndActionsCard(
    shiftStartedAt: java.time.Instant?,
    zone: java.time.ZoneId,
    measuredSoFar: Miles?,
    onStartShift: () -> Unit,
    onEndShift: () -> Unit,
    onRecordOffer: () -> Unit,
    onAddFuel: () -> Unit,
) {
    SectionCard(title = "Right now") {
        if (shiftStartedAt != null) {
            KeyValueRow(Strings.SHIFT_RUNNING, Format.time(shiftStartedAt, zone))
            // Miles measured since the shift began that no trip has taken.
            // Shown so the driver can see it working, and see it stop if the
            // system ever kills the service out from under it.
            if (measuredSoFar != null) {
                KeyValueRow(
                    label = Strings.SHIFT_RECORDING,
                    value = if (measuredSoFar.isPositive) {
                        Format.miles(measuredSoFar)
                    } else {
                        Strings.SHIFT_MILES_NONE
                    },
                    emphasise = measuredSoFar.isPositive,
                )
            }
            OutlinedButton(onClick = onEndShift, modifier = Modifier.fillMaxWidth()) {
                Text(Strings.END_SHIFT)
            }
        } else {
            OutlinedButton(onClick = onStartShift, modifier = Modifier.fillMaxWidth()) {
                Text(Strings.START_SHIFT)
            }
        }
        Button(onClick = onRecordOffer, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Text(Strings.RECORD_OFFER)
        }
        OutlinedButton(onClick = onAddFuel, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.LocalGasStation, contentDescription = null)
            Text(Strings.ADD_FUEL)
        }
    }
}

/** Shows what came of a write, and offers the undo when there is one. */
internal suspend fun report(host: SnackbarHostState, outcome: WriteOutcome) {
    when (outcome) {
        is WriteOutcome.Saved -> {
            val undo = outcome.undo
            if (undo == null) {
                host.showSnackbar(outcome.message)
            } else {
                val result = host.showSnackbar(
                    message = outcome.message,
                    actionLabel = Strings.UNDO,
                    withDismissAction = true,
                )
                if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) {
                    // An undo can fail too, so it reports like any other write.
                    // Showing nothing would leave the driver believing their
                    // record came back when it did not.
                    when (val undone = undo()) {
                        is WriteOutcome.Saved -> host.showSnackbar(undone.message)
                        is WriteOutcome.Refused -> host.showSnackbar(undone.message)
                        is WriteOutcome.Failed -> host.showSnackbar(undone.message)
                    }
                }
            }
        }
        is WriteOutcome.Refused -> host.showSnackbar(outcome.message)
        is WriteOutcome.Failed -> host.showSnackbar(outcome.message)
    }
}
