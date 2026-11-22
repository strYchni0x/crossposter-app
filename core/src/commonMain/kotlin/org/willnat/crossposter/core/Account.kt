package org.willnat.crossposter.core

import io.ktor.http.Url
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class Network(val label: String) {
    BLUESKY("Bluesky"),
    MASTODON("Mastodon"),
}

/** Ein Konto ohne Geheimnisse. App-Passwort bzw. Token liegen im [org.willnat.crossposter.core.storage.CredentialStore]. */
@Serializable
sealed interface Account {
    val id: String
    val network: Network
    val displayName: String
}

@Serializable
@SerialName("bluesky")
data class BlueskyAccount(
    val handle: String,
    val pdsUrl: String = DEFAULT_PDS,
) : Account {
    override val id: String get() = "bluesky:$handle"
    override val network: Network get() = Network.BLUESKY
    override val displayName: String get() = "@$handle"

    companion object {
        const val DEFAULT_PDS = "https://bsky.social"
    }
}

@Serializable
@SerialName("mastodon")
data class MastodonAccount(
    val instanceUrl: String,
    val username: String,
) : Account {
    val host: String get() = Url(instanceUrl).host
    override val id: String get() = "mastodon:$username@$host"
    override val network: Network get() = Network.MASTODON
    override val displayName: String get() = "@$username@$host"
}

/** Benannte Zusammenstellung von Konten, z. B. je ein Bluesky- und ein Mastodon-Konto. */
@Serializable
data class AccountGroup(
    val id: String,
    val name: String,
    val accountIds: List<String>,
)
