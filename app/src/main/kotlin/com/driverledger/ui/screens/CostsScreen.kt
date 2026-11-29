package com.driverledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.driverledger.core.model.CostBasis
import com.driverledger.core.model.CostPeriod
import com.driverledger.core.model.CostRule
import com.driverledger.core.model.FixedCostAllocation
import com.driverledger.core.model.Ids
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerHour
import com.driverledger.core.money.MoneyPerMile
import com.driverledger.data.LedgerRepository
import com.driverledger.ui.ConfirmDialog
import com.driverledger.ui.DecimalField
import com.driverledger.ui.Format
import com.driverledger.ui.KeyValueRow
import com.driverledger.ui.LedgerContent
import com.driverledger.ui.PickerField
import com.driverledger.ui.PlainField
import com.driverledger.ui.SectionCard
import com.driverledger.ui.Strings
import kotlinx.coroutines.launch

/**
 * What the car costs to run, beyond fuel.
 *
 * Fuel is measured from receipts and is not here. These are the costs nobody
 * sees going out: tyres wearing, the service that comes due, the value the car
 * loses every mile, the insurance that is owed whether the phone is on or not.
 * Leaving them out is how a driver concludes they made twenty dollars an hour.
 *
 * Every figure is the driver's own. The ones the app starts with are labelled
 * "edit me", because a number invented by an app is not evidence.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CostsScreen(
    repository: LedgerRepository,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<CostRule?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<CostRule?>(null) }

    Column {
        TopAppBar(
            title = { Text(Strings.COSTS_TITLE) },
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
                        text = Strings.COSTS_INTRO,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                items(ledger.costRules, key = { it.id }) { rule ->
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = rule.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { deleting = rule }) {
                                    Icon(
                                        imageVector = Icons.Filled.Delete,
                                        contentDescription = Strings.DELETE + " " + rule.label,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                            KeyValueRow("Charged", basisLabel(rule.basis))
                            KeyValueRow("Amount", amountLabel(rule))
                            if (rule.basis == CostBasis.FIXED_PER_PERIOD) {
                                KeyValueRow("Period", rule.period?.name?.lowercase() ?: "—")
                                KeyValueRow("Shared out by", allocationLabel(rule.allocation))
                            }
                            if (!rule.active) {
                                Text(
                                    text = "Turned off",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            OutlinedButton(
                                onClick = { editing = rule },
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
                        Text(Strings.ADD_COST)
                    }
                }
            }
        }
    }

    if (editing != null || creating) {
        CostRuleDialog(
            existing = editing,
            onDismiss = { editing = null; creating = false },
            onSave = { rule ->
                editing = null
                creating = false
                scope.launch { report(snackbarHostState, repository.saveCostRule(rule)) }
            },
        )
    }

    deleting?.let { rule ->
        // Deleting an operating cost is permanent, by decision: there is no
        // undo and no copy kept. So the confirmation has to explain the whole
        // consequence rather than ask "are you sure?", because the one thing a
        // driver cannot guess is that this reaches backwards into figures they
        // have already filed.
        ConfirmDialog(
            title = "Delete \"${rule.label}\" for good?",
            body = "This cannot be undone. The cost is removed permanently and " +
                "the app keeps no copy of it.",
            details = listOf(
                "What is going: " + describeForDeletion(rule) + ".",
                "Every total is worked out again, including days, weeks and months " +
                    "you have already finished, exported, or used for your taxes. " +
                    "The profit shown for those periods will go UP, because a cost " +
                    "that was being charged against them no longer is. That is not " +
                    "extra money you made. It is the same money, counted a " +
                    "different way.",
                "Your records are not touched. Every trip, mile, payment, tip and " +
                    "fuel receipt stays exactly as it is, and fuel is measured from " +
                    "your receipts rather than from these costs.",
                "Changing the amount instead would move those same past figures, " +
                    "and so would setting it to zero. There is no way inside the app " +
                    "to remove this cost and keep your old numbers.",
                "If you want a record of your figures as they stand now, tap " +
                    "${Strings.CANCEL}, go to Setup \u2192 Your data \u2192 Export, save the " +
                    "spreadsheet, and come back to this afterwards.",
            ),
            confirmLabel = Strings.DELETE,
            dismissLabel = Strings.CANCEL,
            destructive = true,
            onConfirm = {
                deleting = null
                scope.launch { report(snackbarHostState, repository.deleteCostRule(rule.id)) }
            },
            onDismiss = { deleting = null },
        )
    }
}

/** The one form for adding or changing an operating cost. */
@Composable
private fun CostRuleDialog(
    existing: CostRule?,
    onDismiss: () -> Unit,
    onSave: (CostRule) -> Unit,
) {
    // rememberSaveable, not remember: turning the phone while typing an
    // operating cost used to lose what had been typed. The trip and fuel
    // forms already did this; this dialog did not.
    var label by rememberSaveable { mutableStateOf(existing?.label ?: "") }
    var basis by rememberSaveable { mutableStateOf(existing?.basis ?: CostBasis.PER_MILE) }
    var amount by rememberSaveable {
        mutableStateOf(
            when (existing?.basis) {
                CostBasis.PER_MILE -> existing.perMile?.toBigDecimal(4)?.toPlainString()
                CostBasis.PER_HOUR -> existing.perHour?.toBigDecimal(2)?.toPlainString()
                CostBasis.PER_TRIP -> existing.perTrip?.toPlainString()
                CostBasis.FIXED_PER_PERIOD -> existing.fixedAmount?.toPlainString()
                null -> ""
            } ?: ""
        )
    }
    // Whether the driver has been in each required field yet. A dialog that
    // opens already outlined in red is scolding somebody for opening it.
    var labelTouched by rememberSaveable { mutableStateOf(existing != null) }
    var amountTouched by rememberSaveable { mutableStateOf(existing != null) }
    var period by rememberSaveable { mutableStateOf(existing?.period ?: CostPeriod.MONTH) }
    var allocation by rememberSaveable {
        mutableStateOf(existing?.allocation ?: FixedCostAllocation.BY_MILES)
    }

    val labelProblem = when {
        label.isBlank() -> if (labelTouched) "Give it a name you will recognise" else null
        else -> null
    }
    val amountProblem = when {
        amount.isBlank() -> if (amountTouched) "Needed" else null
        Money.parseOrNull(amount) == null -> "That is not a number"
        Money.parseOrNull(amount)?.isNegative == true -> "Cannot be less than nothing"
        else -> null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) Strings.ADD_COST else Strings.EDIT) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PlainField(
                    label = "Name",
                    value = label,
                    onValueChange = { label = it; labelTouched = true },
                    problem = labelProblem,
                )
                Text("How it is charged", style = MaterialTheme.typography.labelLarge)
                CostBasis.entries.forEach { option ->
                    FilterChip(
                        selected = basis == option,
                        onClick = { basis = option },
                        label = { Text(basisLabel(option)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                DecimalField(
                    label = amountLabelFor(basis),
                    value = amount,
                    onValueChange = { amount = it; amountTouched = true },
                    problem = amountProblem,
                )
                if (basis == CostBasis.FIXED_PER_PERIOD) {
                    PickerField(
                        label = "Period",
                        selected = period,
                        options = CostPeriod.entries.toList(),
                        optionLabel = { it.name.lowercase() },
                        onSelect = { period = it },
                    )
                    PickerField(
                        label = "Shared out by",
                        selected = allocation,
                        options = FixedCostAllocation.entries.toList(),
                        optionLabel = { allocationLabel(it) },
                        onSelect = { allocation = it },
                    )
                    Text(
                        text = Strings.COST_STANDING_HELP,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = label.isNotBlank() && amount.isNotBlank() &&
                    labelProblem == null && amountProblem == null,
                onClick = {
                    val value = Money.parseOrNull(amount) ?: return@TextButton
                    val id = existing?.id ?: Ids.newId()
                    val rule = when (basis) {
                        CostBasis.PER_MILE -> CostRule.perMile(
                            id, label,
                            MoneyPerMile.fromBigDecimal(value.toBigDecimal()),
                        )
                        CostBasis.PER_HOUR -> CostRule.perHour(
                            id, label,
                            MoneyPerHour.fromBigDecimal(value.toBigDecimal()),
                        )
                        CostBasis.PER_TRIP -> CostRule.perTrip(id, label, value)
                        CostBasis.FIXED_PER_PERIOD -> CostRule.standing(
                            id, label, value, period, allocation,
                        )
                    }
                    onSave(rule)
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

/**
 * The cost in one line, for the deletion warning.
 *
 * Named in full -- what it charges, how much, and for a standing charge how it
 * is spread -- because two rules can easily carry similar labels and the
 * driver is about to remove one of them permanently.
 */
private fun describeForDeletion(rule: CostRule): String = when (rule.basis) {
    CostBasis.FIXED_PER_PERIOD ->
        "${amountLabel(rule)} for the whole " +
            (rule.period?.name?.lowercase() ?: "period") +
            ", shared out by " + allocationLabel(rule.allocation)
    CostBasis.PER_MILE -> "${amountLabel(rule)}, charged on every mile"
    CostBasis.PER_HOUR -> "${amountLabel(rule)}, charged on every hour"
    CostBasis.PER_TRIP -> "${amountLabel(rule)}, charged on every trip"
}

private fun basisLabel(basis: CostBasis): String = when (basis) {
    CostBasis.PER_MILE -> Strings.COST_PER_MILE
    CostBasis.PER_HOUR -> Strings.COST_PER_HOUR
    CostBasis.PER_TRIP -> Strings.COST_PER_TRIP
    CostBasis.FIXED_PER_PERIOD -> Strings.COST_STANDING
}

private fun amountLabelFor(basis: CostBasis): String = when (basis) {
    CostBasis.PER_MILE -> "Dollars for every mile"
    CostBasis.PER_HOUR -> "Dollars for every hour"
    CostBasis.PER_TRIP -> "Dollars for every trip"
    CostBasis.FIXED_PER_PERIOD -> "Dollars for the whole period"
}

private fun amountLabel(rule: CostRule): String = when (rule.basis) {
    CostBasis.PER_MILE -> Format.perMile(rule.perMile)
    CostBasis.PER_HOUR -> Format.perHour(rule.perHour)
    CostBasis.PER_TRIP -> Format.money(rule.perTrip)
    CostBasis.FIXED_PER_PERIOD -> Format.money(rule.fixedAmount)
}

private fun allocationLabel(allocation: FixedCostAllocation): String = when (allocation) {
    FixedCostAllocation.BY_MILES -> "miles driven"
    FixedCostAllocation.BY_TIME -> "time taken"
    FixedCostAllocation.BY_TRIP_COUNT -> "number of trips"
}
