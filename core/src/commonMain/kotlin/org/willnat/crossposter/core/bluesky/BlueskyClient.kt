package org.willnat.crossposter.core.bluesky

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.willnat.crossposter.core.ApiException
import org.willnat.crossposter.core.BlueskyAccount
import org.willnat.crossposter.core.CrossposterJson
import org.willnat.crossposter.core.LengthCheck
import org.willnat.crossposter.core.Network
import org.willnat.crossposter.core.Post
import org.willnat.crossposter.core.PostTarget
import org.willnat.crossposter.core.text.currentTimestampIso
import org.willnat.crossposter.core.text.graphemeCount

/** Bluesky ueber App-Passwort: createSession, dann createRecord. */
class BlueskyClient(
    private val http: HttpClient,
    override val account: BlueskyAccount,
    private val appPassword: String,
) : PostTarget {

    private val base = account.pdsUrl.trimEnd('/')
    private val sessionLock = Mutex()
    private var session: BlueskySession? = null

    suspend fun login(): BlueskySession {
        val resp = http.post("$base/xrpc/com.atproto.server.createSession") {
            contentType(ContentType.Application.Json)
            setBody(CreateSessionRequest(account.handle, appPassword))
        }
        if (!resp.status.isSuccess()) throw apiError(resp, "Anmeldung fehlgeschlagen")
        return resp.body<BlueskySession>().also { session = it }
    }

    private suspend fun currentSession(): BlueskySession = sessionLock.withLock { session ?: login() }

    override suspend fun checkLength(text: String) = LengthCheck(graphemeCount(text), MAX_GRAPHEMES)

    override suspend fun post(post: Post): String {
        val record = PostRecord(
            text = post.text,
            createdAt = currentTimestampIso(),
            facets = buildFacets(post.text, ::resolveHandle).ifEmpty { null },
            langs = post.language?.let { listOf(it) },
        )
        var s = currentSession()
        var resp = createRecord(s, record)
        if (isExpired(resp)) {
            sessionLock.withLock { session = null }
            s = currentSession()
            resp = createRecord(s, record)
        }
        if (!resp.status.isSuccess()) throw apiError(resp, "Beitrag fehlgeschlagen")
        val created = resp.body<CreateRecordResponse>()
        return webUrl(s.handle, created.uri)
    }

    /** Loest ein Handle zur DID auf; null, wenn es das Handle nicht gibt. */
    suspend fun resolveHandle(handle: String): String? {
        val resp = http.get("$base/xrpc/com.atproto.identity.resolveHandle") { parameter("handle", handle) }
        return if (resp.status.isSuccess()) resp.body<ResolveHandleResponse>().did else null
    }

    private suspend fun createRecord(s: BlueskySession, record: PostRecord): HttpResponse =
        http.post("$base/xrpc/com.atproto.repo.createRecord") {
            bearerAuth(s.accessJwt)
            contentType(ContentType.Application.Json)
            setBody(CreateRecordRequest(repo = s.did, collection = "app.bsky.feed.post", record = record))
        }

    private suspend fun isExpired(resp: HttpResponse): Boolean {
        if (resp.status == HttpStatusCode.Unauthorized) return true
        if (resp.status != HttpStatusCode.BadRequest) return false
        return parseError(resp.bodyAsText()).error == "ExpiredToken"
    }

    private suspend fun apiError(resp: HttpResponse, prefix: String): ApiException {
        val err = parseError(resp.bodyAsText())
        val detail = listOfNotNull(err.error, err.message).joinToString(": ").ifEmpty { resp.status.description }
        return ApiException(Network.BLUESKY, resp.status.value, "$prefix (${resp.status.value}): $detail")
    }

    private fun parseError(body: String): XrpcError =
        runCatching { CrossposterJson.decodeFromString<XrpcError>(body) }.getOrDefault(XrpcError())

    companion object {
        const val MAX_GRAPHEMES = 300

        /** at://did/app.bsky.feed.post/rkey -> https://bsky.app/profile/handle/post/rkey */
        fun webUrl(handle: String, atUri: String) =
            "https://bsky.app/profile/$handle/post/${atUri.substringAfterLast('/')}"
    }
}
