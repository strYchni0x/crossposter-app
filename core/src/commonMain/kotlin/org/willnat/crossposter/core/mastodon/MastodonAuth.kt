package org.willnat.crossposter.core.mastodon

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.URLBuilder
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import org.willnat.crossposter.core.APP_NAME

/**
 * OAuth fuer Mastodon ohne eigenen Server: App registrieren, Nutzer im Browser freigeben lassen,
 * angezeigten Code gegen ein Access-Token tauschen (Out-of-Band-Redirect).
 */
object MastodonAuth {
    const val REDIRECT_OOB = "urn:ietf:wg:oauth:2.0:oob"
    const val SCOPES = "read:accounts write:statuses write:media"

    /** "mastodon.social", "https://mastodon.social/" -> "https://mastodon.social" */
    fun normalizeInstanceUrl(input: String): String {
        val trimmed = input.trim().trimEnd('/')
        require(trimmed.isNotEmpty()) { "Instanz fehlt." }
        val withScheme = if ("://" in trimmed) trimmed else "https://$trimmed"
        val url = URLBuilder(withScheme).build()
        require(url.host.contains('.')) { "Ungueltige Instanz: $input" }
        return "${url.protocol.name}://${url.host}" + if (url.specifiedPort != 0 && url.specifiedPort != url.protocol.defaultPort) ":${url.specifiedPort}" else ""
    }

    suspend fun registerApp(http: HttpClient, instanceUrl: String): AppRegistration {
        val resp = http.post("$instanceUrl/api/v1/apps") {
            contentType(ContentType.Application.Json)
            setBody(AppRegistrationRequest(clientName = APP_NAME, redirectUris = REDIRECT_OOB, scopes = SCOPES))
        }
        if (!resp.status.isSuccess()) throw MastodonClient.apiError(resp, "App-Registrierung fehlgeschlagen")
        return resp.body()
    }

    fun authorizationUrl(instanceUrl: String, app: AppRegistration): String =
        URLBuilder(instanceUrl).apply {
            appendPathSegments("oauth", "authorize")
            parameters.append("client_id", app.clientId)
            parameters.append("scope", SCOPES)
            parameters.append("redirect_uri", REDIRECT_OOB)
            parameters.append("response_type", "code")
        }.buildString()

    suspend fun exchangeCode(http: HttpClient, instanceUrl: String, app: AppRegistration, code: String): String {
        val resp = http.post("$instanceUrl/oauth/token") {
            contentType(ContentType.Application.Json)
            setBody(
                TokenRequest(
                    grantType = "authorization_code",
                    code = code.trim(),
                    clientId = app.clientId,
                    clientSecret = app.clientSecret,
                    redirectUri = REDIRECT_OOB,
                    scope = SCOPES,
                ),
            )
        }
        if (!resp.status.isSuccess()) throw MastodonClient.apiError(resp, "Token-Abruf fehlgeschlagen")
        return resp.body<TokenResponse>().accessToken
    }

    suspend fun verifyCredentials(http: HttpClient, instanceUrl: String, token: String): MastodonCredentialAccount {
        val resp = http.get("$instanceUrl/api/v1/accounts/verify_credentials") { bearerAuth(token) }
        if (!resp.status.isSuccess()) throw MastodonClient.apiError(resp, "Token ungueltig")
        return resp.body()
    }
}
