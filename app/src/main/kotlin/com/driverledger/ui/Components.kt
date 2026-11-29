package com.driverledger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * The pieces every screen is built from.
 *
 * Accessibility decisions live here rather than being repeated:
 *
 *  - section titles are marked as headings, so a screen reader can jump
 *    between them instead of reading everything;
 *  - every icon-only control has a spoken label;
 *  - nothing is distinguished by colour alone — a loss carries a minus sign,
 *    a warning carries an icon and words;
 *  - text sizes come from the type scale, so the phone's font-size setting is
 *    honoured and nothing is pinned in pixels.
 */

/** A titled box. Every group of information on a screen is one of these. */
@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    help: String? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
        ),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier
                        .weight(1f)
                        .semantics { heading() },
                )
                if (help != null) {
                    HelpButton(title = title, body = help)
                }
            }
            Spacer(Modifier.height(12.dp))
            content()
        }
    }
}

/**
 * The "What's this?" button.
 *
 * Any control or figure whose meaning is not obvious carries one. The app
 * explains itself where the question is asked, rather than in a help page
 * nobody opens.
 */
@Composable
fun HelpButton(title: String, body: String) {
    var open by remember { mutableStateOf(false) }
    IconButton(
        onClick = { open = true },
        modifier = Modifier.size(48.dp),
    ) {
        Icon(
            imageVector = Icons.Filled.Info,
            contentDescription = Strings.WHATS_THIS + ": " + title,
        )
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title) },
            text = { Text(body, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text(Strings.CLOSE) }
            },
        )
    }
}

/**
 * One big number with its label. The dashboard is made of these.
 *
 * [signedValue] decides the colour, and the text itself always carries the
 * sign, so the meaning survives for anyone who cannot tell the two colours
 * apart.
 */
@Composable
fun FigureTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    signedValue: Long? = null,
    help: String? = null,
    emphasise: Boolean = false,
) {
    val colour = when {
        signedValue == null -> MaterialTheme.colorScheme.onSurface
        signedValue < 0L -> lossColor
        signedValue > 0L -> profitColor
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(modifier = modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (help != null) HelpButton(title = label, body = help)
        }
        Text(
            text = value,
            style = if (emphasise) {
                MaterialTheme.typography.displaySmall
            } else {
                MaterialTheme.typography.headlineSmall
            },
            fontWeight = if (emphasise) FontWeight.SemiBold else FontWeight.Normal,
            color = colour,
        )
    }
}

/** A label on the left, a value on the right. Used in every detail list. */
@Composable
fun KeyValueRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    emphasise: Boolean = false,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = if (emphasise) FontWeight.SemiBold else FontWeight.Normal,
            color = valueColor ?: MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

/** Something the app could not work out, shown in words with an icon. */
@Composable
fun WarningBanner(messages: List<String>, modifier: Modifier = Modifier) {
    if (messages.isEmpty()) return
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Row(modifier = Modifier.padding(12.dp)) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Warning",
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
            )
            Spacer(Modifier.width(12.dp))
            Column {
                messages.forEach { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

/** What a screen shows before there is anything on it. */
@Composable
fun EmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        action?.invoke()
    }
}

/**
 * A confirmation that names what will happen.
 *
 * Both buttons say what they do — "Delete", "Keep editing" — rather than
 * "OK" and "Cancel", so the choice can be made without reading the body
 * text twice.
 */
@Composable
fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    dismissLabel: String,
    destructive: Boolean = false,
    /**
     * Further paragraphs, shown under [body].
     *
     * For a change that cannot be undone, saying "are you sure?" is not
     * enough: the driver has to be told what will actually happen to their
     * figures. Those explanations do not fit on one line, so they go here and
     * the whole body scrolls.
     */
    details: List<String> = emptyList(),
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            // Scrollable. A warning the driver cannot read to the end on a
            // phone-sized screen is not a warning.
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(body)
                details.forEach { detail ->
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    color = if (destructive) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissLabel) }
        },
    )
}

/**
 * A text field for a number.
 *
 * The decimal keypad is asked for, but the value is still validated when it is
 * read, because a hardware keyboard, a paste or a different keyboard app can
 * all put anything at all in here. [problem] shows underneath when the field
 * cannot be read, naming what is wrong.
 */
@Composable
fun DecimalField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    problem: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        // The unit belongs in the label, not in a prefix or suffix slot:
        // those slots are marked experimental in some Material 3 releases,
        // and a label a screen reader announces in full is clearer anyway.
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        isError = problem != null,
        supportingText = when {
            problem != null -> ({ Text(problem, color = MaterialTheme.colorScheme.error) })
            supporting != null -> ({ Text(supporting) })
            else -> null
        },
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
        ),
    )
}

/**
 * A field for a count: a whole number of things, never a fraction.
 *
 * A separate component from [DecimalField] because the keypad it asks for has
 * no decimal point on it, and because "3.5 items" is not a thing that can be
 * true. Validation still runs on what arrives, since a hardware keyboard or a
 * paste can put anything here.
 */
@Composable
fun WholeNumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    problem: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        isError = problem != null,
        supportingText = when {
            problem != null -> ({ Text(problem, color = MaterialTheme.colorScheme.error) })
            supporting != null -> ({ Text(supporting) })
            else -> null
        },
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            keyboardType = KeyboardType.Number,
        ),
    )
}

/**
 * A field with its long explanation behind a button rather than under it.
 *
 * Supporting text is for one short line. An explanation that needs
 * paragraphs belongs behind the "What's this?" button, where someone who
 * wants it can get it and everyone else can reach the rest of the form.
 *
 * This exists because the vehicle dialog was shipped with four paragraphs of
 * prose as supporting text under two of its fields, which pushed its switches
 * off the bottom of a phone screen.
 */
@Composable
fun ExplainedField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    helpTitle: String,
    helpBody: String,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    problem: String? = null,
    decimal: Boolean = true,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        if (decimal) {
            DecimalField(
                label = label,
                value = value,
                onValueChange = onValueChange,
                supporting = supporting,
                problem = problem,
                modifier = Modifier.weight(1f),
            )
        } else {
            PlainField(
                label = label,
                value = value,
                onValueChange = onValueChange,
                supporting = supporting,
                problem = problem,
                modifier = Modifier.weight(1f),
            )
        }
        HelpButton(title = helpTitle, body = helpBody)
    }
}

/** A plain text field, for names and notes. */
@Composable
fun PlainField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    supporting: String? = null,
    problem: String? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        minLines = minLines,
        isError = problem != null,
        supportingText = when {
            problem != null -> ({ Text(problem, color = MaterialTheme.colorScheme.error) })
            supporting != null -> ({ Text(supporting) })
            else -> null
        },
    )
}

/**
 * A field that opens a list to choose from.
 *
 * A dialog rather than a dropdown: it needs no experimental API, it reads
 * correctly to a screen reader, and on a phone held in one hand a full-width
 * list of large targets is easier to hit than a menu anchored to a text field.
 */
@Composable
fun <T> PickerField(
    label: String,
    selected: T?,
    options: List<T>,
    optionLabel: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    problem: String? = null,
    emptyMessage: String = "Nothing to choose from yet.",
) {
    var open by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selected?.let(optionLabel) ?: "",
            onValueChange = {},
            readOnly = true,
            enabled = false,
            label = { Text(label) },
            isError = problem != null,
            supportingText = problem?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
            modifier = Modifier.fillMaxWidth(),
        )
        TextButton(
            onClick = { open = true },
            modifier = Modifier.height(48.dp),
        ) {
            Text(if (selected == null) "Choose $label" else "Change $label")
        }
    }

    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(label) },
            text = {
                if (options.isEmpty()) {
                    Text(emptyMessage)
                } else {
                    Column {
                        options.forEach { option ->
                            TextButton(
                                onClick = {
                                    onSelect(option)
                                    open = false
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Text(
                                    text = optionLabel(option),
                                    modifier = Modifier.fillMaxWidth(),
                                    textAlign = TextAlign.Start,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text(Strings.CANCEL) }
            },
        )
    }
}
