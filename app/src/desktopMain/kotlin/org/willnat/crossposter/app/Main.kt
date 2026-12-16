package org.willnat.crossposter.app

import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.jetbrains.skia.Image
import org.willnat.crossposter.core.storage.DesktopPlatform

fun main() {
    val manager = DesktopPlatform.accountManager()
    val archive = DesktopPlatform.postArchive()
    val settings = DesktopPlatform.settings()
    val icon = BitmapPainter(
        Image.makeFromEncoded(Thread.currentThread().contextClassLoader.getResourceAsStream("icon.png")!!.use { it.readBytes() })
            .toComposeImageBitmap(),
    )
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Crossposter",
            icon = icon,
            state = rememberWindowState(width = 560.dp, height = 760.dp),
        ) {
            App(manager, archive, settings, pickImages = { max -> pickImagesDesktop(window, max) })
        }
    }
}
