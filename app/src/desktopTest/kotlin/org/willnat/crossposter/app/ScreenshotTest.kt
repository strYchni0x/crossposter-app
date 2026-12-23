package org.willnat.crossposter.app

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.headersOf
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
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
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Rendert die Oberflaeche ohne Fenster nach build/screenshots und prueft den Ablauf mit Mock-Servern. */
@OptIn(ExperimentalComposeUiApi::class)
class ScreenshotTest {
    private val outDir = File("build/screenshots").apply { mkdirs() }

    private val engine = MockEngine { req ->
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        when (req.url.encodedPath) {
            "/xrpc/com.atproto.server.createSession" ->
                respond("""{"did":"did:plc:alice","handle":"alice.bsky.social","accessJwt":"a","refreshJwt":"r"}""", headers = json)
            "/xrpc/com.atproto.repo.uploadBlob" ->
                respond("""{"blob":{"${'$'}type":"blob","ref":{"${'$'}link":"b1"},"mimeType":"image/jpeg","size":1}}""", headers = json)
            "/xrpc/com.atproto.repo.createRecord" ->
                respond("""{"uri":"at://did:plc:alice/app.bsky.feed.post/3kbild","cid":"c"}""", headers = json)
            "/api/v2/media" -> respond("""{"id":"m1","url":"https://social.example/m1.jpg"}""", headers = json)
            "/api/v2/instance" -> respond("""{"configuration":{"statuses":{"max_characters":500,"characters_reserved_per_url":23}}}""", headers = json)
            "/api/v1/statuses" -> respond("""{"id":"1","uri":"u","url":"https://social.example/@alice/113"}""", headers = json)
            else -> respond("{}", headers = json)
        }
    }

    private fun scene(state: AppState, name: String, width: Int = 560, content: @Composable () -> Unit = { AppContent(state) }, between: () -> Unit = {}) {
        val scene = ImageComposeScene(width = width, height = 760, density = Density(1f)) {
            content()
        }
        fun frames(ms: Long) {
            val end = System.currentTimeMillis() + ms
            while (System.currentTimeMillis() < end) { scene.render(System.nanoTime()); Thread.sleep(30) }
        }
        frames(1200)
        between()
        frames(800)
        val png = scene.render(System.nanoTime()).encodeToData(EncodedImageFormat.PNG)!!.bytes
        File(outDir, "$name.png").writeBytes(png)
        scene.close()
    }

    @Test
    fun composeWithAccountsAndResult() {
        val manager = AccountManager(InMemoryAccountRepository(), InMemoryCredentialStore())
        manager.add(BlueskyAccount("alice.bsky.social"), "pw")
        manager.add(MastodonAccount("https://social.example", "alice"), "tok")
        val text = "Neue Ratsdokumente aus Diepholz sind online: https://example.org/ratsinfo?q=haushalt #Diepholz " + "x".repeat(260)
        val state = AppState(manager, initialText = text, http = createHttpClient(engine))

        runBlocking { state.setSplitThreads(false) } // hier der alte Fall: zu lang ohne Thread
        scene(state, "1-verfassen-zu-lang")
        assertEquals(false, state.checks.getValue("bluesky:alice.bsky.social").ok)
        assertTrue(state.checks.getValue("mastodon:alice@social.example").ok)
        assertEquals(false, state.canPost)

        scene(state, "2-gepostet") {
            state.toggle("bluesky:alice.bsky.social")
            runBlocking { state.post() }
        }
        val result = state.results.single()
        assertIs<PostResult.Success>(result)
        assertEquals("", state.text)
    }

    @Test
    fun composeWithImagesAndAltText() {
        val manager = AccountManager(InMemoryAccountRepository(), InMemoryCredentialStore())
        manager.add(BlueskyAccount("alice.bsky.social"), "pw")
        manager.add(MastodonAccount("https://social.example", "alice"), "tok")
        val state = AppState(manager, initialText = "Rathausplatz heute früh #Diepholz", http = createHttpClient(engine))
        runBlocking {
            state.addImages(listOf(PickedImage(withExifOrientation(testImage(1600, 1200), 6), "foto.jpg"), PickedImage(testImage(800, 600, noise = true))))
        }
        assertEquals(2, state.images.size)
        state.setAltText(state.images[0].id, "Leerer Rathausplatz im Morgennebel, links das alte Rathaus")

        scene(state, "4-bilder-alt-text") {}
        assertEquals(1200, state.images[0].width) // hochkant gedreht

        scene(state, "5-bilder-gepostet") {
            state.setAltText(state.images[1].id, "Buntes Pixelrauschen")
            runBlocking { state.updateChecks(); state.post() }
        }
        assertTrue(state.results.all { it is PostResult.Success }, state.results.toString())
        assertTrue(state.images.isEmpty())
    }

    @Test
    fun emptyStartShowsAccounts() {
        val manager = AccountManager(InMemoryAccountRepository(), InMemoryCredentialStore())
        val state = AppState(manager, http = createHttpClient(engine))
        scene(state, "3-konten-leer")
        assertTrue(state.accounts.isEmpty())
    }

    @Test
    fun groupsComeFirstAndSelectTheirAccounts() {
        val manager = AccountManager(InMemoryAccountRepository(), InMemoryCredentialStore())
        val names = listOf("verein", "privat", "ortsgruppe")
        names.forEach { n ->
            manager.add(BlueskyAccount("$n.example.org"), "pw")
            manager.add(MastodonAccount("https://social.example", n), "tok")
        }
        manager.saveGroup(AccountGroup("g1", "Verein", listOf("bluesky:verein.example.org", "mastodon:verein@social.example")))
        manager.saveGroup(AccountGroup("g2", "Privat", listOf("bluesky:privat.example.org", "mastodon:privat@social.example")))
        val state = AppState(manager, initialText = "Treffen am Samstag um 10 Uhr", http = createHttpClient(engine))

        scene(state, "6-gruppen-verfassen") {
            state.toggleGroup(state.groups.first { it.name == "Verein" })
        }
        assertEquals(setOf("bluesky:verein.example.org", "mastodon:verein@social.example"), state.selected)
        assertTrue(state.canPost)

        // Zweite Gruppe dazu, dann die erste wieder abwaehlen.
        state.toggleGroup(state.groups.first { it.name == "Privat" })
        assertEquals(4, state.selected.size)
        state.toggleGroup(state.groups.first { it.name == "Verein" })
        assertEquals(setOf("bluesky:privat.example.org", "mastodon:privat@social.example"), state.selected)

        scene(state, "7-gruppen-konten", content = { AppContent(state, initialTab = AppTab.ACCOUNTS, dark = true) })
        for (dark in listOf(true, false)) {
            val mode = if (dark) "dunkel" else "hell"
            scene(state, "11-farben-verfassen-$mode", content = { AppContent(state, dark = dark) })
            scene(state, "12-farben-konten-$mode", content = { AppContent(state, initialTab = AppTab.ACCOUNTS, dark = dark) })
        }
        runBlocking { state.saveGroup(null, "Ortsgruppe", listOf("bluesky:ortsgruppe.example.org", "mastodon:ortsgruppe@social.example")) }
        assertEquals(listOf("Verein", "Privat", "Ortsgruppe"), state.groups.map { it.name })
        runBlocking { state.remove(state.accounts.first { it.id == "mastodon:ortsgruppe@social.example" }) }
        assertEquals(listOf("bluesky:ortsgruppe.example.org"), state.groups.last().accountIds)
    }

    @Test
    fun archiveKeepsPostsAndReopensThemAsDraft() {
        val manager = AccountManager(InMemoryAccountRepository(), InMemoryCredentialStore())
        manager.add(BlueskyAccount("alice.bsky.social"), "pw")
        manager.add(MastodonAccount("https://social.example", "alice"), "tok")
        val state = AppState(manager, http = createHttpClient(engine))
        runBlocking {
            state.load()
            state.loadArchive()
            state.text = "Nur fuer Mastodon"
            state.toggle("bluesky:alice.bsky.social")
            state.post()
            state.toggle("bluesky:alice.bsky.social")
            state.toggle("mastodon:alice@social.example")
            state.text = "Rathausplatz heute früh #Diepholz"
            state.language = "nds"
            state.addImages(listOf(PickedImage(testImage(800, 600), "foto.jpg")))
            state.setAltText(state.images[0].id, "Leerer Platz")
            state.post()
        }
        assertEquals(listOf("Rathausplatz heute früh #Diepholz", "Nur fuer Mastodon"), state.archive.map { it.text })

        scene(state, "13-farben-archiv-hell", content = { AppContent(state, initialTab = AppTab.ARCHIVE, dark = false) })
        scene(state, "8-archiv", width = 360, content = { AppContent(state, initialTab = AppTab.ARCHIVE) })
        scene(state, "9-optionen", width = 411, content = { AppContent(state, initialTab = AppTab.OPTIONS) })

        // Uebernehmen fuellt den Entwurf, postet aber nicht.
        state.text = ""
        state.language = "de"
        runBlocking { assertTrue(state.reuse(state.archive[0])) }
        assertEquals("Rathausplatz heute früh #Diepholz", state.text)
        assertEquals("nds", state.language)
        assertEquals("Leerer Platz", state.images.single().altText)
        assertEquals(setOf("bluesky:alice.bsky.social"), state.selected)
        assertTrue(state.results.isEmpty())
        assertEquals(2, state.archive.size)
        scene(state, "10-aus-archiv", width = 411)

        runBlocking { state.setArchiveSize(1) }
        assertEquals(listOf("Rathausplatz heute früh #Diepholz"), state.archive.map { it.text })
        runBlocking { state.setArchiveSize(0); state.post() }
        assertTrue(state.results.single() is PostResult.Success)
        assertTrue(state.archive.isEmpty())
    }

    @Test
    fun longTextBecomesThread() {
        val manager = AccountManager(InMemoryAccountRepository(), InMemoryCredentialStore())
        manager.add(BlueskyAccount("alice.bsky.social"), "pw")
        manager.add(MastodonAccount("https://social.example", "alice"), "tok")
        val absatz = "Heute im Rat: Der Haushalt für das kommende Jahr wurde beraten. Es gab viele Fragen zu den Investitionen in Schulen und Radwege. "
        val text = absatz.repeat(3).trim() + "\n\nMehr dazu auf https://example.org/rat/haushalt #Diepholz"
        val state = AppState(manager, initialText = text, http = createHttpClient(engine))

        scene(state, "14-thread-verfassen")
        assertEquals(2, state.threads.getValue("bluesky:alice.bsky.social").size)
        assertTrue("mastodon:alice@social.example" !in state.threads)
        assertTrue(state.canPost)

        runBlocking { state.setSplitThreads(false); state.updateChecks() }
        assertEquals(false, state.canPost)
        runBlocking { state.setSplitThreads(true); state.updateChecks() }

        scene(state, "15-thread-gepostet") { runBlocking { state.post() } }
        val bsky = state.results.first { it.account.id == "bluesky:alice.bsky.social" }
        assertIs<PostResult.Success>(bsky)
        assertEquals(2, bsky.parts)
        assertEquals(2, state.archive.single().results.first { it.accountId == "bluesky:alice.bsky.social" }.parts)
    }
}
