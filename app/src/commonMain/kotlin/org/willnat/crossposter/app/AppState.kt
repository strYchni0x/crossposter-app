package org.willnat.crossposter.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.willnat.crossposter.core.Account
import org.willnat.crossposter.core.BlueskyAccount
import org.willnat.crossposter.core.Crossposter
import org.willnat.crossposter.core.LengthCheck
import org.willnat.crossposter.core.MastodonAccount
import org.willnat.crossposter.core.Post
import org.willnat.crossposter.core.PostResult
import org.willnat.crossposter.core.PostTarget
import org.willnat.crossposter.core.bluesky.BlueskyClient
import org.willnat.crossposter.core.createHttpClient
import org.willnat.crossposter.core.mastodon.AppRegistration
import org.willnat.crossposter.core.mastodon.MastodonAuth
import org.willnat.crossposter.core.storage.AccountManager

/** Gesamter UI-Zustand. Clients bleiben pro Konto erhalten (Bluesky-Sitzung, Mastodon-Limit). */
class AppState(
    private val manager: AccountManager,
    initialText: String = "",
    private val http: HttpClient = createHttpClient(),
) {
    private var targets: Map<String, PostTarget> = emptyMap()

    var accounts by mutableStateOf(emptyList<Account>()); private set
    var selected by mutableStateOf(emptySet<String>()); private set
    var text by mutableStateOf(initialText)
    var language by mutableStateOf("de")
    var checks by mutableStateOf(emptyMap<String, LengthCheck>()); private set
    var posting by mutableStateOf(false); private set
    var results by mutableStateOf(emptyList<PostResult>()); private set
    var message by mutableStateOf<String?>(null)

    val canPost: Boolean
        get() = !posting && text.isNotBlank() && selected.isNotEmpty() &&
            selected.all { checks[it]?.ok ?: true }

    suspend fun load() {
        val loaded = withContext(Dispatchers.Default) { manager.accounts() }
        val newTargets = withContext(Dispatchers.Default) {
            loaded.mapNotNull { a ->
                targets[a.id]?.let { a.id to it }
                    ?: runCatching { a.id to manager.targets(http, listOf(a.id)).single() }.getOrNull()
            }.toMap()
        }
        targets = newTargets
        val missing = loaded.filter { it.id !in newTargets }
        if (missing.isNotEmpty()) message = "Kein Zugangsschlüssel für ${missing.joinToString { it.displayName }}. Bitte Konto neu hinzufügen."
        val before = accounts.map { it.id }.toSet()
        accounts = loaded
        // Neue Konten sind vorausgewaehlt, entfernte fallen raus.
        selected = (selected + loaded.map { it.id }.filter { it !in before }).filter { it in newTargets }.toSet()
    }

    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }

    /** Zeichen fuer alle Konten zaehlen; Mastodon laedt dabei einmalig das Instanz-Limit. */
    suspend fun updateChecks() {
        val current = text
        val result = coroutineScope {
            targets.map { (id, t) ->
                async { id to runCatching { t.checkLength(current) }.getOrNull() }
            }.awaitAll()
        }.mapNotNull { (id, c) -> c?.let { id to it } }.toMap()
        if (current == text) checks = result
    }

    suspend fun post() {
        if (!canPost) return
        posting = true
        results = emptyList()
        try {
            val chosen = accounts.filter { it.id in selected }.mapNotNull { targets[it.id] }
            val r = Crossposter(chosen).post(Post(text.trim(), language = language.trim().ifEmpty { null }))
            results = r
            if (r.all { it is PostResult.Success }) text = ""
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = e.message
        } finally {
            posting = false
        }
    }

    suspend fun addBluesky(handle: String, appPassword: String, pds: String) {
        val account = BlueskyAccount(handle.trim().removePrefix("@"), pds.trim().trimEnd('/').ifEmpty { BlueskyAccount.DEFAULT_PDS })
        val session = BlueskyClient(http, account, appPassword.trim()).login()
        val stored = account.copy(handle = session.handle)
        withContext(Dispatchers.Default) { manager.add(stored, appPassword.trim()) }
        targets = targets - stored.id
        load()
    }

    suspend fun startMastodon(instanceInput: String): Pair<String, AppRegistration> {
        val instance = MastodonAuth.normalizeInstanceUrl(instanceInput)
        return instance to MastodonAuth.registerApp(http, instance)
    }

    fun mastodonAuthUrl(instance: String, app: AppRegistration) = MastodonAuth.authorizationUrl(instance, app)

    suspend fun finishMastodonWithCode(instance: String, app: AppRegistration, code: String) {
        addMastodonToken(instance, MastodonAuth.exchangeCode(http, instance, app, code))
    }

    suspend fun addMastodonToken(instanceInput: String, token: String) {
        val instance = MastodonAuth.normalizeInstanceUrl(instanceInput)
        val me = MastodonAuth.verifyCredentials(http, instance, token.trim())
        val account = MastodonAccount(instance, me.username)
        withContext(Dispatchers.Default) { manager.add(account, token.trim()) }
        targets = targets - account.id
        load()
    }

    suspend fun remove(account: Account) {
        withContext(Dispatchers.Default) { manager.remove(account.id) }
        targets = targets - account.id
        load()
    }

    fun close() = http.close()
}
