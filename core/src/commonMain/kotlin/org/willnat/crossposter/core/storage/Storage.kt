package org.willnat.crossposter.core.storage

import io.ktor.client.HttpClient
import org.willnat.crossposter.core.Account
import org.willnat.crossposter.core.BlueskyAccount
import org.willnat.crossposter.core.MastodonAccount
import org.willnat.crossposter.core.PostTarget
import org.willnat.crossposter.core.bluesky.BlueskyClient
import org.willnat.crossposter.core.mastodon.MastodonClient

/** Geheimnisse (App-Passwoerter, Tokens) im Systemspeicher der Plattform. */
interface CredentialStore {
    fun read(key: String): String?
    fun write(key: String, secret: String)
    fun delete(key: String)
}

class InMemoryCredentialStore : CredentialStore {
    private val map = mutableMapOf<String, String>()
    override fun read(key: String) = map[key]
    override fun write(key: String, secret: String) { map[key] = secret }
    override fun delete(key: String) { map.remove(key) }
}

/** Kontenliste ohne Geheimnisse. */
interface AccountRepository {
    fun load(): List<Account>
    fun save(accounts: List<Account>)
}

class InMemoryAccountRepository(initial: List<Account> = emptyList()) : AccountRepository {
    private var accounts = initial
    override fun load() = accounts
    override fun save(accounts: List<Account>) { this.accounts = accounts }
}

class AccountManager(
    private val repository: AccountRepository,
    private val secrets: CredentialStore,
) {
    fun accounts(): List<Account> = repository.load()

    fun add(account: Account, secret: String) {
        secrets.write(secretKey(account), secret)
        repository.save(repository.load().filterNot { it.id == account.id } + account)
    }

    fun remove(id: String): Boolean {
        val all = repository.load()
        val account = all.find { it.id == id } ?: return false
        secrets.delete(secretKey(account))
        repository.save(all - account)
        return true
    }

    /** Erzeugt Clients fuer die gewaehlten Konten (alle, wenn [ids] null ist). */
    fun targets(http: HttpClient, ids: Collection<String>? = null): List<PostTarget> {
        val all = accounts()
        val selected = if (ids == null) all else {
            val unknown = ids - all.map { it.id }.toSet()
            require(unknown.isEmpty()) { "Unbekannte Konten: ${unknown.joinToString()}" }
            all.filter { it.id in ids }
        }
        return selected.map { account ->
            val secret = secrets.read(secretKey(account))
                ?: error("Kein Zugangsschluessel fuer ${account.id} im Systemspeicher.")
            when (account) {
                is BlueskyAccount -> BlueskyClient(http, account, secret)
                is MastodonAccount -> MastodonClient(http, account, secret)
            }
        }
    }

    companion object {
        fun secretKey(account: Account) = "Crossposter:${account.id}"
    }
}
