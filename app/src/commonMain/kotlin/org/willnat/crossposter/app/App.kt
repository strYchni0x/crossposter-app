package org.willnat.crossposter.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.willnat.crossposter.core.storage.AccountManager
import org.willnat.crossposter.core.storage.PostArchive
import org.willnat.crossposter.core.storage.SettingsRepository

enum class AppTab { COMPOSE, ARCHIVE, ACCOUNTS, OPTIONS }

@Composable
fun App(
    manager: AccountManager,
    archive: PostArchive,
    settings: SettingsRepository,
    initialText: String = "",
    initialImages: suspend () -> List<PickedImage> = { emptyList() },
    pickImages: (suspend (max: Int) -> List<PickedImage>)? = null,
) {
    val state = remember { AppState(manager, initialText, postArchive = archive, settingsRepository = settings) }
    DisposableEffect(state) { onDispose { state.close() } }
    LaunchedEffect(state) { state.addImages(initialImages()) }
    AppContent(state, pickImages, requireTerms = true)
}

/** Oberflaeche zu einem fremdverwalteten [state] (der Aufrufer schliesst ihn). */
@Composable
fun AppContent(
    state: AppState,
    pickImages: (suspend (max: Int) -> List<PickedImage>)? = null,
    initialTab: AppTab = AppTab.COMPOSE,
    dark: Boolean = isSystemInDarkTheme(),
    requireTerms: Boolean = false,
) {
    LaunchedEffect(state) { state.load() }
    LaunchedEffect(state) { state.loadArchive() }
    // Lebt laenger als ein einzelner Reiter: ein Tabwechsel darf laufendes Posten nicht abbrechen.
    val scope = rememberCoroutineScope()
    // Zaehlen leicht verzoegert, damit nicht jeder Tastendruck rechnet.
    LaunchedEffect(state.text, state.accounts, state.images, state.settings) {
        delay(120)
        state.updateChecks()
    }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(state.message) {
        state.message?.let {
            snackbar.showSnackbar(it)
            state.message = null
        }
    }

    CrossposterTheme(dark) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            if (requireTerms && state.settings.acceptedTerms < TERMS_VERSION) {
                // Vor dem Laden nichts zeigen, sonst blitzt der Hinweis bei jedem Start auf.
                if (state.settingsLoaded) {
                    Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                        TermsScreen(onAccept = { scope.launch { state.acceptTerms() } })
                    }
                }
                return@Surface
            }
            var tab by remember { mutableStateOf(initialTab) }
            // Ohne Konten direkt zur Kontenverwaltung, aber erst wenn die Liste wirklich gelesen ist.
            LaunchedEffect(state.loadedOnce) {
                if (state.loadedOnce && state.accounts.isEmpty()) tab = AppTab.ACCOUNTS
            }
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    PrimaryScrollableTabRow(selectedTabIndex = tab.ordinal, edgePadding = 0.dp) {
                        AppTab.entries.forEach { t ->
                            val label = when (t) {
                                AppTab.COMPOSE -> "Verfassen"
                                AppTab.ARCHIVE -> "Archiv"
                                AppTab.ACCOUNTS -> "Konten (${state.accounts.size})"
                                AppTab.OPTIONS -> "Optionen"
                            }
                            Tab(
                                selected = tab == t,
                                onClick = { tab = t },
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                text = { Text(label, maxLines = 1) },
                            )
                        }
                    }
                    Box(Modifier.weight(1f).padding(16.dp)) {
                        when (tab) {
                            AppTab.COMPOSE -> ComposeScreen(state, scope, pickImages, onManageAccounts = { tab = AppTab.ACCOUNTS })
                            AppTab.ARCHIVE -> ArchiveScreen(state, scope, onEdit = { tab = AppTab.COMPOSE })
                            AppTab.ACCOUNTS -> AccountsScreen(state)
                            AppTab.OPTIONS -> OptionsScreen(state, scope)
                        }
                    }
                    SnackbarHost(snackbar)
                }
            }
        }
    }
}
