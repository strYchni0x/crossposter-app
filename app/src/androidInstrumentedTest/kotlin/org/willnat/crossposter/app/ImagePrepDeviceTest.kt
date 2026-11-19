package org.willnat.crossposter.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Test
import org.junit.runner.RunWith
import org.willnat.crossposter.core.media.ImageInfo
import java.io.ByteArrayOutputStream
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Prueft die Android-Bildvorbereitung (BitmapFactory dreht nicht selbst) auf echtem Geraet. */
@RunWith(AndroidJUnit4::class)
class ImagePrepDeviceTest {

    private fun jpeg(w: Int, h: Int, noise: Boolean = false): ByteArray {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (noise) {
            val rnd = Random(1)
            val p = Paint()
            for (y in 0 until h step 4) for (x in 0 until w step 4) {
                p.color = Color.rgb(rnd.nextInt(256), rnd.nextInt(256), rnd.nextInt(256))
                c.drawRect(x.toFloat(), y.toFloat(), x + 4f, y + 4f, p)
            }
        } else {
            c.drawRect(0f, 0f, w / 2f, h.toFloat(), Paint().apply { color = Color.RED })
            c.drawRect(w / 2f, 0f, w.toFloat(), h.toFloat(), Paint().apply { color = Color.BLUE })
        }
        return ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }.toByteArray()
    }

    private fun withExif(jpeg: ByteArray, orientation: Int): ByteArray {
        val app1 = byteArrayOf(
            0xFF.toByte(), 0xE1.toByte(), 0, 34,
            'E'.code.toByte(), 'x'.code.toByte(), 'i'.code.toByte(), 'f'.code.toByte(), 0, 0,
            'M'.code.toByte(), 'M'.code.toByte(), 0, 0x2A, 0, 0, 0, 8,
            0, 1,
            0x01, 0x12, 0, 3, 0, 0, 0, 1, 0, orientation.toByte(), 0, 0,
            0, 0, 0, 0,
        )
        return jpeg.copyOfRange(0, 2) + app1 + jpeg.copyOfRange(2, jpeg.size)
    }

    private fun pixel(bytes: ByteArray, x: Int, y: Int) = BitmapFactory.decodeByteArray(bytes, 0, bytes.size).getPixel(x, y)

    @Test
    fun rotatesByExif() {
        for ((orientation, top) in listOf(6 to Color.RED, 8 to Color.BLUE)) {
            val img = ImagePrep.prepare(PickedImage(withExif(jpeg(400, 200), orientation)))
            assertEquals(200, img.width, "Ausrichtung $orientation")
            assertEquals(400, img.height)
            val p = pixel(img.bytes, 100, 50)
            if (top == Color.RED) assertTrue(Color.red(p) > 200 && Color.blue(p) < 60, "oben rot bei $orientation")
            else assertTrue(Color.blue(p) > 200 && Color.red(p) < 60, "oben blau bei $orientation")
            assertEquals(1, ImageInfo.orientation(img.bytes))
        }
    }

    @Test
    fun shrinksLargePhoto() {
        val img = ImagePrep.prepare(PickedImage(jpeg(4000, 3000, noise = true)))
        assertTrue(img.bytes.size <= ImagePrep.MAX_BYTES, "${img.bytes.size}")
        assertTrue(maxOf(img.width!!, img.height!!) <= ImagePrep.MAX_SIDE)
        assertTrue(img.preview != null)
    }
}
