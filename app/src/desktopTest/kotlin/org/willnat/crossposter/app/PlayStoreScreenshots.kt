package org.willnat.crossposter.app

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.Color
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Path
import org.jetbrains.skia.Surface
import org.willnat.crossposter.core.AccountGroup
import org.willnat.crossposter.core.BlueskyAccount
import org.willnat.crossposter.core.MastodonAccount
import org.willnat.crossposter.core.PostResult
import org.willnat.crossposter.core.createHttpClient
import org.willnat.crossposter.core.storage.AccountManager
import org.willnat.crossposter.core.storage.InMemoryAccountRepository
import org.willnat.crossposter.core.storage.InMemoryCredentialStore
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/** Bilder fuer den Eintrag bei Google Play, nur mit erfundenen Konten: build/playstore/{phone,tablet}. */
@OptIn(ExperimentalComposeUiApi::class)
class PlayStoreScreenshots {
    private val engine = MockEngine { req ->
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        when (req.url.encodedPath) {
            "/xrpc/com.atproto.server.createSession" ->
                respond("""{"did":"did:plc:demo","handle":"verein.example.org","accessJwt":"a","refreshJwt":"r"}""", headers = json)
            "/xrpc/com.atproto.repo.uploadBlob" ->
                respond("""{"blob":{"${'$'}type":"blob","ref":{"${'$'}link":"b1"},"mimeType":"image/jpeg","size":1}}""", headers = json)
            "/xrpc/com.atproto.repo.createRecord" ->
                respond("""{"uri":"at://did:plc:demo/app.bsky.feed.post/3kdemo","cid":"c"}""", headers = json)
            "/api/v2/media" -> respond("""{"id":"m1","url":"https://social.example/m1.jpg"}""", headers = json)
            "/api/v2/instance" ->
                respond("""{"configuration":{"statuses":{"max_characters":500,"characters_reserved_per_url":23}}}""", headers = json)
            "/api/v1/statuses" -> respond("""{"id":"1","uri":"u","url":"https://social.example/@verein/113"}""", headers = json)
            else -> respond("{}", headers = json)
        }
    }

    private fun state(text: String = ""): AppState {
        val manager = AccountManager(InMemoryAccountRepository(), InMemoryCredentialStore())
        for (n in listOf("verein", "privat")) {
            manager.add(BlueskyAccount("$n.example.org"), "pw")
            manager.add(MastodonAccount("https://social.example", n), "tok")
        }
        manager.saveGroup(AccountGroup("g1", "Verein", listOf("bluesky:verein.example.org", "mastodon:verein@social.example")))
        manager.saveGroup(AccountGroup("g2", "Privat", listOf("bluesky:privat.example.org", "mastodon:privat@social.example")))
        return AppState(manager, initialText = text, http = createHttpClient(engine)).also {
            runBlocking {
                it.load()
                it.loadArchive()
                it.toggleGroup(it.groups.first())
                it.updateChecks()
            }
        }
    }

    /** Play verlangt Bilder ohne Alphakanal: auf eine deckende Flaeche umkopieren. */
    private fun shot(name: String, content: @Composable () -> Unit) {
        for ((dir, w, h, d) in listOf(Size("phone", 1080, 1920, 2.7f), Size("tablet", 1600, 2560, 3f))) {
            val scene = ImageComposeScene(width = w, height = h, density = Density(d)) { content() }
            val end = System.currentTimeMillis() + 1200
            while (System.currentTimeMillis() < end) { scene.render(System.nanoTime()); Thread.sleep(30) }
            val image = scene.render(System.nanoTime())
            val bitmap = Bitmap().apply { allocPixels(ImageInfo.makeN32(w, h, ColorAlphaType.OPAQUE)) }
            org.jetbrains.skia.Canvas(bitmap).drawImage(image, 0f, 0f)
            val out = File("build/playstore/$dir").apply { mkdirs() }
            File(out, "$name.png").writeBytes(Image.makeFromBitmap(bitmap).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            scene.close()
        }
    }

    private data class Size(val dir: String, val w: Int, val h: Int, val density: Float)

    /** Einfache gezeichnete Landschaft, damit keine fremden Fotos im Store landen. */
    private fun landscape(): ByteArray {
        val (w, h) = 1200 to 900
        val s = Surface.makeRasterN32Premul(w, h)
        val c = s.canvas
        fun paint(rgb: Int) = Paint().apply { color = Color.makeRGB(rgb shr 16 and 255, rgb shr 8 and 255, rgb and 255); isAntiAlias = true }
        c.drawPaint(paint(0xF6C28B))
        c.drawCircle(850f, 360f, 110f, paint(0xFFF1C9))
        for ((rgb, y) in listOf(0x7FA08A to 430f, 0x4F7D66 to 560f, 0x2B5745 to 700f)) {
            c.drawPath(
                Path().moveTo(0f, y).cubicTo(300f, y - 170, 500f, y + 120, 760f, y - 10)
                    .cubicTo(950f, y - 100, 1100f, y + 40, 1200f, y - 40).lineTo(1200f, 900f).lineTo(0f, 900f).closePath(),
                paint(rgb),
            )
        }
        return s.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 92)!!.bytes
    }

    @Test
    fun render() {
        val compose = state("Danke an alle, die heute beim Pflanztag dabei waren! 120 neue Bäume stehen. Bericht: https://example.org/pflanztag #Naturschutz")
        runBlocking {
            compose.addImages(listOf(PickedImage(landscape(), "pflanztag.jpg")))
            compose.setAltText(compose.images[0].id, "Hügellandschaft im Abendlicht")
        }
        shot("1-verfassen") { AppContent(compose, dark = true) }

        val thread = state(
            "Heute war Jahresversammlung. Der Vorstand wurde bestätigt, die Kasse ist geprüft. Für das neue Jahr stehen " +
                "drei große Projekte fest: der Schulgarten, die Radwerkstatt und das Sommerfest.\n\n" +
                "Wer mitmachen möchte, meldet sich gern im Vereinsheim. Alle Termine: https://example.org/termine #Ehrenamt #Mitmachen",
        )
        assertTrue(thread.threads.isNotEmpty())
        shot("2-thread") { AppContent(thread, dark = true) }

        shot("4-konten") { AppContent(compose, initialTab = AppTab.ACCOUNTS, dark = true) }

        runBlocking {
            compose.updateChecks()
            compose.post()
            thread.post()
            compose.text = "Nächstes Treffen: Samstag, 10 Uhr, am Vereinsheim. Gäste willkommen!"
            compose.updateChecks()
            compose.post()
        }
        assertTrue(compose.results.all { it is PostResult.Success }, compose.results.toString())
        shot("3-gepostet") { AppContent(thread, dark = true) }
        shot("5-archiv") { AppContent(compose, initialTab = AppTab.ARCHIVE, dark = true) }
        shot("6-hell") { AppContent(state("Der Newsletter ist da: https://example.org/newsletter"), dark = false) }
    }

    @Test
    fun termsComeFirstAndOnlyOnce() {
        val s = state()
        assertTrue(s.settingsLoaded && s.settings.acceptedTerms < TERMS_VERSION)
        shot("0-bedingungen") { AppContent(s, dark = true, requireTerms = true) }
        runBlocking { s.acceptTerms(); s.loadArchive() }
        assertTrue(s.settings.acceptedTerms == TERMS_VERSION)
    }
}
