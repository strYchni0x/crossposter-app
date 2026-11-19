package org.willnat.crossposter.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.willnat.crossposter.core.PostResult

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComposeScreen(state: AppState, onManageAccounts: () -> Unit) {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = state.text,
            onValueChange = { state.text = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
            placeholder = { Text("Was gibt's Neues?") },
            enabled = !state.posting,
        )

        if (state.accounts.isEmpty()) {
            Text("Noch keine Konten eingerichtet.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onManageAccounts) { Text("Konto hinzufügen") }
        } else {
            Text("Posten an", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.accounts.forEach { account ->
                    val check = state.checks[account.id]
                    val over = check != null && !check.ok
                    FilterChip(
                        selected = account.id in state.selected,
                        onClick = { state.toggle(account.id) },
                        enabled = !state.posting,
                        label = {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                Text(account.displayName, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = account.network.label + (check?.let { " · ${it.count}/${it.limit}" } ?: ""),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontWeight = if (over) FontWeight.Bold else null,
                                )
                            }
                        },
                    )
                }
            }
            val tooLong = state.accounts.filter { it.id in state.selected && state.checks[it.id]?.ok == false }
            if (tooLong.isNotEmpty()) {
                Text(
                    "Zu lang für " + tooLong.joinToString { a ->
                        val c = state.checks.getValue(a.id)
                        "${a.network.label} (${-c.remaining} Zeichen zu viel)"
                    } + ". Kürzen oder Konto abwählen.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = state.language,
                onValueChange = { state.language = it.take(8) },
                label = { Text("Sprache") },
                singleLine = true,
                modifier = Modifier.width(110.dp),
            )
            Spacer(Modifier.weight(1f))
            if (state.posting) CircularProgressIndicator(Modifier.size(28.dp).padding(end = 12.dp))
            Button(onClick = { scope.launch { state.post() } }, enabled = state.canPost) {
                Text(if (state.selected.size > 1) "An ${state.selected.size} Konten posten" else "Posten")
            }
        }

        state.results.forEach { r ->
            val ok = r is PostResult.Success
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (ok) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.errorContainer,
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text((if (ok) "✓ " else "✗ ") + r.account.displayName, fontWeight = FontWeight.Bold)
                    when (r) {
                        is PostResult.Success -> TextButton(onClick = { uri.openUri(r.url) }) {
                            Text(r.url, textDecoration = TextDecoration.Underline, style = MaterialTheme.typography.bodySmall)
                        }
                        is PostResult.Failure -> SelectionContainer { Text(r.message, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }
    }
}
