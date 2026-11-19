package org.willnat.crossposter.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import org.willnat.crossposter.core.media.ImageInfo
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal actual fun encodeJpeg(bytes: ByteArray, exifOrientation: Int, maxSide: Int, quality: Int): ByteArray {
    val orientation = exifOrientation // BitmapFactory dreht nicht selbst.
    val src = decodeSampled(bytes, maxSide) ?: error("Bild lässt sich nicht lesen.")
    try {
        val swap = ImageInfo.swapsAxes(orientation)
        val ow = if (swap) src.height else src.width
        val oh = if (swap) src.width else src.height
        val s = min(1f, maxSide.toFloat() / max(ow, oh))
        val w = max(1, (ow * s).roundToInt())
        val h = max(1, (oh * s).roundToInt())
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(out)
            canvas.drawColor(Color.WHITE)
            val m = ImageInfo.orientationTransform(orientation, w.toFloat(), h.toFloat())
            canvas.concat(Matrix().apply { setValues(floatArrayOf(m[0], m[1], m[2], m[3], m[4], m[5], 0f, 0f, 1f)) })
            canvas.scale(s, s)
            canvas.drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
            return ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
        } finally {
            out.recycle()
        }
    } finally {
        src.recycle()
    }
}

/** Dekodiert mit inSampleSize, damit grosse Handyfotos nicht den Speicher sprengen. */
private fun decodeSampled(bytes: ByteArray, maxSide: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val longest = max(bounds.outWidth, bounds.outHeight)
    var sample = 1
    while (longest / (sample * 2) >= maxSide) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

internal actual fun decodePreview(bytes: ByteArray): ImageBitmap? = decodeSampled(bytes, 512)?.asImageBitmap()
