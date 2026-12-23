package org.willnat.crossposter.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.willnat.crossposter.core.PostResult

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ComposeScreen(
    state: AppState,
    scope: CoroutineScope,
    pickImages: (suspend (max: Int) -> List<PickedImage>)?,
    onManageAccounts: () -> Unit,
) {
    val uri = LocalUriHandler.current
    var preview by remember { mutableStateOf(false) }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = state.text,
            onValueChange = { state.text = it },
            modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
            placeholder = { Text("Was gibt's Neues?") },
            enabled = !state.posting,
        )

        state.images.forEachIndexed { index, img -> ImageRow(state, img, index) }

        if (pickImages != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { scope.launch { state.addImages(pickImages(state.imageSlots)) } },
                    enabled = state.imageSlots > 0 && !state.posting && !state.preparingImages,
                ) { Text("+ Bild (${state.images.size}/${ImagePrep.MAX_IMAGES})") }
                if (state.preparingImages) {
                    CircularProgressIndicator(Modifier.size(20.dp))
                    Text("  Bild wird vorbereitet …", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        val missingAlt = state.images.withIndex().filter { it.value.altText.isBlank() }.map { it.index + 1 }
        if (missingAlt.isNotEmpty()) {
            Text(
                (if (missingAlt.size == 1) "Bild ${missingAlt[0]} hat" else "Bilder ${missingAlt.joinToString()} haben") +
                    " noch keinen Alt-Text. Eine kurze Beschreibung hilft Menschen mit Screenreader.",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        if (state.accounts.isEmpty()) {
            Text("Noch keine Konten eingerichtet.", style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onManageAccounts) { Text("Konto hinzufügen") }
        } else {
            if (state.groups.isNotEmpty()) {
                Text("Gruppen", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.groups.forEach { group ->
                        val members = state.accounts.filter { it.id in group.accountIds }
                        val over = members.any { !state.fitsOrThreads(it.id) }
                        FilterChip(
                            selected = state.isGroupSelected(group),
                            onClick = { state.toggleGroup(group) },
                            enabled = !state.posting && members.isNotEmpty(),
                            label = {
                                Column(Modifier.padding(vertical = 4.dp)) {
                                    Text(group.name, style = MaterialTheme.typography.labelLarge)
                                    Text(
                                        text = if (members.isEmpty()) "keine Konten" else members.joinToString(" + ") { it.network.label },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (over) MaterialTheme.colorScheme.error else Color.Unspecified,
                                        fontWeight = if (over) FontWeight.Bold else null,
                                    )
                                }
                            },
                        )
                    }
                }
            }
            Text(if (state.groups.isEmpty()) "Posten an" else "Einzelne Konten", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                state.accounts.forEach { account ->
                    val check = state.checks[account.id]
                    val thread = state.threads[account.id]
                    val over = !state.fitsOrThreads(account.id)
                    FilterChip(
                        selected = account.id in state.selected,
                        onClick = { state.toggle(account.id) },
                        enabled = !state.posting,
                        label = {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                Text(account.displayName, style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = account.network.label + when {
                                        thread != null -> " · Thread, ${thread.size} Beiträge"
                                        check != null -> " · ${check.count}/${check.limit}"
                                        else -> ""
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (over) MaterialTheme.colorScheme.error else Color.Unspecified,
                                    fontWeight = if (over) FontWeight.Bold else null,
                                )
                            }
                        },
                    )
                }
            }
            val threaded = state.accounts.filter { it.id in state.selected && state.threads[it.id] != null }
            if (threaded.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Zu lang für einen Beitrag, wird als Thread gepostet: " +
                            threaded.joinToString { "${it.network.label} ${state.threads.getValue(it.id).size}" } + " Beiträge.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = { preview = true }) { Text("Vorschau") }
                }
            }
            val tooLong = state.accounts.filter { it.id in state.selected && !state.fitsOrThreads(it.id) }
            if (tooLong.isNotEmpty()) {
                Text(
                    "Zu lang für " + tooLong.joinToString { a ->
                        val c = state.checks.getValue(a.id)
                        "${a.network.label} (${-c.remaining} Zeichen zu viel)"
                    } + ". Kürzen, Konto abwählen" +
                        (if (state.settings.splitThreads) "." else " oder unter Optionen Threads einschalten."),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            state.accounts.filter { it.id in state.selected }.forEach { a ->
                state.imageProblems[a.id]?.takeIf { it.isNotEmpty() }?.let { problems ->
                    Text(
                        "${a.displayName}: ${problems.joinToString(" ")}",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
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
                    val parts = (r as? PostResult.Success)?.parts ?: 1
                    Text(
                        (if (ok) "✓ " else "✗ ") + r.account.displayName + (if (parts > 1) " · Thread mit $parts Beiträgen" else ""),
                        fontWeight = FontWeight.Bold,
                    )
                    val link = when (r) {
                        is PostResult.Success -> r.url
                        is PostResult.Failure -> r.url
                    }
                    if (r is PostResult.Failure) SelectionContainer { Text(r.message, style = MaterialTheme.typography.bodySmall) }
                    link?.let {
                        TextButton(onClick = { uri.openUri(it) }) {
                            Text(it, textDecoration = TextDecoration.Underline, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }

    if (preview) ThreadPreview(state, onDismiss = { preview = false })
}

/** Zeigt die Thread-Teile; Konten mit gleicher Aufteilung stehen zusammen. */
@Composable
private fun ThreadPreview(state: AppState, onDismiss: () -> Unit) {
    val byParts = state.accounts.filter { it.id in state.selected }
        .mapNotNull { a -> state.threads[a.id]?.let { a to it } }
        .groupBy({ it.second }, { it.first })
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Thread-Vorschau") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                byParts.forEach { (parts, accounts) ->
                    Text(accounts.joinToString { it.displayName }, style = MaterialTheme.typography.labelLarge)
                    parts.forEach { part ->
                        Card(Modifier.fillMaxWidth()) {
                            SelectionContainer {
                                Text(part, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}

@Composable
private fun ImageRow(state: AppState, img: DraftImage, index: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val thumb = Modifier.size(96.dp).clip(RoundedCornerShape(8.dp))
        if (img.preview != null) {
            Image(img.preview, contentDescription = img.altText.ifBlank { "Bild ${index + 1}" }, modifier = thumb, contentScale = ContentScale.Crop)
        } else {
            Box(thumb.background(MaterialTheme.colorScheme.surfaceVariant))
        }
        Column(Modifier.weight(1f)) {
            OutlinedTextField(
                value = img.altText,
                onValueChange = { state.setAltText(img.id, it) },
                label = { Text("Alt-Text zu Bild ${index + 1}") },
                placeholder = { Text("Was ist auf dem Bild zu sehen?") },
                minLines = 2,
                enabled = !state.posting,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                val dims = if (img.width != null && img.height != null) "${img.width}×${img.height} · " else ""
                Text("$dims${(img.bytes.size + 999) / 1000} kB", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = { state.removeImage(img.id) }, enabled = !state.posting) { Text("Entfernen") }
            }
        }
    }
}
