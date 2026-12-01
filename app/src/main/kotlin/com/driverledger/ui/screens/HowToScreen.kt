package com.driverledger.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.driverledger.ui.HowToGuide
import com.driverledger.ui.SectionCard
import com.driverledger.ui.Strings

/**
 * What to do, in the order you do it.
 *
 * Every field in this app already explains itself, and that turned out not to
 * be the same thing as telling somebody what to do first. A driver opening
 * this for the first time has an empty dashboard, eleven platforms they may
 * not work, placeholder running costs that are not theirs, and no way of
 * knowing that four of the screens only ever need visiting once.
 *
 * So this is a walk-through rather than a reference: twelve steps in the
 * order they actually happen, each one short enough to read at a kerb. It
 * promises nothing the app does not do, and step four says plainly that the
 * mileage measuring has to be checked against a real odometer before it is
 * trusted, because it once read forty per cent over.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HowToScreen(onBack: () -> Unit) {
    Column {
        TopAppBar(
            title = { Text(Strings.HOWTO_TITLE) },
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
                Text(
                    text = Strings.HOWTO_INTRO,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            HowToGuide.sections.forEach { (heading, steps) ->
                item {
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                steps.forEach { (title, body) ->
                    item {
                        SectionCard(title = title) {
                            Text(
                                text = body,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                    }
                }
            }

            item {
                SectionCard(title = Strings.HOWTO_WONT_HEADING) {
                    Text(
                        text = Strings.HOWTO_WONT_BODY,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }
    }
}
