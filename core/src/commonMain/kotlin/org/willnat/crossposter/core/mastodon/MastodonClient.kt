package org.willnat.crossposter.core.mastodon

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.willnat.crossposter.core.ApiException
import org.willnat.crossposter.core.CrossposterJson
import org.willnat.crossposter.core.LengthCheck
import org.willnat.crossposter.core.MastodonAccount
import org.willnat.crossposter.core.Network
import org.willnat.crossposter.core.Post
import org.willnat.crossposter.core.PostTarget
import kotlin.uuid.Uuid

/** Mastodon ueber Access-Token: Limit aus /api/v2/instance, Beitrag ueber POST /api/v1/statuses. */
class MastodonClient(
    private val http: HttpClient,
    override val account: MastodonAccount,
    private val accessToken: String,
) : PostTarget {

    private val base = account.instanceUrl.trimEnd('/')
    private val limitsLock = Mutex()
    private var limits: StatusLimits? = null

    /** Zeichenlimit der Instanz, einmal geladen und dann zwischengespeichert. */
    suspend fun statusLimits(): StatusLimits = limitsLock.withLock {
        limits ?: fetchLimits().also { limits = it }
    }

    private suspend fun fetchLimits(): StatusLimits {
        val v2 = http.get("$base/api/v2/instance")
        if (v2.status.isSuccess()) {
            runCatching { v2.body<InstanceV2>().configuration?.statuses }.getOrNull()?.let { return it }
        }
        val v1 = http.get("$base/api/v1/instance")
        if (v1.status.isSuccess()) {
            runCatching { v1.body<InstanceV1>().maxTootChars }.getOrNull()?.let { return StatusLimits(maxCharacters = it) }
        }
        return StatusLimits()
    }

    override suspend fun checkLength(text: String): LengthCheck {
        val l = statusLimits()
        return LengthCheck(MastodonText.count(text, l.charactersReservedPerUrl), l.maxCharacters)
    }

    override suspend fun post(post: Post): String {
        val resp = http.post("$base/api/v1/statuses") {
            bearerAuth(accessToken)
            header("Idempotency-Key", Uuid.random().toString())
            contentType(ContentType.Application.Json)
            setBody(StatusRequest(status = post.text, language = post.language))
        }
        if (!resp.status.isSuccess()) throw apiError(resp, "Beitrag fehlgeschlagen")
        val status = resp.body<StatusResponse>()
        return status.url ?: status.uri
    }

    suspend fun verifyCredentials(): MastodonCredentialAccount =
        MastodonAuth.verifyCredentials(http, base, accessToken)

    companion object {
        internal suspend fun apiError(resp: HttpResponse, prefix: String): ApiException {
            val body = resp.bodyAsText()
            val msg = runCatching { CrossposterJson.decodeFromString<MastodonError>(body).error }.getOrNull()
                ?: resp.status.description
            return ApiException(Network.MASTODON, resp.status.value, "$prefix (${resp.status.value}): $msg")
        }
    }
}
