package org.willnat.crossposter.app

import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect
import org.jetbrains.skia.Surface
import org.willnat.crossposter.core.media.ImageInfo
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Testbilder per Skia: links rot, rechts blau (oder Rauschen fuer grosse Dateien). */
internal fun testImage(w: Int, h: Int, format: EncodedImageFormat = EncodedImageFormat.JPEG, noise: Boolean = false): ByteArray {
    val surface = Surface.makeRasterN32Premul(w, h)
    val c = surface.canvas
    if (noise) {
        val rnd = Random(1)
        val p = Paint()
        for (y in 0 until h step 4) for (x in 0 until w step 4) {
            p.color = Color.makeRGB(rnd.nextInt(256), rnd.nextInt(256), rnd.nextInt(256))
            c.drawRect(Rect.makeXYWH(x.toFloat(), y.toFloat(), 4f, 4f), p)
        }
    } else {
        c.drawRect(Rect.makeWH(w / 2f, h.toFloat()), Paint().apply { color = Color.RED })
        c.drawRect(Rect.makeXYWH(w / 2f, 0f, w / 2f, h.toFloat()), Paint().apply { color = Color.BLUE })
    }
    return surface.makeImageSnapshot().encodeToData(format, 95)!!.bytes
}

/** Fuegt einen EXIF-Block mit Ausrichtung und GPS-Platzhalter direkt nach dem SOI ein. */
internal fun withExifOrientation(jpeg: ByteArray, orientation: Int): ByteArray {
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

private fun colorAt(bytes: ByteArray, x: Int, y: Int): Int {
    val bmp = Bitmap.makeFromImage(Image.makeFromEncoded(bytes))
    return bmp.getColor(x, y)
}

private fun isRed(c: Int) = Color.getR(c) > 200 && Color.getB(c) < 60
private fun isBlue(c: Int) = Color.getB(c) > 200 && Color.getR(c) < 60

class ImagePrepTest {

    @Test
    fun jpegIsRotatedByExifAndMetadataRemoved() {
        val src = withExifOrientation(testImage(400, 200), 6)
        assertEquals(6, ImageInfo.orientation(src))

        val img = ImagePrep.prepare(PickedImage(src, "foto.jpg"))

        assertEquals(200, img.width)
        assertEquals(400, img.height)
        assertTrue(isRed(colorAt(img.bytes, 100, 50)), "oben muss rot sein (linke Haelfte nach Drehung im Uhrzeigersinn)")
        assertTrue(isBlue(colorAt(img.bytes, 100, 350)), "unten muss blau sein")
        assertEquals(1, ImageInfo.orientation(img.bytes))
        assertFalse(img.bytes.decodeToString(throwOnInvalidSequence = false).contains("Exif"))
    }

    @Test
    fun largePhotoIsShrunkBelowLimit() {
        val src = testImage(4000, 3000, noise = true)
        assertTrue(src.size > ImagePrep.MAX_BYTES, "Testbild muss zu gross sein: ${src.size}")

        val img = ImagePrep.prepare(PickedImage(src))

        assertTrue(img.bytes.size <= ImagePrep.MAX_BYTES, "${img.bytes.size} Bytes")
        assertTrue(maxOf(img.width!!, img.height!!) <= ImagePrep.MAX_SIDE)
        assertEquals(4f / 3f, img.width!!.toFloat() / img.height!!, 0.01f)
        assertEquals("image/jpeg", img.mimeType)
    }

    @Test
    fun smallPngStaysUntouched() {
        val src = testImage(300, 200, EncodedImageFormat.PNG)
        val img = ImagePrep.prepare(PickedImage(src))
        assertEquals("image/png", img.mimeType)
        assertContentEquals(src, img.bytes)
    }

    @Test
    fun unknownFormatGivesReadableError() {
        val e = runCatching { ImagePrep.prepare(PickedImage("kein bild".encodeToByteArray(), "notiz.txt")) }.exceptionOrNull()
        assertTrue(e?.message?.startsWith("notiz.txt: kein unterstütztes Bildformat") == true, e?.message)
    }
}
