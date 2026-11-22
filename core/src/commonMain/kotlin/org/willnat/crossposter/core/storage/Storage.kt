package org.willnat.crossposter.core.storage

import io.ktor.client.HttpClient
import org.willnat.crossposter.core.Account
import org.willnat.crossposter.core.AccountGroup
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

/** Gruppenliste. */
interface GroupRepository {
    fun load(): List<AccountGroup>
    fun save(groups: List<AccountGroup>)
}

class InMemoryGroupRepository(initial: List<AccountGroup> = emptyList()) : GroupRepository {
    private var groups = initial
    override fun load() = groups
    override fun save(groups: List<AccountGroup>) { this.groups = groups }
}

class AccountManager(
    private val repository: AccountRepository,
    private val secrets: CredentialStore,
    private val groupRepository: GroupRepository = InMemoryGroupRepository(),
) {
    fun accounts(): List<Account> = repository.load()

    /** Gruppen, bereinigt um Konten, die es nicht mehr gibt. */
    fun groups(): List<AccountGroup> {
        val ids = accounts().map { it.id }.toSet()
        return groupRepository.load().map { g -> g.copy(accountIds = g.accountIds.filter { it in ids }) }
    }

    /** Legt [group] an oder ersetzt die Gruppe mit gleicher ID (Position bleibt). */
    fun saveGroup(group: AccountGroup) {
        val name = group.name.trim()
        require(name.isNotEmpty()) { "Gruppenname fehlt." }
        val all = groupRepository.load()
        require(all.none { it.id != group.id && it.name.equals(name, ignoreCase = true) }) { "Gruppe \"$name\" gibt es schon." }
        val cleaned = group.copy(name = name, accountIds = group.accountIds.distinct())
        groupRepository.save(
            if (all.any { it.id == group.id }) all.map { if (it.id == group.id) cleaned else it } else all + cleaned,
        )
    }

    fun removeGroup(id: String) {
        groupRepository.save(groupRepository.load().filterNot { it.id == id })
    }

    /** Konto-IDs einer Gruppe, gesucht per Name (ohne Gross/Klein). */
    fun groupAccountIds(name: String): List<String> =
        groups().find { it.name.equals(name.trim(), ignoreCase = true) }?.accountIds
            ?: throw IllegalArgumentException("Unbekannte Gruppe: $name")

    fun add(account: Account, secret: String) {
        secrets.write(secretKey(account), secret)
        repository.save(repository.load().filterNot { it.id == account.id } + account)
    }

    fun remove(id: String): Boolean {
        val all = repository.load()
        val account = all.find { it.id == id } ?: return false
        secrets.delete(secretKey(account))
        repository.save(all - account)
        groupRepository.save(groupRepository.load().map { g -> g.copy(accountIds = g.accountIds - id) })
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
