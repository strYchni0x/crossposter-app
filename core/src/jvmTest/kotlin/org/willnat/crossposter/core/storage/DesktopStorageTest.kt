package org.willnat.crossposter.core.storage

import org.willnat.crossposter.core.BlueskyAccount
import org.willnat.crossposter.core.MastodonAccount
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DesktopStorageTest {

    @Test
    fun windowsCredentialRoundTrip() {
        if (!DesktopPlatform.isWindows) return
        val store = WindowsCredentialStore()
        val key = "Crossposter:selbsttest-${System.nanoTime()}"
        try {
            assertNull(store.read(key))
            store.write(key, "geheim-äö-🔑")
            assertEquals("geheim-äö-🔑", store.read(key))
            store.write(key, "neu")
            assertEquals("neu", store.read(key))
        } finally {
            store.delete(key)
        }
        assertNull(store.read(key))
        store.delete(key) // zweites Loeschen ist kein Fehler
    }

    @Test
    fun fileRepositoryRoundTrip() {
        val dir = Files.createTempDirectory("crossposter-test")
        val repo = FileAccountRepository(dir.resolve("sub/accounts.json"))
        val accounts = listOf(BlueskyAccount("me.bsky.social"), MastodonAccount("https://social.example", "me"))
        repo.save(accounts)
        assertEquals(accounts, FileAccountRepository(dir.resolve("sub/accounts.json")).load())
        dir.toFile().deleteRecursively()
    }
}
