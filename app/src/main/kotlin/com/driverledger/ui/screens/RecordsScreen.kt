package com.driverledger.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.driverledger.core.calc.CalculatedTrip
import com.driverledger.core.calc.Ledger
import com.driverledger.core.model.TripStatus
import com.driverledger.data.LedgerRepository
import com.driverledger.ui.Format
import com.driverledger.ui.KeyValueRow
import com.driverledger.ui.LedgerContent
import com.driverledger.ui.Strings
import com.driverledger.ui.lossColor
import com.driverledger.ui.profitColor

private enum class RecordFilter(val label: String) {
    ALL(Strings.FILTER_ALL),
    COMPLETED(Strings.FILTER_COMPLETED),
    DECLINED(Strings.FILTER_DECLINED),
    NEEDS_ATTENTION(Strings.FILTER_NEEDS_ATTENTION),
}

/**
 * The detailed view: every record, newest first, with its own figures.
 *
 * This is deliberately separate from the dashboard. The dashboard is for
 * glancing at between orders; this is for sitting down with afterwards. The
 * "Needs filling in" filter exists because trips saved in a hurry are the
 * normal case, and finding them again should take one tap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordsScreen(
    repository: LedgerRepository,
    snackbarHostState: SnackbarHostState,
    onEditTrip: (String) -> Unit,
    onRecordOffer: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf(RecordFilter.ALL) }

    Scaffold(
        topBar = { TopAppBar(title = { Text(Strings.RECORDS_TITLE) }) },
        floatingActionButton = {
            FloatingActionButton(onClick = onRecordOffer) {
                Icon(Icons.Filled.Add, contentDescription = Strings.RECORD_OFFER)
            }
        },
    ) { padding ->
        LedgerContent(repository = repository, modifier = Modifier.padding(padding)) { ledger ->
            val shown = ledger.trips.filter { it.matches(filter) }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        RecordFilter.entries.forEach { option ->
                            FilterChip(
                                selected = filter == option,
                                onClick = { filter = option },
                                label = { Text(option.label) },
                            )
                        }
                    }
                }

                if (shown.isEmpty()) {
                    item {
                        com.driverledger.ui.EmptyState(
                            title = if (ledger.trips.isEmpty()) {
                                Strings.NO_RECORDS_YET
                            } else {
                                "Nothing matches that filter"
                            },
                            body = if (ledger.trips.isEmpty()) {
                                Strings.NO_RECORDS_BODY
                            } else {
                                "Try \"All\"."
                            },
                        )
                    }
                } else {
                    items(shown, key = { it.trip.id }) { calculated ->
                        TripRow(
                            calculated = calculated,
                            ledger = ledger,
                            onClick = { onEditTrip(calculated.trip.id) },
                        )
                    }
                }
            }
        }
    }
}

private fun CalculatedTrip.matches(filter: RecordFilter): Boolean = when (filter) {
    RecordFilter.ALL -> true
    RecordFilter.COMPLETED -> trip.status == TripStatus.COMPLETED
    RecordFilter.DECLINED -> trip.status == TripStatus.DECLINED
    RecordFilter.NEEDS_ATTENTION -> economics.hasWarnings
}

@Composable
private fun TripRow(
    calculated: CalculatedTrip,
    ledger: Ledger,
    onClick: () -> Unit,
) {
    val trip = calculated.trip
    val economics = calculated.economics
    val serviceName = ledger.serviceName(trip.serviceId)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = serviceName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = Format.dayAndTime(calculated.costingMoment, ledger.zone),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (trip.status.countsInEarnings) {
                        Text(
                            text = Format.money(economics.netProfit),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (economics.netProfit.isNegative) lossColor else profitColor,
                        )
                        Text(
                            text = "kept",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        Text(
                            text = statusLabel(trip.status),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (economics.hasWarnings) {
                Surface(
                    modifier = Modifier.padding(top = 8.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    shape = MaterialTheme.shapes.small,
                ) {
                    Text(
                        text = Strings.NEEDS_ATTENTION_BADGE,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }

            Column(modifier = Modifier.padding(top = 8.dp)) {
                KeyValueRow(Strings.OFFERED_PAY, Format.money(trip.offeredPay))
                if (trip.status.countsInEarnings) {
                    KeyValueRow(Strings.GROSS_EARNINGS, Format.money(economics.grossEarnings))
                    KeyValueRow(
                        label = Strings.OVERHEAD,
                        value = "-" + Format.moneyMagnitude(economics.totalOverhead),
                        valueColor = lossColor,
                    )
                    KeyValueRow(
                        label = "All miles (offer said ${Format.milesPlain(trip.offeredMiles)})",
                        value = Format.miles(economics.billableMiles),
                    )
                    economics.unpaidMiles?.takeIf { it.isPositive }?.let { unpaid ->
                        KeyValueRow(
                            label = "  of which unpaid",
                            value = Format.miles(unpaid),
                        )
                    }
                    KeyValueRow("Time on trip", Format.duration(economics.duration))
                } else {
                    KeyValueRow(
                        label = "Miles the offer claimed",
                        value = Format.miles(trip.offeredMiles),
                    )
                }
            }
        }
    }
}

private fun statusLabel(status: TripStatus): String = when (status) {
    TripStatus.OFFERED -> "Not decided"
    TripStatus.DECLINED -> "Declined"
    TripStatus.ACCEPTED -> "In progress"
    TripStatus.COMPLETED -> "Finished"
    TripStatus.CANCELLED -> "Cancelled"
}
