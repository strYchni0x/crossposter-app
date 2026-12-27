package org.willnat.crossposter.core.storage

import kotlinx.serialization.Serializable
import org.willnat.crossposter.core.ImageAttachment
import org.willnat.crossposter.core.Network
import org.willnat.crossposter.core.Post
import org.willnat.crossposter.core.PostResult
import kotlin.random.Random
import kotlin.time.Clock

/** Einstellungen der App. */
@Serializable
data class AppSettings(
    /** So viele Beitraege bleiben im Archiv; 0 schaltet es ab. */
    val archiveSize: Int = DEFAULT_ARCHIVE_SIZE,
    /** Zu lange Texte automatisch als nummerierten Thread posten. */
    val splitThreads: Boolean = true,
    /** Zuletzt zugestimmte Fassung der Nutzungsbedingungen; 0 = noch keine. */
    val acceptedTerms: Int = 0,
) {
    companion object {
        const val DEFAULT_ARCHIVE_SIZE = 50
        const val MAX_ARCHIVE_SIZE = 500
    }
}

interface SettingsRepository {
    fun load(): AppSettings
    fun save(settings: AppSettings)
}

class InMemorySettingsRepository(private var settings: AppSettings = AppSettings()) : SettingsRepository {
    override fun load() = settings
    override fun save(settings: AppSettings) { this.settings = settings }
}

@Serializable
data class ArchivedImage(
    val file: String,
    val mimeType: String,
    val altText: String = "",
    val width: Int? = null,
    val height: Int? = null,
)

/** Ergebnis je Konto: [url] bei Erfolg, sonst [error]. */
@Serializable
data class ArchivedResult(
    val accountId: String,
    val displayName: String,
    val network: Network,
    val url: String? = null,
    val error: String? = null,
    /** Anzahl der Beitraege, wenn als Thread gepostet. */
    val parts: Int = 1,
)

@Serializable
data class ArchivedPost(
    val id: String,
    val createdAt: Long,
    val text: String,
    val language: String? = null,
    val images: List<ArchivedImage> = emptyList(),
    val results: List<ArchivedResult> = emptyList(),
)

/** Zuletzt veroeffentlichte Beitraege, neueste zuerst, samt Bildern. */
interface PostArchive {
    fun load(): List<ArchivedPost>

    /** Legt [post] ab und behaelt hoechstens [limit] Beitraege (0: nichts ablegen). */
    fun add(post: Post, results: List<PostResult>, limit: Int)

    /** Bilder eines Beitrags; fehlende Dateien werden ausgelassen. */
    fun images(post: ArchivedPost): List<ImageAttachment>
    fun remove(id: String)

    /** Loescht die aeltesten Beitraege, bis hoechstens [limit] uebrig sind. */
    fun trim(limit: Int)
}

class InMemoryPostArchive : PostArchive {
    private var posts = emptyList<ArchivedPost>()
    private val files = mutableMapOf<String, ByteArray>()

    override fun load() = posts

    override fun add(post: Post, results: List<PostResult>, limit: Int) {
        if (limit <= 0) return
        val entry = archivedPost(post, results)
        entry.images.forEachIndexed { i, img -> files[img.file] = post.images[i].bytes }
        keep((listOf(entry) + posts).take(limit))
    }

    override fun images(post: ArchivedPost) = post.images.mapNotNull { img -> files[img.file]?.let { img.toAttachment(it) } }
    override fun remove(id: String) = keep(posts.filter { it.id != id })
    override fun trim(limit: Int) = keep(posts.take(limit.coerceAtLeast(0)))

    private fun keep(kept: List<ArchivedPost>) {
        posts = kept
        files.keys.retainAll(kept.flatMap { p -> p.images.map { it.file } }.toSet())
    }
}

internal fun ArchivedImage.toAttachment(bytes: ByteArray) = ImageAttachment(bytes, mimeType, altText, width, height)

internal fun archivedPost(post: Post, results: List<PostResult>): ArchivedPost {
    val now = Clock.System.now().toEpochMilliseconds()
    val id = "$now-${Random.nextLong(Long.MAX_VALUE).toString(36)}"
    return ArchivedPost(
        id = id,
        createdAt = now,
        text = post.text,
        language = post.language,
        images = post.images.mapIndexed { i, img ->
            val ext = img.mimeType.substringAfter('/').replace("jpeg", "jpg")
            ArchivedImage("$id-$i.$ext", img.mimeType, img.altText, img.width, img.height)
        },
        results = results.map { r ->
            ArchivedResult(
                accountId = r.account.id,
                displayName = r.account.displayName,
                network = r.account.network,
                url = when (r) {
                    is PostResult.Success -> r.url
                    is PostResult.Failure -> r.url
                },
                error = (r as? PostResult.Failure)?.message,
                parts = (r as? PostResult.Success)?.parts ?: 1,
            )
        },
    )
}
