package org.willnat.crossposter.app

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.willnat.crossposter.core.storage.DesktopPlatform

fun main() {
    val manager = DesktopPlatform.accountManager()
    val archive = DesktopPlatform.postArchive()
    val settings = DesktopPlatform.settings()
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Crossposter",
            state = rememberWindowState(width = 560.dp, height = 760.dp),
        ) {
            App(manager, archive, settings, pickImages = { max -> pickImagesDesktop(window, max) })
        }
    }
}
