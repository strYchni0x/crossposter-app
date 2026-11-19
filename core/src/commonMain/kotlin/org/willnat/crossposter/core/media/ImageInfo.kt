package org.willnat.crossposter.core.media

/** Breite und Hoehe in Pixeln, wie in der Datei gespeichert (ohne EXIF-Drehung). */
data class ImageSize(val width: Int, val height: Int)

/** Liest Typ, Groesse und EXIF-Ausrichtung direkt aus den Bytes, ohne das Bild zu dekodieren. */
object ImageInfo {

    /** MIME-Typ anhand der Dateisignatur; null, wenn es kein unterstuetztes Bild ist. */
    fun mimeType(b: ByteArray): String? = when {
        b.size >= 3 && b.u8(0) == 0xFF && b.u8(1) == 0xD8 && b.u8(2) == 0xFF -> "image/jpeg"
        b.size >= 8 && b.u8(0) == 0x89 && b.ascii(1, 3) == "PNG" -> "image/png"
        b.size >= 6 && b.ascii(0, 4) == "GIF8" -> "image/gif"
        b.size >= 12 && b.ascii(0, 4) == "RIFF" && b.ascii(8, 4) == "WEBP" -> "image/webp"
        else -> null
    }

    fun size(b: ByteArray): ImageSize? = runCatching {
        when (mimeType(b)) {
            "image/png" -> ImageSize(b.be32(16), b.be32(20))
            "image/gif" -> ImageSize(b.le16(6), b.le16(8))
            "image/jpeg" -> jpegSize(b)
            "image/webp" -> webpSize(b)
            else -> null
        }
    }.getOrNull()?.takeIf { it.width > 0 && it.height > 0 }

    /** EXIF-Ausrichtung 1..8 eines JPEG (1 = unveraendert, auch wenn nichts gefunden wird). */
    fun orientation(b: ByteArray): Int = runCatching { jpegOrientation(b) }.getOrNull()?.takeIf { it in 1..8 } ?: 1

    /** Bei Ausrichtung 5 bis 8 sind Breite und Hoehe vertauscht. */
    fun swapsAxes(orientation: Int) = orientation in 5..8

    /**
     * Affine Abbildung (row-major: sx, kx, tx, ky, sy, ty) von gespeicherten Pixeln auf die richtig gedrehte
     * Ausgabe der Groesse [outW] x [outH]. Passt direkt zu Skia Matrix33 und android.graphics.Matrix.
     */
    fun orientationTransform(orientation: Int, outW: Float, outH: Float): FloatArray = when (orientation) {
        2 -> floatArrayOf(-1f, 0f, outW, 0f, 1f, 0f)
        3 -> floatArrayOf(-1f, 0f, outW, 0f, -1f, outH)
        4 -> floatArrayOf(1f, 0f, 0f, 0f, -1f, outH)
        5 -> floatArrayOf(0f, 1f, 0f, 1f, 0f, 0f)
        6 -> floatArrayOf(0f, -1f, outW, 1f, 0f, 0f)
        7 -> floatArrayOf(0f, -1f, outW, -1f, 0f, outH)
        8 -> floatArrayOf(0f, 1f, 0f, -1f, 0f, outH)
        else -> floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f)
    }

    private fun jpegSize(b: ByteArray): ImageSize? {
        var i = 2
        while (i + 9 < b.size) {
            if (b.u8(i) != 0xFF) return null
            val marker = b.u8(i + 1)
            if (marker == 0xFF) { i++; continue }
            if (marker == 0xD8 || marker in 0xD0..0xD7 || marker == 0x01) { i += 2; continue }
            val len = b.be16(i + 2)
            val isSof = marker in 0xC0..0xCF && marker != 0xC4 && marker != 0xC8 && marker != 0xCC
            if (isSof) return ImageSize(width = b.be16(i + 7), height = b.be16(i + 5))
            if (marker == 0xDA) return null
            i += 2 + len
        }
        return null
    }

    private fun jpegOrientation(b: ByteArray): Int? {
        if (mimeType(b) != "image/jpeg") return null
        var i = 2
        while (i + 4 < b.size) {
            if (b.u8(i) != 0xFF) return null
            val marker = b.u8(i + 1)
            if (marker == 0xDA || marker == 0xD9) return null
            val len = b.be16(i + 2)
            if (marker == 0xE1 && b.ascii(i + 4, 4) == "Exif") return tiffOrientation(b, i + 10, i + 2 + len)
            i += 2 + len
        }
        return null
    }

    private fun tiffOrientation(b: ByteArray, tiff: Int, end: Int): Int? {
        val little = when (b.ascii(tiff, 2)) { "II" -> true; "MM" -> false; else -> return null }
        fun u16(p: Int) = if (little) b.le16(p) else b.be16(p)
        fun u32(p: Int) = if (little) b.le32(p) else b.be32(p)
        val ifd = tiff + u32(tiff + 4)
        val count = u16(ifd)
        for (k in 0 until count) {
            val e = ifd + 2 + k * 12
            if (e + 12 > end) return null
            if (u16(e) == 0x0112) return u16(e + 8)
        }
        return null
    }

    private fun webpSize(b: ByteArray): ImageSize? = when (b.ascii(12, 4)) {
        "VP8 " -> ImageSize(b.le16(26) and 0x3FFF, b.le16(28) and 0x3FFF)
        "VP8L" -> {
            val bits = b.le32(21)
            ImageSize((bits and 0x3FFF) + 1, ((bits ushr 14) and 0x3FFF) + 1)
        }
        "VP8X" -> ImageSize(b.le24(24) + 1, b.le24(27) + 1)
        else -> null
    }

    private fun ByteArray.u8(i: Int) = this[i].toInt() and 0xFF
    private fun ByteArray.be16(i: Int) = (u8(i) shl 8) or u8(i + 1)
    private fun ByteArray.le16(i: Int) = u8(i) or (u8(i + 1) shl 8)
    private fun ByteArray.le24(i: Int) = le16(i) or (u8(i + 2) shl 16)
    private fun ByteArray.be32(i: Int) = (be16(i) shl 16) or be16(i + 2)
    private fun ByteArray.le32(i: Int) = le16(i) or (le16(i + 2) shl 16)
    private fun ByteArray.ascii(i: Int, n: Int) =
        if (i + n > size) "" else (i until i + n).map { this[it].toInt().toChar() }.joinToString("")
}
