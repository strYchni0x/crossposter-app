package org.willnat.crossposter.core.mastodon

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class InstanceV2(val configuration: InstanceConfiguration? = null)

@Serializable
internal data class InstanceConfiguration(val statuses: StatusLimits? = null)

@Serializable
data class StatusLimits(
    @SerialName("max_characters") val maxCharacters: Int = DEFAULT_MAX_CHARACTERS,
    @SerialName("characters_reserved_per_url") val charactersReservedPerUrl: Int = DEFAULT_URL_LENGTH,
) {
    companion object {
        const val DEFAULT_MAX_CHARACTERS = 500
        const val DEFAULT_URL_LENGTH = 23
    }
}

/** Aeltere Server und Forks (z. B. Pleroma) melden das Limit nur ueber v1. */
@Serializable
internal data class InstanceV1(@SerialName("max_toot_chars") val maxTootChars: Int? = null)

@Serializable
internal data class StatusRequest(
    val status: String,
    val visibility: String = "public",
    val language: String? = null,
)

@Serializable
internal data class StatusResponse(val id: String, val uri: String, val url: String? = null)

@Serializable
internal data class MastodonError(val error: String? = null)

@Serializable
data class AppRegistration(
    @SerialName("client_id") val clientId: String,
    @SerialName("client_secret") val clientSecret: String,
)

@Serializable
internal data class AppRegistrationRequest(
    @SerialName("client_name") val clientName: String,
    @SerialName("redirect_uris") val redirectUris: String,
    val scopes: String,
    val website: String? = null,
)

@Serializable
internal data class TokenRequest(
    @SerialName("grant_type") val grantType: String,
    val code: String,
    @SerialName("client_id") val clientId: String,
    @SerialName("client_secret") val clientSecret: String,
    @SerialName("redirect_uri") val redirectUri: String,
    val scope: String,
)

@Serializable
internal data class TokenResponse(@SerialName("access_token") val accessToken: String)

@Serializable
data class MastodonCredentialAccount(val username: String, val acct: String, val url: String? = null)
