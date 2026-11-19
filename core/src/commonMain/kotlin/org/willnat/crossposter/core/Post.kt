package org.willnat.crossposter.core

/** Ein Beitrag, der an alle gewaehlten Konten gleichzeitig geht. */
data class Post(
    val text: String,
    /** BCP-47-Sprachcode, z. B. "de". */
    val language: String? = null,
)

data class LengthCheck(val count: Int, val limit: Int) {
    val ok: Boolean get() = count <= limit
    val remaining: Int get() = limit - count
}

sealed interface PostResult {
    val account: Account

    data class Success(override val account: Account, val url: String) : PostResult
    data class Failure(override val account: Account, val message: String) : PostResult
}

/** Ein Ziel, an das gepostet werden kann (ein Konto in einem Netzwerk). */
interface PostTarget {
    val account: Account

    /** Zaehlt Zeichen nach den Regeln des Netzwerks. */
    suspend fun checkLength(text: String): LengthCheck

    /** Veroeffentlicht den Beitrag und liefert die Web-URL. */
    suspend fun post(post: Post): String
}

class ApiException(val network: Network, val status: Int?, message: String) : Exception(message)
