package com.driverledger.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.driverledger.core.model.FuelPurchase
import com.driverledger.core.model.Ids
import com.driverledger.core.model.Vehicle
import com.driverledger.core.money.Gallons
import com.driverledger.core.money.Miles
import com.driverledger.core.money.Money
import com.driverledger.core.money.MoneyPerGallon
import com.driverledger.core.validation.PaymentLabel
import com.driverledger.data.LedgerRepository
import com.driverledger.ui.ConfirmDialog
import com.driverledger.ui.DecimalField
import com.driverledger.ui.EmptyState
import com.driverledger.ui.Format
import com.driverledger.ui.KeyValueRow
import com.driverledger.ui.LedgerContent
import com.driverledger.ui.PickerField
import com.driverledger.ui.PlainField
import com.driverledger.ui.SectionCard
import com.driverledger.ui.Strings
import com.driverledger.ui.WarningBanner
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId

/**
 * The receipts, and what they taught the app about the car.
 *
 * Each fill-up shows the measured economy for the stretch of driving it
 * closed off, so the driver can see the number being measured rather than
 * assumed — and can see when it is not measurable yet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FuelListScreen(
    repository: LedgerRepository,
    snackbarHostState: SnackbarHostState,
    onAddFuel: () -> Unit,
    onEditFuel: (String) -> Unit,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(Strings.FUEL_TITLE) }) },
        floatingActionButton = {
            FloatingActionButton(onClick = onAddFuel) {
                Icon(Icons.Filled.Add, contentDescription = Strings.ADD_FUEL)
            }
        },
    ) { padding ->
        LedgerContent(repository = repository, modifier = Modifier.padding(padding)) { ledger ->
            val intervalsByEnd = remember(ledger) {
                ledger.fuelModels.values.flatMap { it.intervals }.associateBy { it.toPurchaseId }
            }
            val purchases = ledger.fuelPurchases.sortedByDescending { it.purchasedAt }

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    ledger.vehicles.forEach { vehicle ->
                        val model = ledger.fuelModels[vehicle.id]
                        SectionCard(
                            title = vehicle.label,
                            help = "Fuel economy is measured between two full tanks. " +
                                "Until there are two, the app uses the figure you entered " +
                                "and says so on every trip.",
                        ) {
                            KeyValueRow(
                                label = Strings.ROLLING_MPG,
                                value = Format.mpg(model?.rollingEfficiency),
                                emphasise = true,
                            )
                            KeyValueRow(
                                label = "Measured stretches",
                                value = (model?.intervals?.size ?: 0).toString(),
                            )
                            if ((model?.intervals?.size ?: 0) == 0) {
                                Text(
                                    text = Strings.FUEL_NEEDS_TWO,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                if (purchases.isEmpty()) {
                    item {
                        EmptyState(
                            title = "No fuel recorded yet",
                            body = "Add a receipt with the odometer reading and the app can " +
                                "start working out what fuel really costs you a mile.",
                        )
                    }
                } else {
                    // Why a receipt measured nothing. The app has always
                    // worked this out and, until now, showed it to nobody: a
                    // driver with three fill-ups and no mpg had no way at all
                    // to find out that two of them were part fills.
                    val whyNoMileage = ledger.fuelModels.values
                        .flatMap { it.skipped }
                        .associate { it.purchaseId to it.message }

                    items(purchases, key = { it.id }) { purchase ->
                        val interval = intervalsByEnd[purchase.id]
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onEditFuel(purchase.id) },
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = Format.money(purchase.total),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = Format.mpg(interval?.efficiency),
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = Format.dayAndTime(purchase.purchasedAt, ledger.zone),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                KeyValueRow(
                                    Strings.FIELD_PRICE_PER_UNIT,
                                    Format.perGallon(purchase.pricePerUnit),
                                )
                                KeyValueRow(
                                    Strings.FIELD_VOLUME,
                                    purchase.volume.toBigDecimal().stripTrailingZeros()
                                        .toPlainString() + " gal",
                                )
                                KeyValueRow(
                                    Strings.FIELD_ODOMETER,
                                    Format.milesPlain(purchase.odometer),
                                )
                                if (interval != null) {
                                    KeyValueRow(
                                        label = "Since the last full tank",
                                        value = Format.miles(interval.distance),
                                    )
                                    KeyValueRow(
                                        label = "Fuel cost a mile",
                                        value = Format.perMile(interval.costPerMile),
                                    )
                                } else {
                                    whyNoMileage[purchase.id]?.let { why ->
                                        Text(
                                            text = why,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                purchase.cleanPaymentLabel?.let {
                                    KeyValueRow(Strings.FIELD_PAYMENT_LABEL, it)
                                }
                                if (!purchase.filledTank) {
                                    Text(
                                        text = "Part fill — not used for measuring economy",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * The form for one fill-up.
 *
 * Price, quantity and odometer are all required, because without all three the
 * receipt teaches the app nothing. Everything else is optional. The payment
 * label is checked as it is typed and refuses a full card number outright.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FuelEditScreen(
    repository: LedgerRepository,
    purchaseId: String?,
    snackbarHostState: SnackbarHostState,
    onDone: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val zone = remember { ZoneId.systemDefault() }

    var vehicles by remember { mutableStateOf<List<Vehicle>>(emptyList()) }
    var existing by remember { mutableStateOf<FuelPurchase?>(null) }
    var loaded by remember { mutableStateOf(false) }

    var vehicleId by rememberSaveable { mutableStateOf<String?>(null) }
    var purchasedAtText by rememberSaveable { mutableStateOf("") }
    var price by rememberSaveable { mutableStateOf("") }
    var volume by rememberSaveable { mutableStateOf("") }
    var odometer by rememberSaveable { mutableStateOf("") }
    var receiptTotal by rememberSaveable { mutableStateOf("") }
    var paymentLabel by rememberSaveable { mutableStateOf("") }
    var filledTank by rememberSaveable { mutableStateOf(true) }
    // Which of the required fields the driver has actually typed in.
    //
    // A form you have just opened must not look like one you have already
    // failed. A blank required field says nothing until you have been in it;
    // a field with something unreadable in it complains at once, because then
    // there really is something wrong with what is there.
    var priceTouched by rememberSaveable { mutableStateOf(false) }
    var volumeTouched by rememberSaveable { mutableStateOf(false) }
    var odometerTouched by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf("") }
    var dirty by rememberSaveable { mutableStateOf(false) }

    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    LaunchedEffect(purchaseId) {
        vehicles = repository.vehicles().filter { it.active }
        val defaults = repository.entryDefaults()

        if (purchaseId != null) {
            repository.fuelPurchase(purchaseId)?.let { purchase ->
                existing = purchase
                vehicleId = purchase.vehicleId
                purchasedAtText = Format.dateField(purchase.purchasedAt, zone)
                price = purchase.pricePerUnit.toBigDecimal(3).toPlainString()
                volume = purchase.volume.toBigDecimal().stripTrailingZeros().toPlainString()
                odometer = purchase.odometer.toBigDecimal().stripTrailingZeros().toPlainString()
                receiptTotal = purchase.recordedTotal?.toPlainString() ?: ""
                paymentLabel = purchase.cleanPaymentLabel ?: ""
                filledTank = purchase.filledTank
                notes = purchase.notes ?: ""
            }
        } else {
            // Reuse: same car, same card, and the price and odometer from last
            // time as a starting point the driver corrects. These are typed
            // over every time, which is why pre-filling them saves real effort
            // without risking a wrong figure being left in place unnoticed.
            vehicleId = defaults.vehicleId ?: vehicles.firstOrNull { it.isDefault }?.id
            purchasedAtText = Format.dateField(Instant.now(), zone)
            paymentLabel = defaults.fuelPaymentLabel ?: ""
            price = defaults.lastFuelPrice?.toBigDecimal(3)?.toPlainString() ?: ""
            odometer = defaults.lastOdometer?.toBigDecimal()?.stripTrailingZeros()
                ?.toPlainString() ?: ""
        }
        loaded = true
    }

    val priceProblem = when {
        price.isBlank() -> if (priceTouched) "Needed. What did the pump say?" else null
        MoneyPerGallon.parseOrNull(price) == null -> "That is not a price"
        MoneyPerGallon.parseOrNull(price)?.isPositive != true -> "Must be more than nothing"
        else -> null
    }
    val volumeProblem = when {
        volume.isBlank() -> if (volumeTouched) "Needed. How much went in?" else null
        Gallons.parseOrNull(volume) == null -> "That is not a quantity"
        Gallons.parseOrNull(volume)?.isPositive != true -> "Must be more than nothing"
        else -> null
    }
    val odometerProblem = when {
        odometer.isBlank() ->
            if (odometerTouched) "Needed. This is what makes fuel economy measurable." else null
        Miles.parseOrNull(odometer) == null -> "That is not a number of miles"
        Miles.parseOrNull(odometer)?.isNegative == true -> "Cannot be less than nothing"
        else -> null
    }

    // What is still missing, named in plain words. A greyed-out Save with no
    // explanation is its own small cruelty: the driver can see they cannot
    // save and cannot see why.
    val stillNeeded = buildList {
        if (vehicleId == null) add("which vehicle")
        if (purchasedAtText.isBlank()) add("when")
        if (price.isBlank()) add("the price on the pump")
        if (volume.isBlank()) add("how much went in")
        if (odometer.isBlank()) add("the odometer reading")
    }
    val totalProblem = receiptTotal.problemAsMoney()
    val labelProblem = (PaymentLabel.check(paymentLabel) as? PaymentLabel.Result.Rejected)?.message
    val purchasedAtProblem = when {
        purchasedAtText.isBlank() -> "Needed"
        Format.parseDateField(purchasedAtText, zone) == null -> "Use the shape 2026-11-27 18:40"
        else -> null
    }
    val vehicleProblem = if (vehicleId == null) "Choose which vehicle" else null

    // More fuel than the tank holds is almost certainly a typo -- but only
    // almost. A pump rounds, a tank's real capacity differs from the book
    // figure, and somebody may genuinely have filled a can as well. So this
    // warns loudly and does not block: refusing to save a figure the driver
    // insists on would be the app telling them they are wrong about their own
    // car.
    val overTankMessage: String? = run {
        val car = vehicles.firstOrNull { it.id == vehicleId } ?: return@run null
        val tank = car.tankSize ?: return@run null
        val entered = Gallons.parseOrNull(volume) ?: return@run null
        if (entered <= tank) return@run null
        Strings.FUEL_OVER_TANK_WARNING + " You have " + car.label +
            " down as holding " + Format.volume(tank, car.fuelUnit) + "."
    }

    val canSave = loaded && stillNeeded.isEmpty() && listOf(
        priceProblem, volumeProblem, odometerProblem, totalProblem,
        labelProblem, purchasedAtProblem, vehicleProblem,
    ).all { it == null }

    BackHandler(enabled = dirty) { confirmDiscard = true }

    Column {
        TopAppBar(
            title = {
                Text(if (purchaseId == null) Strings.NEW_FUEL_TITLE else Strings.EDIT_FUEL_TITLE)
            },
            navigationIcon = {
                IconButton(onClick = { if (dirty) confirmDiscard = true else onDone() }) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = Strings.BACK)
                }
            },
            actions = {
                if (purchaseId != null) {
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
            SectionCard(title = "The receipt") {
                PickerField(
                    label = Strings.FIELD_VEHICLE,
                    selected = vehicles.firstOrNull { it.id == vehicleId },
                    options = vehicles,
                    optionLabel = { it.label },
                    onSelect = { vehicleId = it.id; dirty = true },
                    problem = vehicleProblem,
                )
                PlainField(
                    label = "When",
                    value = purchasedAtText,
                    onValueChange = { purchasedAtText = it; dirty = true },
                    problem = purchasedAtProblem,
                )
                DecimalField(
                    label = Strings.FIELD_PRICE_PER_UNIT + " ($ a gallon)",
                    value = price,
                    onValueChange = { price = it; priceTouched = true; dirty = true },
                    problem = priceProblem,
                    supporting = "Tenths of a cent are kept, so 3.459 stays 3.459",
                )
                DecimalField(
                    label = Strings.FIELD_VOLUME + " (gallons)",
                    value = volume,
                    onValueChange = { volume = it; volumeTouched = true; dirty = true },
                    problem = volumeProblem,
                )
                overTankMessage?.let { WarningBanner(messages = listOf(it)) }
                DecimalField(
                    label = Strings.FIELD_RECEIPT_TOTAL + " ($)",
                    value = receiptTotal,
                    onValueChange = { receiptTotal = it; dirty = true },
                    problem = totalProblem,
                    supporting = Strings.FIELD_RECEIPT_TOTAL_HINT,
                )
            }

            SectionCard(
                title = "The car",
                help = Strings.FILLED_TANK_HELP,
            ) {
                DecimalField(
                    label = Strings.FIELD_ODOMETER + " (miles)",
                    value = odometer,
                    onValueChange = { odometer = it; odometerTouched = true; dirty = true },
                    problem = odometerProblem,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = Strings.FIELD_FILLED_TANK,
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Switch(
                        checked = filledTank,
                        onCheckedChange = { filledTank = it; dirty = true },
                    )
                }
            }

            SectionCard(title = "Anything else") {
                PlainField(
                    label = Strings.FIELD_PAYMENT_LABEL,
                    value = paymentLabel,
                    onValueChange = { paymentLabel = it; dirty = true },
                    problem = labelProblem,
                    supporting = Strings.FIELD_PAYMENT_LABEL_HINT,
                )
                PlainField(
                    label = Strings.FIELD_NOTES,
                    value = notes,
                    onValueChange = { notes = it; dirty = true },
                    singleLine = false,
                    minLines = 2,
                )
            }

            Button(
                onClick = {
                    val vehicle = vehicleId ?: return@Button
                    val purchasedAt = Format.parseDateField(purchasedAtText, zone)
                        ?: return@Button
                    val purchase = FuelPurchase(
                        id = existing?.id ?: Ids.newId(),
                        vehicleId = vehicle,
                        purchasedAt = purchasedAt,
                        pricePerUnit = MoneyPerGallon.parseOrNull(price) ?: return@Button,
                        volume = Gallons.parseOrNull(volume) ?: return@Button,
                        odometer = Miles.parseOrNull(odometer) ?: return@Button,
                        recordedTotal = Money.parseOrNull(receiptTotal),
                        paymentMethodLabel = paymentLabel.takeIf { it.isNotBlank() },
                        filledTank = filledTank,
                        notes = notes.takeIf { it.isNotBlank() },
                        deletedAt = existing?.deletedAt,
                        createdAt = existing?.createdAt ?: purchasedAt,
                    )
                    scope.launch {
                        report(snackbarHostState, repository.saveFuelPurchase(purchase))
                        dirty = false
                        onDone()
                    }
                },
                enabled = canSave,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(Strings.SAVE)
            }
            if (loaded && stillNeeded.isNotEmpty()) {
                Text(
                    text = Strings.STILL_NEEDED + " " + stillNeeded.joinToString(", ") + ".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp, bottom = 32.dp),
                )
            } else {
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = Strings.CONFIRM_DELETE_FUEL_TITLE,
            body = Strings.CONFIRM_DELETE_FUEL_BODY,
            confirmLabel = Strings.DELETE,
            dismissLabel = Strings.CANCEL,
            destructive = true,
            onConfirm = {
                confirmDelete = false
                val id = purchaseId ?: return@ConfirmDialog
                scope.launch {
                    report(snackbarHostState, repository.deleteFuelPurchase(id))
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
