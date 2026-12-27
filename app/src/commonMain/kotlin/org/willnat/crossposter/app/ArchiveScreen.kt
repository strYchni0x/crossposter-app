package org.willnat.crossposter.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.willnat.crossposter.core.storage.AppSettings
import org.willnat.crossposter.core.storage.ArchivedPost
import org.willnat.crossposter.core.text.formatDateTime

/** Zuletzt gepostete Beitraege; [onEdit] wechselt nach dem Uebernehmen zum Verfassen. */
@Composable
fun ArchiveScreen(state: AppState, scope: CoroutineScope, onEdit: () -> Unit) {
    var toReuse by remember { mutableStateOf<ArchivedPost?>(null) }
    var toDelete by remember { mutableStateOf<ArchivedPost?>(null) }

    fun reuse(post: ArchivedPost) {
        scope.launch { if (state.reuse(post)) onEdit() }
    }

    if (state.archive.isEmpty()) {
        Text(
            if (state.settings.archiveSize == 0) "Das Archiv ist in den Optionen abgeschaltet."
            else "Noch keine Beiträge. Was du ab jetzt postest, erscheint hier.",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        items(state.archive, key = { it.id }) { post ->
            ArchiveCard(
                post,
                enabled = !state.posting && !state.preparingImages,
                onReuse = { if (state.hasDraft) toReuse = post else reuse(post) },
                onDelete = { toDelete = post },
            )
        }
    }

    toReuse?.let { post ->
        ConfirmDialog(
            title = "Entwurf ersetzen?",
            text = "Unter „Verfassen“ steht noch ein Entwurf. Er wird durch den Beitrag aus dem Archiv ersetzt.",
            confirm = "Ersetzen",
            onConfirm = { reuse(post) },
            onDismiss = { toReuse = null },
        )
    }
    toDelete?.let { post ->
        ConfirmDialog(
            title = "Aus dem Archiv löschen?",
            text = "Der Beitrag wird nur aus dem Archiv auf diesem Gerät gelöscht. Bei Bluesky und Mastodon bleibt er stehen.",
            confirm = "Löschen",
            onConfirm = { scope.launch { state.deleteArchived(post) } },
            onDismiss = { toDelete = null },
        )
    }
}

@Composable
private fun ArchiveCard(post: ArchivedPost, enabled: Boolean, onReuse: () -> Unit, onDelete: () -> Unit) {
    val uri = LocalUriHandler.current
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 4.dp)) {
            val imageInfo = when (post.images.size) {
                0 -> ""
                1 -> " · 1 Bild"
                else -> " · ${post.images.size} Bilder"
            }
            Text(
                formatDateTime(post.createdAt) + imageInfo,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (post.text.isNotEmpty()) {
                Text(
                    post.text,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 5,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(vertical = 4.dp),
                )
            }
            post.results.forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        (if (r.error == null) "✓ " else "✗ ") + "${r.displayName} (${r.network.label})" +
                            (if (r.parts > 1) " · Thread, ${r.parts} Beiträge" else ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (r.error == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    r.url?.let { url -> TextButton(onClick = { uri.openUri(url) }) { Text("Öffnen") } }
                }
                r.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
            Row {
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDelete, enabled = enabled) { Text("Löschen") }
                TextButton(onClick = onReuse, enabled = enabled) { Text("Neu bearbeiten") }
            }
        }
    }
}

@Composable
fun OptionsScreen(state: AppState, scope: CoroutineScope) {
    val stored = state.settings.archiveSize
    var input by remember(stored) { mutableStateOf(stored.toString()) }
    var confirmSize by remember { mutableStateOf<Int?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    val size = input.toIntOrNull()?.takeIf { it in 0..AppSettings.MAX_ARCHIVE_SIZE }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Threads", style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Zu lange Texte als Thread posten", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Passt ein Text bei einem Konto nicht in einen Beitrag, wird er an Absätzen, Satzenden oder " +
                        "Leerzeichen geteilt und als Kette von Antworten gepostet. Jeder Teil endet mit „1/3“, „2/3“ … " +
                        "Bilder hängen am ersten Teil.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(
                checked = state.settings.splitThreads,
                onCheckedChange = { on -> scope.launch { state.setSplitThreads(on) } },
                enabled = !state.posting,
            )
        }
        Text("Archiv", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        Text(
            "So viele Beiträge werden samt Bildern auf diesem Gerät gespeichert. Kommt ein neuer dazu, fällt der älteste weg. 0 schaltet das Archiv ab.",
            style = MaterialTheme.typography.bodySmall,
        )
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { v -> input = v.filter { it in '0'..'9' }.take(4) },
                label = { Text("Anzahl") },
                singleLine = true,
                isError = size == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.width(120.dp),
            )
            // Erst auf Knopfdruck: beim Tippen von "50" stuende sonst kurz 5 da und wuerde Beitraege loeschen.
            Button(
                enabled = size != null && size != stored && !state.posting,
                onClick = {
                    if (size != null) {
                        if (size < state.archive.size) confirmSize = size else scope.launch { state.setArchiveSize(size) }
                    }
                },
            ) { Text("Speichern") }
        }
        Text(
            if (size == null) "Bitte eine Zahl von 0 bis ${AppSettings.MAX_ARCHIVE_SIZE} eingeben." else "Zurzeit gespeichert: ${state.archive.size}",
            style = MaterialTheme.typography.bodySmall,
            color = if (size == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { confirmClear = true }, enabled = state.archive.isNotEmpty() && !state.posting) { Text("Archiv leeren") }
        AboutSection()
    }

    confirmSize?.let { n ->
        val lost = state.archive.size - n
        ConfirmDialog(
            title = "Archiv verkleinern?",
            text = (if (lost == 1) "Der älteste Beitrag wird" else "Die $lost ältesten Beiträge werden") +
                " aus dem Archiv gelöscht. Bei Bluesky und Mastodon bleibt alles stehen.",
            confirm = "Verkleinern",
            onConfirm = { scope.launch { state.setArchiveSize(n) } },
            onDismiss = { confirmSize = null },
        )
    }
    if (confirmClear) {
        ConfirmDialog(
            title = "Archiv leeren?",
            text = "Alle gespeicherten Beiträge werden von diesem Gerät gelöscht. Bei Bluesky und Mastodon bleibt alles stehen.",
            confirm = "Leeren",
            onConfirm = { scope.launch { state.clearArchive() } },
            onDismiss = { confirmClear = false },
        )
    }
}

@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onConfirm(); onDismiss() }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
