package com.driverledger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.driverledger.core.calc.Ledger
import com.driverledger.core.store.LoadOutcome
import com.driverledger.data.LedgerRepository

/**
 * Subscribes to the calculated ledger once per screen.
 *
 * The flow is remembered rather than rebuilt on every recomposition, which is
 * the difference between one database subscription and a new one every frame.
 */
@Composable
fun rememberLedgerState(
    repository: LedgerRepository,
    reloadKey: Int = 0,
): State<LoadOutcome?> {
    val flow = remember(repository, reloadKey) { repository.observeLedger() }
    return flow.collectAsState(initial = null)
}

/**
 * Renders a screen's body once the ledger is there, and a readable failure
 * with a retry when it is not.
 *
 * A failure is never drawn as an empty dashboard. "Nothing earned" and "could
 * not be read" look identical to a worried driver, and only one of them is
 * worth getting out of the car for.
 */
@Composable
fun LedgerContent(
    repository: LedgerRepository,
    modifier: Modifier = Modifier,
    content: @Composable (Ledger) -> Unit,
) {
    var reloadKey by remember { mutableIntStateOf(0) }
    val outcome by rememberLedgerState(repository, reloadKey)

    when (val current = outcome) {
        null -> Column(
            modifier = modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            CircularProgressIndicator()
        }

        is LoadOutcome.Failed -> Column(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = Strings.COULD_NOT_READ,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center,
            )
            Text(
                text = current.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(onClick = { reloadKey++ }) { Text(Strings.TRY_AGAIN) }
        }

        // The modifier has to reach the content, and for a long time it did
        // not: every caller that passed a Scaffold's own padding here had it
        // silently thrown away the moment the data loaded, so the list drew
        // underneath the top bar and the first card lost its heading. The two
        // branches above used it, which is what made it so easy to miss.
        is LoadOutcome.Loaded -> Box(modifier = modifier.fillMaxSize()) {
            content(current.ledger)
        }
    }
}
