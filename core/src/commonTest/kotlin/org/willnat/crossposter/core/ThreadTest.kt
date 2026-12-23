package org.willnat.crossposter.core

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.willnat.crossposter.core.bluesky.BlueskyClient
import org.willnat.crossposter.core.mastodon.MastodonClient
import org.willnat.crossposter.core.mastodon.MastodonText
import org.willnat.crossposter.core.text.ThreadSplitter
import org.willnat.crossposter.core.text.graphemeCount
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ThreadSplitterTest {
    private suspend fun split(text: String, limit: Int) = ThreadSplitter.split(text) { graphemeCount(it) <= limit }

    @Test
    fun shortTextStaysOnePartWithoutNumber() = runTest {
        assertEquals(listOf("Kurz und gut."), split("  Kurz und gut. ", 300))
    }

    @Test
    fun longTextGetsNumberedPartsWithinLimit() = runTest {
        val text = (1..60).joinToString(" ") { "Wort$it" }
        val parts = split(text, 100)
        assertTrue(parts.size > 1)
        parts.forEachIndexed { i, p ->
            assertTrue(graphemeCount(p) <= 100, "Teil ${i + 1} zu lang: ${graphemeCount(p)}")
            assertTrue(p.endsWith("\n\n${i + 1}/${parts.size}"), p)
        }
        // Nichts geht verloren, nichts wird mitten im Wort getrennt.
        val joined = parts.joinToString(" ") { it.substringBeforeLast("\n\n") }
        assertEquals(text, joined)
    }

    @Test
    fun prefersParagraphAndSentenceBreaks() = runTest {
        val first = "Erster Absatz mit etwas Text darin."
        val second = "Zweiter Absatz, der auch noch ein paar Wörter mehr hat als nötig. Und ein zweiter Satz hinterher."
        val parts = split("$first\n\n$second", 120)
        assertEquals("$first\n\n1/2", parts[0])
        assertTrue(parts[1].startsWith("Zweiter Absatz"))

        val first2 = "Der erste Satz ist hier schon recht lang und fertig."
        val sentences = "$first2 Satz zwei geht immer weiter bis es nicht mehr passt in den Beitrag"
        assertEquals("$first2\n\n1/2", split(sentences, 80)[0])
    }

    @Test
    fun linksAndTagsAreNeverCut() = runTest {
        val link = "https://example.org/" + "a".repeat(40)
        val text = (1..8).joinToString(" ") { "Text $it $link #Tag$it" }
        val parts = split(text, 120)
        parts.forEach { p ->
            Regex("https://\\S+").findAll(p).forEach { assertEquals(link, it.value) }
        }
    }

    @Test
    fun numberingAdaptsToTwoDigitCounts() = runTest {
        val parts = split((1..150).joinToString(" ") { "w$it" }, 60)
        assertTrue(parts.size >= 10)
        assertTrue(parts.all { graphemeCount(it) <= 60 })
        assertTrue(parts.last().endsWith("${parts.size}/${parts.size}"))
    }

    @Test
    fun overlongWordIsCutHardAndTooManyPartsFail() = runTest {
        val parts = split("x".repeat(250), 100)
        assertEquals(3, parts.size)
        assertEquals("x".repeat(250), parts.joinToString("") { it.substringBeforeLast("\n\n") })
        assertFailsWith<IllegalArgumentException> { split("x".repeat(5000), 100) }
    }

    @Test
    fun mastodonCountingIsUsed() = runTest {
        // Links zaehlen bei Mastodon pauschal 23 Zeichen: lange Links passen dort in weniger Teile.
        val link = "https://example.org/" + "a".repeat(200)
        val text = "Lesetipp $link und noch $link"
        val mastodon = ThreadSplitter.split(text) { MastodonText.count(it, 23) <= 500 }
        assertEquals(listOf(text), mastodon)
        assertTrue(split(text, 300).size > 1)
    }
}

class ThreadPostingTest {
    private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")
    private fun HttpRequestData.bodyJson(): JsonObject =
        Json.parseToJsonElement((body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject

    private val longText = (1..80).joinToString(" ") { "Wort$it" }

    @Test
    fun blueskyThreadRepliesToRootAndParent() = runTest {
        val records = mutableListOf<JsonObject>()
        val engine = MockEngine { req ->
            when (req.url.encodedPath) {
                "/xrpc/com.atproto.server.createSession" ->
                    respond("""{"did":"did:plc:me","handle":"me.bsky.social","accessJwt":"A","refreshJwt":"R"}""", headers = jsonHeaders)
                "/xrpc/com.atproto.repo.createRecord" -> {
                    records += req.bodyJson()["record"]!!.jsonObject
                    val n = records.size
                    respond("""{"uri":"at://did:plc:me/app.bsky.feed.post/p$n","cid":"c$n"}""", headers = jsonHeaders)
                }
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val client = BlueskyClient(createHttpClient(engine), BlueskyAccount("me.bsky.social"), "pw")

        val r = Crossposter(listOf(client)).post(Post(longText, language = "de", splitIntoThread = true)).single()

        assertIs<PostResult.Success>(r)
        assertEquals(2, r.parts)
        assertEquals("https://bsky.app/profile/me.bsky.social/post/p1", r.url)
        assertNull(records[0]["reply"])
        assertTrue(records[0]["text"]!!.jsonPrimitive.content.endsWith("\n\n1/2"))
        val reply = records[1]["reply"]!!.jsonObject
        assertEquals("at://did:plc:me/app.bsky.feed.post/p1", reply["root"]!!.jsonObject["uri"]!!.jsonPrimitive.content)
        assertEquals("c1", reply["parent"]!!.jsonObject["cid"]!!.jsonPrimitive.content)
    }

    @Test
    fun mastodonThreadAndPartialFailure() = runTest {
        val statuses = mutableListOf<JsonObject>()
        val engine = MockEngine { req ->
            when (req.url.encodedPath) {
                "/api/v2/instance" -> respond("""{"configuration":{"statuses":{"max_characters":200}}}""", headers = jsonHeaders)
                "/api/v1/statuses" -> {
                    statuses += req.bodyJson()
                    val n = statuses.size
                    if (n == 3) respond("""{"error":"Zu schnell"}""", HttpStatusCode.TooManyRequests, jsonHeaders)
                    else respond("""{"id":"s$n","uri":"u$n","url":"https://social.example/@me/s$n"}""", headers = jsonHeaders)
                }
                else -> respond("{}", HttpStatusCode.NotFound, jsonHeaders)
            }
        }
        val client = MastodonClient(createHttpClient(engine), MastodonAccount("https://social.example", "me"), "tok")
        val text = (1..120).joinToString(" ") { "Wort$it" }

        val r = Crossposter(listOf(client)).post(Post(text, splitIntoThread = true)).single()

        assertIs<PostResult.Failure>(r)
        assertEquals("https://social.example/@me/s1", r.url)
        assertTrue(r.message.startsWith("Teil 3/"), r.message)
        assertNull(statuses[0]["in_reply_to_id"])
        assertEquals("s1", statuses[1]["in_reply_to_id"]!!.jsonPrimitive.content)
        assertEquals("s2", statuses[2]["in_reply_to_id"]!!.jsonPrimitive.content)
    }

    @Test
    fun withoutThreadOptionTooLongIsStillRejected() = runTest {
        val engine = MockEngine { error("darf nicht posten") }
        val client = BlueskyClient(createHttpClient(engine), BlueskyAccount("me.bsky.social"), "pw")
        val r = Crossposter(listOf(client)).post(Post(longText)).single()
        assertIs<PostResult.Failure>(r)
        assertTrue(r.message.startsWith("Text zu lang"))
    }
}
