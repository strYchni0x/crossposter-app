package org.willnat.crossposter.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import org.willnat.crossposter.core.storage.AccountManager

private val Light = lightColorScheme(
    primary = Color(0xFF1D5FA8),
    secondary = Color(0xFF5B4BB7),
)
private val Dark = darkColorScheme(
    primary = Color(0xFF9CC4FF),
    secondary = Color(0xFFC6B9FF),
)

@Composable
fun App(
    manager: AccountManager,
    initialText: String = "",
    initialImages: suspend () -> List<PickedImage> = { emptyList() },
    pickImages: (suspend (max: Int) -> List<PickedImage>)? = null,
) {
    val state = remember { AppState(manager, initialText) }
    DisposableEffect(state) { onDispose { state.close() } }
    LaunchedEffect(state) { state.addImages(initialImages()) }
    AppContent(state, pickImages)
}

/** Oberflaeche zu einem fremdverwalteten [state] (der Aufrufer schliesst ihn). */
@Composable
fun AppContent(state: AppState, pickImages: (suspend (max: Int) -> List<PickedImage>)? = null) {
    LaunchedEffect(state) { state.load() }
    // Zaehlen leicht verzoegert, damit nicht jeder Tastendruck rechnet.
    LaunchedEffect(state.text, state.accounts, state.images) {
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

    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            var tab by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) {
                // Ohne Konten direkt zur Kontenverwaltung.
                delay(300)
                if (state.accounts.isEmpty()) tab = 1
            }
            Box(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                    PrimaryTabRow(selectedTabIndex = tab) {
                        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Verfassen") })
                        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Konten (${state.accounts.size})") })
                    }
                    Box(Modifier.weight(1f).padding(16.dp)) {
                        when (tab) {
                            0 -> ComposeScreen(state, pickImages, onManageAccounts = { tab = 1 })
                            else -> AccountsScreen(state)
                        }
                    }
                    SnackbarHost(snackbar)
                }
            }
        }
    }
}
