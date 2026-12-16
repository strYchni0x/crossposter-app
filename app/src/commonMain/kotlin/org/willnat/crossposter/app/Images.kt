package org.willnat.crossposter.app

import androidx.compose.ui.graphics.ImageBitmap
import org.willnat.crossposter.core.ImageAttachment
import org.willnat.crossposter.core.media.ImageInfo
import kotlin.math.roundToInt

/** Rohes Bild aus Dateiauswahl oder "Teilen". */
class PickedImage(val bytes: ByteArray, val name: String = "")

/** Ein Bild im Entwurf: vorbereitet, mit Vorschau und Alt-Text. */
data class DraftImage(
    val id: Long,
    val bytes: ByteArray,
    val mimeType: String,
    val width: Int?,
    val height: Int?,
    val preview: ImageBitmap?,
    val altText: String = "",
) {
    fun toAttachment() = ImageAttachment(bytes, mimeType, altText.trim(), width, height)
    override fun equals(other: Any?) = other is DraftImage && other.id == id && other.altText == altText
    override fun hashCode() = id.hashCode() * 31 + altText.hashCode()
}

object ImagePrep {
    const val MAX_IMAGES = 4
    /** Knapp unter der Bluesky-Grenze von 1 000 000 Bytes, gilt dann fuer alle Netzwerke. */
    const val MAX_BYTES = 950_000
    const val MAX_SIDE = 2048

    /**
     * Macht ein Bild postfertig. JPEGs werden immer neu kodiert: das entfernt EXIF-Daten (auch GPS)
     * und wendet die EXIF-Drehung an. PNG/WebP bleiben, solange sie klein genug sind; sonst JPEG.
     */
    fun prepare(picked: PickedImage): DraftImage {
        val src = picked.bytes
        val label = picked.name.ifBlank { "Bild" }
        val mime = ImageInfo.mimeType(src) ?: error("$label: kein unterstütztes Bildformat (JPEG, PNG, GIF, WebP).")
        val size = ImageInfo.size(src)
        val fits = src.size <= MAX_BYTES && size != null && maxOf(size.width, size.height) <= MAX_SIDE
        val out = when {
            mime == "image/gif" -> if (src.size <= MAX_BYTES) src else error("$label: GIF ist größer als ${MAX_BYTES / 1000} kB.")
            mime != "image/jpeg" && fits -> src
            else -> shrink(src, ImageInfo.orientation(src))
        }
        val outMime = ImageInfo.mimeType(out) ?: mime
        val outSize = ImageInfo.size(out)
        return DraftImage(
            id = nextId++,
            bytes = out,
            mimeType = outMime,
            width = outSize?.width,
            height = outSize?.height,
            preview = runCatching { decodePreview(out) }.getOrNull(),
        )
    }

    /** Bild aus dem Archiv: schon vorbereitet, also ohne erneutes (verlustbehaftetes) Kodieren. */
    fun restore(img: ImageAttachment) = DraftImage(
        id = nextId++,
        bytes = img.bytes,
        mimeType = img.mimeType,
        width = img.width,
        height = img.height,
        preview = runCatching { decodePreview(img.bytes) }.getOrNull(),
        altText = img.altText,
    )

    private fun shrink(src: ByteArray, orientation: Int): ByteArray {
        var side = MAX_SIDE
        while (side >= 512) {
            for (quality in intArrayOf(90, 82, 74, 66)) {
                val out = encodeJpeg(src, orientation, side, quality)
                if (out.size <= MAX_BYTES) return out
            }
            side = (side * 0.8).roundToInt()
        }
        error("Bild lässt sich nicht unter ${MAX_BYTES / 1000} kB bringen.")
    }

    private var nextId = 1L
}

/**
 * Dekodiert [bytes], dreht nach [exifOrientation], verkleinert auf hoechstens [maxSide] Pixel an der
 * laengsten Seite und kodiert als JPEG ohne Metadaten. Transparenz wird auf Weiss gelegt.
 */
internal expect fun encodeJpeg(bytes: ByteArray, exifOrientation: Int, maxSide: Int, quality: Int): ByteArray

/** Vorschau fuer die Oberflaeche. */
internal expect fun decodePreview(bytes: ByteArray): ImageBitmap?
