package org.willnat.crossposter.core

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.willnat.crossposter.core.bluesky.BlueskyClient
import org.willnat.crossposter.core.mastodon.MastodonAuth
import org.willnat.crossposter.core.mastodon.MastodonClient
import org.willnat.crossposter.core.storage.AccountManager
import org.willnat.crossposter.core.storage.InMemoryAccountRepository
import org.willnat.crossposter.core.storage.InMemoryCredentialStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private val jsonHeaders = headersOf(HttpHeaders.ContentType, "application/json")

private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK): HttpResponseData =
    respond(body, status, jsonHeaders)

private fun HttpRequestData.bodyJson(): JsonObject =
    Json.parseToJsonElement((body as OutgoingContent.ByteArrayContent).bytes().decodeToString()).jsonObject

class BlueskyClientTest {
    private val account = BlueskyAccount("me.bsky.social")
    private val session = """{"did":"did:plc:me","handle":"me.bsky.social","accessJwt":"A1","refreshJwt":"R1"}"""

    @Test
    fun postsRecordWithFacetsAndLanguage() = runTest {
        val requests = mutableListOf<HttpRequestData>()
        val engine = MockEngine { req ->
            requests += req
            when (req.url.encodedPath) {
                "/xrpc/com.atproto.server.createSession" -> json(session)
                "/xrpc/com.atproto.repo.createRecord" -> json("""{"uri":"at://did:plc:me/app.bsky.feed.post/3kabc","cid":"x"}""")
                else -> json("{}", HttpStatusCode.NotFound)
            }
        }
        val client = BlueskyClient(createHttpClient(engine), account, "app-pass")

        val url = client.post(Post("Neu: https://example.com #Test", language = "de"))

        assertEquals("https://bsky.app/profile/me.bsky.social/post/3kabc", url)
        val login = requests.first().bodyJson()
        assertEquals("me.bsky.social", login["identifier"]!!.jsonPrimitive.content)
        assertEquals("app-pass", login["password"]!!.jsonPrimitive.content)

        val create = requests.last()
        assertEquals("Bearer A1", create.headers[HttpHeaders.Authorization])
        val body = create.bodyJson()
        assertEquals("did:plc:me", body["repo"]!!.jsonPrimitive.content)
        val record = body["record"]!!.jsonObject
        assertEquals("app.bsky.feed.post", record["\$type"]!!.jsonPrimitive.content)
        assertEquals("de", record["langs"]!!.jsonArray.single().jsonPrimitive.content)
        val facets = record["facets"]!!.jsonArray
        assertEquals(2, facets.size)
        val feature = facets[0].jsonObject["features"]!!.jsonArray[0].jsonObject
        assertEquals("app.bsky.richtext.facet#link", feature["\$type"]!!.jsonPrimitive.content)
        assertTrue(record["createdAt"]!!.jsonPrimitive.content.endsWith("Z"))
    }

    @Test
    fun reloginOnExpiredToken() = runTest {
        var logins = 0
        var creates = 0
        val engine = MockEngine { req ->
            when (req.url.encodedPath) {
                "/xrpc/com.atproto.server.createSession" -> { logins++; json(session) }
                else -> {
                    creates++
                    if (creates == 2) json("""{"error":"ExpiredToken","message":"Token has expired"}""", HttpStatusCode.BadRequest)
                    else json("""{"uri":"at://did:plc:me/app.bsky.feed.post/r$creates","cid":"x"}""")
                }
            }
        }
        val client = BlueskyClient(createHttpClient(engine), account, "pw")
        client.post(Post("eins"))
        val url = client.post(Post("zwei"))
        assertEquals(2, logins)
        assertTrue(url.endsWith("/r3"))
    }

    @Test
    fun wrongPasswordGivesReadableError() = runTest {
        val engine = MockEngine {
            json("""{"error":"AuthenticationRequired","message":"Invalid identifier or password"}""", HttpStatusCode.Unauthorized)
        }
        val e = assertFailsWith<ApiException> { BlueskyClient(createHttpClient(engine), account, "x").post(Post("hi")) }
        assertEquals(401, e.status)
        assertTrue("Invalid identifier or password" in e.message!!)
    }
}

class MastodonClientTest {
    private val account = MastodonAccount("https://social.example", "me")

    @Test
    fun readsLimitFromInstanceV2() = runTest {
        val engine = MockEngine {
            json("""{"configuration":{"statuses":{"max_characters":1000,"characters_reserved_per_url":23}}}""")
        }
        val check = MastodonClient(createHttpClient(engine), account, "tok").checkLength("x".repeat(999))
        assertEquals(LengthCheck(999, 1000), check)
    }

    @Test
    fun fallsBackToV1Limit() = runTest {
        val engine = MockEngine { req ->
            if (req.url.encodedPath == "/api/v2/instance") json("{}", HttpStatusCode.NotFound)
            else json("""{"max_toot_chars":5000}""")
        }
        assertEquals(5000, MastodonClient(createHttpClient(engine), account, "tok").statusLimits().maxCharacters)
    }

    @Test
    fun postsStatusWithTokenAndIdempotencyKey() = runTest {
        var request: HttpRequestData? = null
        val engine = MockEngine { req ->
            request = req
            json("""{"id":"1","uri":"https://social.example/users/me/statuses/1","url":"https://social.example/@me/1"}""")
        }
        val url = MastodonClient(createHttpClient(engine), account, "tok").post(Post("Hallo", language = "de"))

        assertEquals("https://social.example/@me/1", url)
        val req = assertNotNull(request)
        assertEquals("/api/v1/statuses", req.url.encodedPath)
        assertEquals("Bearer tok", req.headers[HttpHeaders.Authorization])
        assertNotNull(req.headers["Idempotency-Key"])
        val body = req.bodyJson()
        assertEquals("Hallo", body["status"]!!.jsonPrimitive.content)
        assertEquals("de", body["language"]!!.jsonPrimitive.content)
        assertEquals("public", body["visibility"]!!.jsonPrimitive.content)
    }

    @Test
    fun normalizesInstanceUrls() {
        assertEquals("https://mastodon.social", MastodonAuth.normalizeInstanceUrl("mastodon.social"))
        assertEquals("https://mastodon.social", MastodonAuth.normalizeInstanceUrl(" https://mastodon.social/ "))
        assertEquals("http://localhost.test:3000", MastodonAuth.normalizeInstanceUrl("http://localhost.test:3000"))
    }

    @Test
    fun authorizationUrlUsesOutOfBandRedirect() {
        val url = MastodonAuth.authorizationUrl("https://social.example", org.willnat.crossposter.core.mastodon.AppRegistration("cid", "sec"))
        assertTrue(url.startsWith("https://social.example/oauth/authorize?"))
        assertTrue("client_id=cid" in url)
        assertTrue("redirect_uri=urn%3Aietf%3Awg%3Aoauth%3A2.0%3Aoob" in url)
    }
}

class CrossposterTest {

    @Test
    fun oneFailureDoesNotStopOthers() = runTest {
        val engine = MockEngine { req ->
            when (req.url.host) {
                "bsky.social" -> json("""{"error":"RateLimitExceeded"}""", HttpStatusCode.TooManyRequests)
                else -> when (req.url.encodedPath) {
                    "/api/v2/instance" -> json("""{"configuration":{"statuses":{"max_characters":500}}}""")
                    else -> json("""{"id":"1","uri":"u","url":"https://social.example/@me/1"}""")
                }
            }
        }
        val manager = AccountManager(InMemoryAccountRepository(), InMemoryCredentialStore())
        manager.add(BlueskyAccount("me.bsky.social"), "pw")
        manager.add(MastodonAccount("https://social.example", "me"), "tok")

        val results = Crossposter(manager.targets(createHttpClient(engine))).post(Post("Hallo"))

        assertIs<PostResult.Failure>(results[0])
        assertTrue("429" in (results[0] as PostResult.Failure).message)
        assertEquals("https://social.example/@me/1", (results[1] as PostResult.Success).url)
    }

    @Test
    fun tooLongTextIsRejectedPerNetwork() = runTest {
        val engine = MockEngine { req ->
            when (req.url.encodedPath) {
                "/api/v2/instance" -> json("""{"configuration":{"statuses":{"max_characters":500}}}""")
                "/xrpc/com.atproto.server.createSession" -> error("Bluesky darf nicht angefragt werden")
                else -> json("""{"id":"1","uri":"u","url":"https://social.example/@me/1"}""")
            }
        }
        val manager = AccountManager(InMemoryAccountRepository(), InMemoryCredentialStore())
        manager.add(BlueskyAccount("me.bsky.social"), "pw")
        manager.add(MastodonAccount("https://social.example", "me"), "tok")

        val results = Crossposter(manager.targets(createHttpClient(engine))).post(Post("a".repeat(400)))

        assertEquals("Text zu lang: 400/300 Zeichen", (results[0] as PostResult.Failure).message)
        assertIs<PostResult.Success>(results[1])
    }

    @Test
    fun accountsSerializeWithoutSecrets() {
        val accounts: List<Account> = listOf(BlueskyAccount("me.bsky.social"), MastodonAccount("https://social.example", "me"))
        val encoded = CrossposterJson.encodeToString(kotlinx.serialization.builtins.ListSerializer(Account.serializer()), accounts)
        assertEquals(accounts, CrossposterJson.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Account.serializer()), encoded))
        assertEquals("mastodon:me@social.example", accounts[1].id)
    }
}
