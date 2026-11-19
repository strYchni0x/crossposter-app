package org.willnat.crossposter.app

import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.swing.Swing
import kotlinx.coroutines.withContext
import org.jetbrains.skia.Color
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.Matrix33
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.willnat.crossposter.core.media.ImageInfo
import java.awt.FileDialog
import java.io.File
import java.io.FilenameFilter
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal actual fun encodeJpeg(bytes: ByteArray, exifOrientation: Int, maxSide: Int, quality: Int): ByteArray {
    // Skia wendet die EXIF-Ausrichtung beim Dekodieren selbst an; hier also nicht nochmal drehen.
    val orientation = 1
    val src = Image.makeFromEncoded(bytes)
    try {
        val swap = ImageInfo.swapsAxes(orientation)
        val ow = if (swap) src.height else src.width
        val oh = if (swap) src.width else src.height
        val s = min(1f, maxSide.toFloat() / max(ow, oh))
        val w = max(1, (ow * s).roundToInt())
        val h = max(1, (oh * s).roundToInt())
        val surface = Surface.makeRasterN32Premul(w, h)
        try {
            val canvas = surface.canvas
            canvas.clear(Color.WHITE)
            val m = ImageInfo.orientationTransform(orientation, w.toFloat(), h.toFloat())
            canvas.concat(Matrix33(m[0], m[1], m[2], m[3], m[4], m[5], 0f, 0f, 1f))
            canvas.scale(s, s)
            val r = Rect.makeWH(src.width.toFloat(), src.height.toFloat())
            canvas.drawImageRect(src, r, r, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), null, true)
            val snapshot = surface.makeImageSnapshot()
            return snapshot.encodeToData(EncodedImageFormat.JPEG, quality)?.bytes
                ?: error("JPEG-Kodierung fehlgeschlagen")
        } finally {
            surface.close()
        }
    } finally {
        src.close()
    }
}

internal actual fun decodePreview(bytes: ByteArray): ImageBitmap? = Image.makeFromEncoded(bytes).toComposeImageBitmap()

private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp")

/** Dateiauswahl des Systems (AWT), mehrere Bilder auf einmal. */
suspend fun pickImagesDesktop(window: ComposeWindow?, max: Int): List<PickedImage> {
    val files = withContext(Dispatchers.Swing) {
        val dialog = FileDialog(window, "Bilder auswählen", FileDialog.LOAD).apply {
            isMultipleMode = true
            file = imageExtensions.joinToString(";") { "*.$it" } // Filter unter Windows
            filenameFilter = FilenameFilter { _, name -> name.substringAfterLast('.').lowercase() in imageExtensions }
        }
        dialog.isVisible = true
        dialog.files.toList()
    }
    return withContext(Dispatchers.IO) { files.take(max).map { f: File -> PickedImage(f.readBytes(), f.name) } }
}
