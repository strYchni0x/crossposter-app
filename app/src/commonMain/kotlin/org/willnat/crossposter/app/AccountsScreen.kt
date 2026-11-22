package org.willnat.crossposter.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.willnat.crossposter.core.Account
import org.willnat.crossposter.core.AccountGroup
import org.willnat.crossposter.core.BlueskyAccount
import org.willnat.crossposter.core.mastodon.AppRegistration

private enum class Dialog { NONE, BLUESKY, MASTODON }

@Composable
fun AccountsScreen(state: AppState) {
    val scope = rememberCoroutineScope()
    var dialog by remember { mutableStateOf(Dialog.NONE) }
    var toRemove by remember { mutableStateOf<Account?>(null) }
    // Gruppe im Dialog: null = kein Dialog, id == "" = neue Gruppe.
    var editGroup by remember { mutableStateOf<AccountGroup?>(null) }
    var groupToRemove by remember { mutableStateOf<AccountGroup?>(null) }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { dialog = Dialog.BLUESKY }) { Text("+ Bluesky") }
            Button(onClick = { dialog = Dialog.MASTODON }) { Text("+ Mastodon") }
        }
        if (state.accounts.isEmpty()) {
            Text(
                "Zugangsdaten bleiben auf diesem Gerät im Systemspeicher. Es gibt keinen Server dazwischen.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        state.accounts.forEach { account ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(account.displayName, style = MaterialTheme.typography.titleSmall)
                        Text(account.network.label, style = MaterialTheme.typography.bodySmall)
                    }
                    TextButton(onClick = { toRemove = account }) { Text("Entfernen") }
                }
            }
        }

        if (state.accounts.isNotEmpty()) {
            Text("Gruppen", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
            Text(
                "Gruppen fassen Konten zusammen, z. B. je ein Bluesky- und ein Mastodon-Konto. Im Verfassen-Tab stehen sie oben und wählen alle ihre Konten auf einmal.",
                style = MaterialTheme.typography.bodySmall,
            )
            state.groups.forEach { group ->
                val members = state.accounts.filter { it.id in group.accountIds }
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(group.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                members.joinToString(", ") { it.displayName }.ifEmpty { "keine Konten" },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        TextButton(onClick = { editGroup = group }) { Text("Bearbeiten") }
                        TextButton(onClick = { groupToRemove = group }) { Text("Löschen") }
                    }
                }
            }
            OutlinedButton(onClick = { editGroup = AccountGroup("", "", emptyList()) }) { Text("+ Gruppe") }
        }
    }

    editGroup?.let { group -> GroupDialog(state, group, onDone = { editGroup = null }) }

    groupToRemove?.let { group ->
        AlertDialog(
            onDismissRequest = { groupToRemove = null },
            title = { Text("Gruppe löschen?") },
            text = { Text("Die Gruppe „${group.name}“ wird gelöscht. Die Konten bleiben erhalten.") },
            confirmButton = {
                TextButton(onClick = { scope.launch { state.removeGroup(group) }; groupToRemove = null }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { groupToRemove = null }) { Text("Abbrechen") } },
        )
    }

    when (dialog) {
        Dialog.BLUESKY -> BlueskyDialog(state, onDone = { dialog = Dialog.NONE })
        Dialog.MASTODON -> MastodonDialog(state, onDone = { dialog = Dialog.NONE })
        Dialog.NONE -> Unit
    }

    toRemove?.let { account ->
        AlertDialog(
            onDismissRequest = { toRemove = null },
            title = { Text("Konto entfernen?") },
            text = { Text("${account.displayName} und der gespeicherte Zugangsschlüssel werden von diesem Gerät gelöscht. Das Konto selbst bleibt bestehen.") },
            confirmButton = {
                TextButton(onClick = { scope.launch { state.remove(account) }; toRemove = null }) { Text("Entfernen") }
            },
            dismissButton = { TextButton(onClick = { toRemove = null }) { Text("Abbrechen") } },
        )
    }
}

/** Fuehrt [block] aus, zeigt Fehler im Dialog an und schliesst bei Erfolg. */
private class DialogAction {
    var busy by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)

    suspend fun run(onSuccess: () -> Unit, block: suspend () -> Unit) {
        busy = true
        error = null
        try {
            block()
            onSuccess()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: e.toString()
        } finally {
            busy = false
        }
    }
}

@Composable
private fun BlueskyDialog(state: AppState, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val action = remember { DialogAction() }
    var handle by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var pds by remember { mutableStateOf(BlueskyAccount.DEFAULT_PDS) }
    var advanced by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!action.busy) onDone() },
        title = { Text("Bluesky-Konto") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(handle, { handle = it }, label = { Text("Handle, z. B. name.bsky.social") }, singleLine = true)
                OutlinedTextField(
                    password, { password = it },
                    label = { Text("App-Passwort") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                TextButton(onClick = { uri.openUri("https://bsky.app/settings/app-passwords") }) { Text("App-Passwort anlegen …") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(advanced, { advanced = it })
                    Text("Eigener PDS-Server", style = MaterialTheme.typography.bodySmall)
                }
                if (advanced) OutlinedTextField(pds, { pds = it }, label = { Text("PDS-Adresse") }, singleLine = true)
                action.error?.let { ErrorText(it) }
            }
        },
        confirmButton = {
            Button(
                enabled = !action.busy && handle.isNotBlank() && password.isNotBlank(),
                onClick = { scope.launch { action.run(onDone) { state.addBluesky(handle, password, pds) } } },
            ) { if (action.busy) CircularProgressIndicator(Modifier.padding(2.dp)) else Text("Anmelden") }
        },
        dismissButton = { TextButton(onClick = onDone, enabled = !action.busy) { Text("Abbrechen") } },
    )
}

@Composable
private fun MastodonDialog(state: AppState, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val uri = LocalUriHandler.current
    val action = remember { DialogAction() }
    var instance by remember { mutableStateOf("") }
    var manualToken by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<Pair<String, AppRegistration>?>(null) }

    AlertDialog(
        onDismissRequest = { if (!action.busy) onDone() },
        title = { Text("Mastodon-Konto") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    instance, { instance = it; pending = null },
                    label = { Text("Instanz, z. B. mastodon.social") },
                    singleLine = true,
                    enabled = pending == null,
                )
                val p = pending
                when {
                    manualToken -> {
                        Text("Token unter Einstellungen → Entwicklung anlegen (Rechte: read:accounts, write:statuses, write:media).", style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(token, { token = it }, label = { Text("Access-Token") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
                    }
                    p != null -> {
                        val url = state.mastodonAuthUrl(p.first, p.second)
                        Text("Im Browser freigeben und den angezeigten Code hier einfügen.", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { uri.openUri(url) }) { Text("Browser erneut öffnen") }
                        SelectionContainer { Text(url, style = MaterialTheme.typography.labelSmall) }
                        OutlinedTextField(code, { code = it }, label = { Text("Code") }, singleLine = true)
                    }
                    else -> Text("Du wirst im Browser angemeldet und gibst Crossposter dort frei.", style = MaterialTheme.typography.bodySmall)
                }
                if (p == null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(manualToken, { manualToken = it })
                        Text("Token selbst eingeben", style = MaterialTheme.typography.bodySmall)
                    }
                }
                action.error?.let { ErrorText(it) }
            }
        },
        confirmButton = {
            val p = pending
            val label = when {
                manualToken -> "Speichern"
                p == null -> "Im Browser freigeben"
                else -> "Fertig"
            }
            val enabled = !action.busy && instance.isNotBlank() && when {
                manualToken -> token.isNotBlank()
                p == null -> true
                else -> code.isNotBlank()
            }
            Button(enabled = enabled, onClick = {
                scope.launch {
                    when {
                        manualToken -> action.run(onDone) { state.addMastodonToken(instance, token) }
                        p == null -> action.run({}) {
                            val started = state.startMastodon(instance)
                            pending = started
                            uri.openUri(state.mastodonAuthUrl(started.first, started.second))
                        }
                        else -> action.run(onDone) { state.finishMastodonWithCode(p.first, p.second, code) }
                    }
                }
            }) { if (action.busy) CircularProgressIndicator(Modifier.padding(2.dp)) else Text(label) }
        },
        dismissButton = { TextButton(onClick = onDone, enabled = !action.busy) { Text("Abbrechen") } },
    )
}

@Composable
private fun GroupDialog(state: AppState, group: AccountGroup, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val action = remember { DialogAction() }
    var name by remember { mutableStateOf(group.name) }
    var members by remember { mutableStateOf(group.accountIds.toSet()) }

    AlertDialog(
        onDismissRequest = { if (!action.busy) onDone() },
        title = { Text(if (group.id.isEmpty()) "Neue Gruppe" else "Gruppe bearbeiten") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Name, z. B. Verein") }, singleLine = true)
                Text("Konten", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                state.accounts.forEach { account ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = account.id in members,
                            onCheckedChange = { on -> members = if (on) members + account.id else members - account.id },
                        )
                        Column {
                            Text(account.displayName, style = MaterialTheme.typography.bodyMedium)
                            Text(account.network.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                action.error?.let { ErrorText(it) }
            }
        },
        confirmButton = {
            Button(
                enabled = !action.busy && name.isNotBlank() && members.isNotEmpty(),
                onClick = {
                    scope.launch {
                        // Reihenfolge wie in der Kontenliste.
                        val ids = state.accounts.map { it.id }.filter { it in members }
                        action.run(onDone) { state.saveGroup(group.id.ifEmpty { null }, name, ids) }
                    }
                },
            ) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDone, enabled = !action.busy) { Text("Abbrechen") } },
    )
}

@Composable
private fun ErrorText(text: String) {
    SelectionContainer { Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
}
