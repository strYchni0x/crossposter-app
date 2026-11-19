package org.willnat.crossposter.core

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.int
import org.willnat.crossposter.core.bluesky.BlueskyClient
import org.willnat.crossposter.core.mastodon.MastodonClient
import org.willnat.crossposter.core.media.ImageInfo
import org.willnat.crossposter.core.media.ImageSize
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

/** Kleines JPEG-Geruest: EXIF-Block mit Ausrichtung (big endian) und SOF0 mit 200x100. */
internal fun fakeJpeg(orientation: Int? = 6, width: Int = 200, height: Int = 100): ByteArray {
    val exif = if (orientation == null) bytes() else bytes(
        0xFF, 0xE1, 0x00, 34,
        'E'.code, 'x'.code, 'i'.code, 'f'.code, 0, 0,
        'M'.code, 'M'.code, 0x00, 0x2A, 0, 0, 0, 8,
        0x00, 0x01,
        0x01, 0x12, 0x00, 0x03, 0, 0, 0, 1, 0x00, orientation, 0, 0,
        0, 0, 0, 0,
    )
    val sof = bytes(0xFF, 0xC0, 0x00, 0x11, 8, height shr 8, height and 0xFF, width shr 8, width and 0xFF, 3) + ByteArray(9)
    return bytes(0xFF, 0xD8) + exif + sof + bytes(0xFF, 0xDA, 0x00, 0x02, 0xFF, 0xD9)
}

private fun fakePng(w: Int, h: Int) = bytes(0x89, 'P'.code, 'N'.code, 'G'.code, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 13,
    'I'.code, 'H'.code, 'D'.code, 'R'.code, 0, 0, w shr 8, w and 0xFF, 0, 0, h shr 8, h and 0xFF, 8, 6, 0, 0, 0)

class ImageInfoTest {
    @Test
    fun readsTypeSizeAndOrientation() {
        val jpeg = fakeJpeg()
        assertEquals("image/jpeg", ImageInfo.mimeType(jpeg))
        assertEquals(ImageSize(200, 100), ImageInfo.size(jpeg))
        assertEquals(6, ImageInfo.orientation(jpeg))
        assertEquals(1, ImageInfo.orientation(fakeJpeg(orientation = null)))

        val png = fakePng(640, 480)
        assertEquals("image/png", ImageInfo.mimeType(png))
        assertEquals(ImageSize(640, 480), ImageInfo.size(png))

        val gif = "GIF89a".encodeToByteArray() + bytes(0x40, 0x01, 0xF0, 0x00)
        assertEquals(ImageSize(320, 240), ImageInfo.size(gif))

        assertNull(ImageInfo.mimeType("hallo".encodeToByteArray()))
        assertNull(ImageInfo.size(ByteArray(3)))
    }

    @Test
    fun orientationTransformMapsCorners() {
        // 200x100 gespeichert, Ausrichtung 6 = 90 Grad im Uhrzeigersinn -> Ausgabe 100x200.
        fun map(o: Int, x: Float, y: Float, w: Float, h: Float): Pair<Float, Float> {
            val m = ImageInfo.orientationTransform(o, w, h)
            return (m[0] * x + m[1] * y + m[2]) to (m[3] * x + m[4] * y + m[5])
        }
        assertEquals(100f to 0f, map(6, 0f, 0f, 100f, 200f)) // oben links -> oben rechts
        assertEquals(0f to 200f, map(8, 0f, 0f, 100f, 200f)) // oben links -> unten links
        assertEquals(200f to 100f, map(3, 0f, 0f, 200f, 100f))
        assertEquals(0f to 0f, map(1, 0f, 0f, 200f, 100f))
        assertTrue(ImageInfo.swapsAxes(6) && !ImageInfo.swapsAxes(3))
    }
}

class ImageUploadTest {
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    private val session = """{"did":"did:plc:me","handle":"me.bsky.social","accessJwt":"A1","refreshJwt":"R1"}"""
    private val blob = """{"${'$'}type":"blob","ref":{"${'$'}link":"bafk1"},"mimeType":"image/jpeg","size":40}"""

    @Test
    fun blueskyUploadsBlobAndEmbedsWithAlt() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        var uploaded: ByteArray? = null
        val engine = MockEngine { req ->
            requests += req
            when (req.url.encodedPath) {
                "/xrpc/com.atproto.server.createSession" -> respond(session, headers = jsonHeaders)
                "/xrpc/com.atproto.repo.uploadBlob" -> {
                    uploaded = (req.body as OutgoingContent).toByteArray()
                    respond("""{"blob":$blob}""", headers = jsonHeaders)
                }
                else -> respond("""{"uri":"at://did:plc:me/app.bsky.feed.post/3kimg","cid":"x"}""", headers = jsonHeaders)
            }
        }
        val img = ImageAttachment(fakeJpeg(), "image/jpeg", altText = "Ein Rathaus im Regen")
        BlueskyClient(createHttpClient(engine), BlueskyAccount("me.bsky.social"), "pw").post(Post("", images = listOf(img)))

        val upload = requests.single { it.url.encodedPath.endsWith("uploadBlob") }
        assertEquals("Bearer A1", upload.headers[HttpHeaders.Authorization])
        assertEquals("image/jpeg", upload.body.contentType.toString())
        assertContentEquals(img.bytes, uploaded)

        val record = Json.parseToJsonElement((requests.last().body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
            .jsonObject["record"]!!.jsonObject
        val embed = record["embed"]!!.jsonObject
        assertEquals("app.bsky.embed.images", embed["\$type"]!!.jsonPrimitive.content)
        val image = embed["images"]!!.jsonArray.single().jsonObject
        assertEquals("Ein Rathaus im Regen", image["alt"]!!.jsonPrimitive.content)
        assertEquals(Json.parseToJsonElement(blob), image["image"])
        assertEquals(200, image["aspectRatio"]!!.jsonObject["width"]!!.jsonPrimitive.int)
    }

    @Test
    fun blueskyRejectsTooLargeImage() = runTest {
        val client = BlueskyClient(createHttpClient(MockEngine { error("kein Netz") }), BlueskyAccount("me.bsky.social"), "pw")
        val big = ImageAttachment(ByteArray(1_200_000), "image/jpeg")
        val problems = client.checkImages(List(5) { big })
        assertTrue(problems.any { "höchstens 4" in it })
        assertTrue(problems.any { "zu groß" in it })
    }

    @Test
    fun mastodonUploadsMediaWaitsAndAttaches() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        var multipart = ""
        var polls = 0
        val engine = MockEngine { req ->
            requests += req
            when (req.url.encodedPath) {
                "/api/v2/media" -> {
                    multipart = (req.body as OutgoingContent).toByteArray().decodeToString()
                    respond("""{"id":"m1","url":null}""", HttpStatusCode.Accepted, jsonHeaders)
                }
                "/api/v1/media/m1" -> {
                    polls++
                    if (polls < 2) respond("""{"id":"m1","url":null}""", HttpStatusCode.PartialContent, jsonHeaders)
                    else respond("""{"id":"m1","url":"https://social.example/m1.jpg"}""", headers = jsonHeaders)
                }
                else -> respond("""{"id":"9","uri":"u","url":"https://social.example/@me/9"}""", headers = jsonHeaders)
            }
        }
        val img = ImageAttachment(fakeJpeg(), "image/jpeg", altText = "Straße im Regen")
        val url = MastodonClient(createHttpClient(engine), MastodonAccount("https://social.example", "me"), "tok")
            .post(Post("", images = listOf(img)))

        assertEquals("https://social.example/@me/9", url)
        assertEquals(2, polls)
        assertTrue(Regex("name=\"?description\"?").containsMatchIn(multipart) && "Straße im Regen" in multipart, multipart)
        assertTrue("filename=\"bild1.jpg\"" in multipart)
        val status = Json.parseToJsonElement((requests.last().body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject
        assertEquals("m1", status["media_ids"]!!.jsonArray.single().jsonPrimitive.content)
        assertTrue(requests.all { it.url.encodedPath == "/api/v2/instance" || it.headers[HttpHeaders.Authorization] == "Bearer tok" })
    }

    @Test
    fun mastodonChecksInstanceMediaLimits() = runTest {
        val engine = MockEngine {
            respond(
                """{"configuration":{"statuses":{"max_characters":500,"max_media_attachments":2},
                   "media_attachments":{"supported_mime_types":["image/jpeg","image/png"],"description_limit":10}}}""",
                headers = jsonHeaders,
            )
        }
        val client = MastodonClient(createHttpClient(engine), MastodonAccount("https://social.example", "me"), "tok")
        val problems = client.checkImages(
            listOf(
                ImageAttachment(ByteArray(10), "image/webp"),
                ImageAttachment(ByteArray(10), "image/jpeg", altText = "viel zu langer Text"),
                ImageAttachment(ByteArray(10), "image/png"),
            ),
        )
        assertEquals(3, problems.size, problems.toString())
    }

    @Test
    fun imageOnlyPostIsAllowedButProblemsFailTheTarget() = runTest {
        val engine = MockEngine { error("kein Netz") }
        val bsky = BlueskyClient(createHttpClient(engine), BlueskyAccount("me.bsky.social"), "pw")
        val r = Crossposter(listOf(bsky)).post(Post("", images = listOf(ImageAttachment(ByteArray(2_000_000), "image/jpeg"))))
        val failure = assertIs<PostResult.Failure>(r.single())
        assertTrue("zu groß" in failure.message)
    }
}
