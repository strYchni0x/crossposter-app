package org.willnat.crossposter.core.storage

import org.willnat.crossposter.core.BlueskyAccount
import org.willnat.crossposter.core.ImageAttachment
import org.willnat.crossposter.core.MastodonAccount
import org.willnat.crossposter.core.Post
import org.willnat.crossposter.core.PostResult
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PostArchiveTest {
    private val dir: Path = Files.createTempDirectory("crossposter-archiv")
    private val results = listOf(
        PostResult.Success(BlueskyAccount("alice.example"), "https://bsky.example/1"),
        PostResult.Failure(MastodonAccount("https://social.example", "alice"), "kaputt"),
    )

    private fun post(n: Int) = Post("Beitrag $n 🌧", "de", listOf(ImageAttachment(byteArrayOf(n.toByte()), "image/jpeg", "Alt $n", 4, 3)))
    private fun imageFiles() = dir.resolve("images").toFile().list().orEmpty().size

    @AfterTest
    fun cleanUp() { dir.toFile().deleteRecursively() }

    @Test
    fun keepsNewestPostsWithImages() {
        val archive = FilePostArchive(dir)
        for (n in 1..4) archive.add(post(n), results, limit = 3)

        val loaded = FilePostArchive(dir).load()
        assertEquals(listOf("Beitrag 4 🌧", "Beitrag 3 🌧", "Beitrag 2 🌧"), loaded.map { it.text })
        assertEquals(3, imageFiles())
        assertEquals("https://bsky.example/1", loaded[0].results[0].url)
        assertEquals("kaputt", loaded[0].results[1].error)
        val image = archive.images(loaded[0]).single()
        assertContentEquals(byteArrayOf(4), image.bytes)
        assertEquals("Alt 4", image.altText)
        assertEquals(4, image.width)

        archive.remove(loaded[1].id)
        assertEquals(2, imageFiles())
        archive.trim(1)
        assertEquals(listOf("Beitrag 4 🌧"), archive.load().map { it.text })
        archive.trim(0)
        assertTrue(archive.load().isEmpty())
        assertEquals(0, imageFiles())
    }

    @Test
    fun limitZeroStoresNothing() {
        FilePostArchive(dir).add(post(1), results, limit = 0)
        assertTrue(FilePostArchive(dir).load().isEmpty())
        assertEquals(0, imageFiles())
    }

    @Test
    fun settingsRoundTripAndDefaults() {
        val file = dir.resolve("settings.json")
        assertEquals(AppSettings.DEFAULT_ARCHIVE_SIZE, FileSettingsRepository(file).load().archiveSize)
        FileSettingsRepository(file).save(AppSettings(7))
        assertEquals(7, FileSettingsRepository(file).load().archiveSize)
        Files.write(file, "kaputt".encodeToByteArray())
        assertEquals(AppSettings(), FileSettingsRepository(file).load())
    }
}
