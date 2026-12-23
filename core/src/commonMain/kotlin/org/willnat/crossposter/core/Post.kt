package org.willnat.crossposter.core

/** Ein Beitrag, der an alle gewaehlten Konten gleichzeitig geht. */
data class Post(
    val text: String,
    /** BCP-47-Sprachcode, z. B. "de". */
    val language: String? = null,
    /** Angehaengte Bilder in Reihenfolge, je mit Alt-Text. */
    val images: List<ImageAttachment> = emptyList(),
    /** Zu lange Texte als Thread aus nummerierten Teilen posten statt abzulehnen. Bilder gehen an Teil 1. */
    val splitIntoThread: Boolean = false,
)

/** Ein fertig vorbereitetes Bild (Metadaten entfernt, Groesse passend). */
class ImageAttachment(
    val bytes: ByteArray,
    val mimeType: String,
    /** Bildbeschreibung fuer Screenreader. */
    val altText: String = "",
    val width: Int? = null,
    val height: Int? = null,
)

data class LengthCheck(val count: Int, val limit: Int) {
    val ok: Boolean get() = count <= limit
    val remaining: Int get() = limit - count
}

sealed interface PostResult {
    val account: Account

    /** [url] zeigt auf den ersten Beitrag; [parts] > 1 bei einem Thread. */
    data class Success(override val account: Account, val url: String, val parts: Int = 1) : PostResult

    /** [url] ist gesetzt, wenn ein Thread nur teilweise online ging. */
    data class Failure(override val account: Account, val message: String, val url: String? = null) : PostResult
}

/** Verweis auf einen veroeffentlichten Beitrag: [id] ist die AT-URI bzw. Status-ID, [cid] nur bei Bluesky. */
data class PostRef(val url: String, val id: String, val cid: String? = null)

/** Antwort im Thread: [root] ist der erste Beitrag, [parent] der direkte Vorgaenger. */
data class ReplyTo(val root: PostRef, val parent: PostRef)

/** Ein Ziel, an das gepostet werden kann (ein Konto in einem Netzwerk). */
interface PostTarget {
    val account: Account

    /** Zaehlt Zeichen nach den Regeln des Netzwerks. */
    suspend fun checkLength(text: String): LengthCheck

    /** Probleme mit den Bildern nach den Regeln des Netzwerks; leer, wenn alles passt. */
    suspend fun checkImages(images: List<ImageAttachment>): List<String> = emptyList()

    /** Veroeffentlicht den Beitrag (bei [replyTo] als Antwort darauf). */
    suspend fun publish(post: Post, replyTo: ReplyTo? = null): PostRef

    /** Veroeffentlicht den Beitrag und liefert die Web-URL. */
    suspend fun post(post: Post): String = publish(post).url
}

class ApiException(val network: Network, val status: Int?, message: String) : Exception(message)
