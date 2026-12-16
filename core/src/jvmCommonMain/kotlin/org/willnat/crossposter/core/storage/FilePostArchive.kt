package org.willnat.crossposter.core.storage

import org.willnat.crossposter.core.CrossposterJson
import org.willnat.crossposter.core.Post
import org.willnat.crossposter.core.PostResult
import java.nio.file.Files
import java.nio.file.Path

/** Archiv im Ordner [dir]: `archive.json` und daneben `images/` mit den Bilddateien. */
class FilePostArchive(dir: Path) : PostArchive {
    private val json = JsonListFile(dir.resolve("archive.json"), ArchivedPost.serializer())
    private val imageDir = dir.resolve("images")

    @Synchronized
    override fun load(): List<ArchivedPost> = json.load()

    @Synchronized
    override fun add(post: Post, results: List<PostResult>, limit: Int) {
        if (limit <= 0) return
        val old = json.load()
        val entry = archivedPost(post, results)
        // Erst die Bilder, dann die Liste: ein Eintrag verweist nie auf halb geschriebene Dateien.
        try {
            if (entry.images.isNotEmpty()) Files.createDirectories(imageDir)
            entry.images.forEachIndexed { i, img -> Files.write(imageDir.resolve(img.file), post.images[i].bytes) }
            replace(old, (listOf(entry) + old).take(limit))
        } catch (e: Exception) {
            deleteImages(listOf(entry))
            throw e
        }
    }

    @Synchronized
    override fun images(post: ArchivedPost) = post.images.mapNotNull { img ->
        runCatching { img.toAttachment(Files.readAllBytes(imageDir.resolve(img.file))) }.getOrNull()
    }

    @Synchronized
    override fun remove(id: String) {
        val old = json.load()
        replace(old, old.filter { it.id != id })
    }

    @Synchronized
    override fun trim(limit: Int) {
        val old = json.load()
        if (old.size > limit) replace(old, old.take(limit.coerceAtLeast(0)))
    }

    private fun replace(old: List<ArchivedPost>, kept: List<ArchivedPost>) {
        json.save(kept)
        val ids = kept.map { it.id }.toSet()
        deleteImages(old.filter { it.id !in ids })
    }

    private fun deleteImages(posts: List<ArchivedPost>) {
        posts.flatMap { it.images }.forEach { runCatching { Files.deleteIfExists(imageDir.resolve(it.file)) } }
    }
}

/** Einstellungen als JSON-Datei; eine unlesbare Datei gilt als Voreinstellung. */
class FileSettingsRepository(private val file: Path) : SettingsRepository {
    override fun load(): AppSettings = runCatching {
        CrossposterJson.decodeFromString(AppSettings.serializer(), Files.readAllBytes(file).decodeToString())
    }.getOrDefault(AppSettings())

    override fun save(settings: AppSettings) =
        writeAtomically(file, CrossposterJson.encodeToString(AppSettings.serializer(), settings))
}
