package org.willnat.crossposter.core.storage

import org.willnat.crossposter.core.AccountGroup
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

    @Test
    fun groupsArePersistedAndFollowAccountRemoval() {
        val dir = Files.createTempDirectory("crossposter-test")
        fun manager() = AccountManager(
            FileAccountRepository(dir.resolve("accounts.json")),
            InMemoryCredentialStore(),
            FileGroupRepository(dir.resolve("groups.json")),
        )
        val bsky = BlueskyAccount("verein.example")
        val masto = MastodonAccount("https://social.example", "verein")
        val m = manager()
        m.add(bsky, "x")
        m.add(masto, "y")
        m.saveGroup(AccountGroup("g1", "  Verein ", listOf(bsky.id, masto.id, bsky.id)))
        assertEquals(listOf(AccountGroup("g1", "Verein", listOf(bsky.id, masto.id))), manager().groups())
        assertEquals(listOf(bsky.id, masto.id), manager().groupAccountIds("verein"))

        val dup = runCatching { m.saveGroup(AccountGroup("g2", "VEREIN", emptyList())) }.exceptionOrNull()
        assertEquals("Gruppe \"VEREIN\" gibt es schon.", dup?.message)

        m.saveGroup(AccountGroup("g1", "Verein neu", listOf(masto.id)))
        m.remove(masto.id)
        assertEquals(listOf(AccountGroup("g1", "Verein neu", emptyList())), manager().groups())
        m.removeGroup("g1")
        assertEquals(emptyList(), manager().groups())
        dir.toFile().deleteRecursively()
    }
}
