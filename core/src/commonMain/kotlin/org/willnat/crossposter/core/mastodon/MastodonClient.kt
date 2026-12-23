package org.willnat.crossposter.core.mastodon

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.forms.formData
import io.ktor.client.request.forms.submitFormWithBinaryData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.willnat.crossposter.core.ApiException
import org.willnat.crossposter.core.CrossposterJson
import org.willnat.crossposter.core.ImageAttachment
import org.willnat.crossposter.core.LengthCheck
import org.willnat.crossposter.core.MastodonAccount
import org.willnat.crossposter.core.Network
import org.willnat.crossposter.core.Post
import org.willnat.crossposter.core.PostRef
import org.willnat.crossposter.core.PostTarget
import org.willnat.crossposter.core.ReplyTo
import org.willnat.crossposter.core.text.graphemeCount
import kotlin.uuid.Uuid

/** Mastodon ueber Access-Token: Limit aus /api/v2/instance, Beitrag ueber POST /api/v1/statuses. */
class MastodonClient(
    private val http: HttpClient,
    override val account: MastodonAccount,
    private val accessToken: String,
) : PostTarget {

    private val base = account.instanceUrl.trimEnd('/')
    private val limitsLock = Mutex()
    private var limits: InstanceLimits? = null

    /** Limits der Instanz, einmal geladen und dann zwischengespeichert. */
    suspend fun instanceLimits(): InstanceLimits = limitsLock.withLock {
        limits ?: fetchLimits().also { limits = it }
    }

    /** Zeichenlimit der Instanz. */
    suspend fun statusLimits(): StatusLimits = instanceLimits().statuses

    private suspend fun fetchLimits(): InstanceLimits {
        val v2 = http.get("$base/api/v2/instance")
        if (v2.status.isSuccess()) {
            runCatching { v2.body<InstanceV2>().configuration }.getOrNull()?.let { c ->
                if (c.statuses != null) return InstanceLimits(c.statuses, c.mediaAttachments ?: MediaLimits())
            }
        }
        val v1 = http.get("$base/api/v1/instance")
        if (v1.status.isSuccess()) {
            runCatching { v1.body<InstanceV1>().maxTootChars }.getOrNull()?.let {
                return InstanceLimits(StatusLimits(maxCharacters = it))
            }
        }
        return InstanceLimits()
    }

    override suspend fun checkLength(text: String): LengthCheck {
        val l = statusLimits()
        return LengthCheck(MastodonText.count(text, l.charactersReservedPerUrl), l.maxCharacters)
    }

    override suspend fun checkImages(images: List<ImageAttachment>): List<String> {
        val l = instanceLimits()
        val max = l.statuses.maxMediaAttachments
        return buildList {
            if (images.size > max) add("$host erlaubt höchstens $max Bilder.")
            images.forEachIndexed { i, img ->
                if (img.bytes.size > l.media.imageSizeLimit) add("Bild ${i + 1} ist zu groß für $host.")
                val types = l.media.supportedMimeTypes
                if (types != null && img.mimeType !in types) add("Bild ${i + 1}: Format ${img.mimeType} geht bei $host nicht.")
                if (graphemeCount(img.altText) > l.media.descriptionLimit) {
                    add("Alt-Text von Bild ${i + 1} ist länger als ${l.media.descriptionLimit} Zeichen.")
                }
            }
        }
    }

    override suspend fun publish(post: Post, replyTo: ReplyTo?): PostRef {
        val mediaIds = post.images.mapIndexed { i, img -> uploadMedia(img, "bild${i + 1}") }
        val resp = http.post("$base/api/v1/statuses") {
            bearerAuth(accessToken)
            header("Idempotency-Key", Uuid.random().toString())
            contentType(ContentType.Application.Json)
            setBody(
                StatusRequest(
                    status = post.text,
                    language = post.language,
                    mediaIds = mediaIds.ifEmpty { null },
                    inReplyToId = replyTo?.parent?.id,
                ),
            )
        }
        if (!resp.status.isSuccess()) throw apiError(resp, "Beitrag fehlgeschlagen")
        val status = resp.body<StatusResponse>()
        return PostRef(status.url ?: status.uri, status.id)
    }

    /** Laedt ein Bild hoch und wartet, bis der Server es verarbeitet hat. Liefert die Medien-ID. */
    private suspend fun uploadMedia(img: ImageAttachment, name: String): String {
        val ext = img.mimeType.substringAfter('/').replace("jpeg", "jpg")
        val resp = http.submitFormWithBinaryData(
            url = "$base/api/v2/media",
            formData = formData {
                append("file", img.bytes, Headers.build {
                    append(HttpHeaders.ContentType, img.mimeType)
                    append(HttpHeaders.ContentDisposition, "filename=\"$name.$ext\"")
                })
                if (img.altText.isNotBlank()) append("description", img.altText)
            },
        ) { bearerAuth(accessToken) }
        if (!resp.status.isSuccess()) throw apiError(resp, "Bild-Upload fehlgeschlagen")
        var media = resp.body<MediaAttachment>()
        var waited = 0L
        while (media.url == null) {
            if (waited >= MEDIA_TIMEOUT_MS) throw ApiException(Network.MASTODON, null, "Bild wird von $host nicht fertig verarbeitet.")
            delay(MEDIA_POLL_MS)
            waited += MEDIA_POLL_MS
            val poll = http.get("$base/api/v1/media/${media.id}") { bearerAuth(accessToken) }
            when {
                poll.status.value == 206 -> continue
                !poll.status.isSuccess() -> throw apiError(poll, "Bild-Verarbeitung fehlgeschlagen")
                else -> media = poll.body()
            }
        }
        return media.id
    }

    private val host get() = base.substringAfter("://")

    suspend fun verifyCredentials(): MastodonCredentialAccount =
        MastodonAuth.verifyCredentials(http, base, accessToken)

    companion object {
        private const val MEDIA_POLL_MS = 1000L
        private const val MEDIA_TIMEOUT_MS = 60_000L

        internal suspend fun apiError(resp: HttpResponse, prefix: String): ApiException {
            val body = resp.bodyAsText()
            val msg = runCatching { CrossposterJson.decodeFromString<MastodonError>(body).error }.getOrNull()
                ?: resp.status.description
            return ApiException(Network.MASTODON, resp.status.value, "$prefix (${resp.status.value}): $msg")
        }
    }
}
