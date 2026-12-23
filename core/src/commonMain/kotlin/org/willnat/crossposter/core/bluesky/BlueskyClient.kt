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
import io.ktor.http.content.ByteArrayContent
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.willnat.crossposter.core.ApiException
import org.willnat.crossposter.core.BlueskyAccount
import org.willnat.crossposter.core.CrossposterJson
import org.willnat.crossposter.core.ImageAttachment
import org.willnat.crossposter.core.LengthCheck
import org.willnat.crossposter.core.Network
import org.willnat.crossposter.core.Post
import org.willnat.crossposter.core.PostRef
import org.willnat.crossposter.core.PostTarget
import org.willnat.crossposter.core.ReplyTo
import org.willnat.crossposter.core.media.ImageInfo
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

    override suspend fun checkImages(images: List<ImageAttachment>): List<String> = buildList {
        if (images.size > MAX_IMAGES) add("Bluesky erlaubt höchstens $MAX_IMAGES Bilder.")
        images.forEachIndexed { i, img ->
            if (img.bytes.size > MAX_IMAGE_BYTES) {
                add("Bild ${i + 1} ist zu groß für Bluesky (${img.bytes.size / 1000} kB, höchstens ${MAX_IMAGE_BYTES / 1000} kB).")
            }
            if (img.mimeType !in SUPPORTED_TYPES) add("Bild ${i + 1}: Format ${img.mimeType} geht bei Bluesky nicht.")
            if (graphemeCount(img.altText) > MAX_ALT_GRAPHEMES) add("Alt-Text von Bild ${i + 1} ist länger als $MAX_ALT_GRAPHEMES Zeichen.")
        }
    }

    override suspend fun publish(post: Post, replyTo: ReplyTo?): PostRef {
        val embed = if (post.images.isEmpty()) null else ImagesEmbed(post.images.map { img ->
            val size = img.width?.let { w -> img.height?.let { h -> AspectRatio(w, h) } }
                ?: ImageInfo.size(img.bytes)?.let { AspectRatio(it.width, it.height) }
            EmbedImage(alt = img.altText, image = uploadBlob(img), aspectRatio = size)
        })
        val record = PostRecord(
            text = post.text,
            createdAt = currentTimestampIso(),
            facets = buildFacets(post.text, ::resolveHandle).ifEmpty { null },
            langs = post.language?.let { listOf(it) },
            embed = embed,
            reply = replyTo?.let { ReplyRef(strongRef(it.root), strongRef(it.parent)) },
        )
        val (s, resp) = withSession { s ->
            http.post("$base/xrpc/com.atproto.repo.createRecord") {
                bearerAuth(s.accessJwt)
                contentType(ContentType.Application.Json)
                setBody(CreateRecordRequest(repo = s.did, collection = "app.bsky.feed.post", record = record))
            }
        }
        if (!resp.status.isSuccess()) throw apiError(resp, "Beitrag fehlgeschlagen")
        val created = resp.body<CreateRecordResponse>()
        return PostRef(webUrl(s.handle, created.uri), created.uri, created.cid)
    }

    private fun strongRef(ref: PostRef) = StrongRef(ref.id, ref.cid ?: error("Bluesky-Verweis ohne CID"))

    private suspend fun uploadBlob(img: ImageAttachment) = withSession { s ->
        http.post("$base/xrpc/com.atproto.repo.uploadBlob") {
            bearerAuth(s.accessJwt)
            setBody(ByteArrayContent(img.bytes, ContentType.parse(img.mimeType)))
        }
    }.second.let { resp ->
        if (!resp.status.isSuccess()) throw apiError(resp, "Bild-Upload fehlgeschlagen")
        resp.body<UploadBlobResponse>().blob
    }

    /** Fuehrt [request] mit der Sitzung aus; ist sie abgelaufen, einmal neu anmelden und wiederholen. */
    private suspend fun withSession(request: suspend (BlueskySession) -> HttpResponse): Pair<BlueskySession, HttpResponse> {
        var s = currentSession()
        var resp = request(s)
        if (isExpired(resp)) {
            sessionLock.withLock { if (session === s) session = null }
            s = currentSession()
            resp = request(s)
        }
        return s to resp
    }

    /** Loest ein Handle zur DID auf; null, wenn es das Handle nicht gibt. */
    suspend fun resolveHandle(handle: String): String? {
        val resp = http.get("$base/xrpc/com.atproto.identity.resolveHandle") { parameter("handle", handle) }
        return if (resp.status.isSuccess()) resp.body<ResolveHandleResponse>().did else null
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
        const val MAX_IMAGES = 4
        /** Grenze aus dem Lexikon app.bsky.embed.images. */
        const val MAX_IMAGE_BYTES = 1_000_000
        const val MAX_ALT_GRAPHEMES = 2000
        val SUPPORTED_TYPES = setOf("image/jpeg", "image/png", "image/webp", "image/gif")

        /** at://did/app.bsky.feed.post/rkey -> https://bsky.app/profile/handle/post/rkey */
        fun webUrl(handle: String, atUri: String) =
            "https://bsky.app/profile/$handle/post/${atUri.substringAfterLast('/')}"
    }
}
