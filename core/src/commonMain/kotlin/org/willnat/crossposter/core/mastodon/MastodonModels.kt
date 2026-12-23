package org.willnat.crossposter.core.mastodon

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class InstanceV2(val configuration: InstanceConfiguration? = null)

@Serializable
internal data class InstanceConfiguration(
    val statuses: StatusLimits? = null,
    @SerialName("media_attachments") val mediaAttachments: MediaLimits? = null,
)

@Serializable
data class StatusLimits(
    @SerialName("max_characters") val maxCharacters: Int = DEFAULT_MAX_CHARACTERS,
    @SerialName("characters_reserved_per_url") val charactersReservedPerUrl: Int = DEFAULT_URL_LENGTH,
    @SerialName("max_media_attachments") val maxMediaAttachments: Int = DEFAULT_MAX_MEDIA,
) {
    companion object {
        const val DEFAULT_MAX_CHARACTERS = 500
        const val DEFAULT_URL_LENGTH = 23
        const val DEFAULT_MAX_MEDIA = 4
    }
}

@Serializable
data class MediaLimits(
    @SerialName("supported_mime_types") val supportedMimeTypes: List<String>? = null,
    @SerialName("image_size_limit") val imageSizeLimit: Long = DEFAULT_IMAGE_SIZE,
    @SerialName("description_limit") val descriptionLimit: Int = DEFAULT_DESCRIPTION_LIMIT,
) {
    companion object {
        const val DEFAULT_IMAGE_SIZE = 16L * 1024 * 1024
        const val DEFAULT_DESCRIPTION_LIMIT = 1500
    }
}

/** Limits einer Instanz fuer Text und Medien. */
data class InstanceLimits(val statuses: StatusLimits = StatusLimits(), val media: MediaLimits = MediaLimits())

/** Aeltere Server und Forks (z. B. Pleroma) melden das Limit nur ueber v1. */
@Serializable
internal data class InstanceV1(@SerialName("max_toot_chars") val maxTootChars: Int? = null)

@Serializable
internal data class StatusRequest(
    val status: String,
    val visibility: String = "public",
    val language: String? = null,
    @SerialName("media_ids") val mediaIds: List<String>? = null,
    @SerialName("in_reply_to_id") val inReplyToId: String? = null,
)

/** [url] ist null, solange der Server die Datei noch verarbeitet (Antwort 202). */
@Serializable
internal data class MediaAttachment(val id: String, val url: String? = null)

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
