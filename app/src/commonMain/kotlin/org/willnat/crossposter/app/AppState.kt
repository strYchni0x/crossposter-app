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
import org.willnat.crossposter.core.AccountGroup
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
import org.willnat.crossposter.core.storage.AppSettings
import org.willnat.crossposter.core.storage.ArchivedPost
import org.willnat.crossposter.core.storage.InMemoryPostArchive
import org.willnat.crossposter.core.storage.InMemorySettingsRepository
import org.willnat.crossposter.core.storage.PostArchive
import org.willnat.crossposter.core.storage.SettingsRepository
import kotlin.random.Random

/** Gesamter UI-Zustand. Clients bleiben pro Konto erhalten (Bluesky-Sitzung, Mastodon-Limit). */
class AppState(
    private val manager: AccountManager,
    initialText: String = "",
    private val http: HttpClient = createHttpClient(),
    private val postArchive: PostArchive = InMemoryPostArchive(),
    private val settingsRepository: SettingsRepository = InMemorySettingsRepository(),
) {
    private var targets: Map<String, PostTarget> = emptyMap()

    var accounts by mutableStateOf(emptyList<Account>()); private set
    var groups by mutableStateOf(emptyList<AccountGroup>()); private set
    /** Kontenliste wurde mindestens einmal gelesen. */
    var loadedOnce by mutableStateOf(false); private set
    var selected by mutableStateOf(emptySet<String>()); private set
    var text by mutableStateOf(initialText)
    var language by mutableStateOf("de")
    var checks by mutableStateOf(emptyMap<String, LengthCheck>()); private set
    /** Thread-Teile je Konto, wenn der Text dort zu lang ist und Threads eingeschaltet sind. */
    var threads by mutableStateOf(emptyMap<String, List<String>>()); private set
    var images by mutableStateOf(emptyList<DraftImage>()); private set
    var preparingImages by mutableStateOf(false); private set
    /** Bildprobleme je Konto-ID (zu gross, zu viele, Alt-Text zu lang ...). */
    var imageProblems by mutableStateOf(emptyMap<String, List<String>>()); private set
    var posting by mutableStateOf(false); private set
    var results by mutableStateOf(emptyList<PostResult>()); private set
    var message by mutableStateOf<String?>(null)
    var settings by mutableStateOf(AppSettings()); private set
    /** Erst nach dem Laden steht fest, ob den Nutzungsbedingungen schon zugestimmt wurde. */
    var settingsLoaded by mutableStateOf(false); private set
    /** Zuletzt gepostete Beitraege, neueste zuerst. */
    var archive by mutableStateOf(emptyList<ArchivedPost>()); private set

    val hasDraft: Boolean get() = text.isNotBlank() || images.isNotEmpty()

    val canPost: Boolean
        get() = !posting && !preparingImages && (text.isNotBlank() || images.isNotEmpty()) && selected.isNotEmpty() &&
            selected.all { fitsOrThreads(it) && imageProblems[it].isNullOrEmpty() }

    /** Passt der Text fuer dieses Konto, oder wird er dort als Thread gepostet? */
    fun fitsOrThreads(id: String) = (checks[id]?.ok ?: true) || threads[id] != null

    val imageSlots: Int get() = ImagePrep.MAX_IMAGES - images.size

    /** Bilder vorbereiten (drehen, verkleinern, Metadaten weg) und anhaengen. */
    suspend fun addImages(picked: List<PickedImage>) {
        if (picked.isEmpty()) return
        val take = picked.take(imageSlots.coerceAtLeast(0))
        if (take.size < picked.size) message = "Höchstens ${ImagePrep.MAX_IMAGES} Bilder pro Beitrag."
        preparingImages = true
        try {
            val prepared = withContext(Dispatchers.Default) {
                take.map { p -> runCatching { ImagePrep.prepare(p) } }
            }
            prepared.mapNotNull { it.exceptionOrNull() }.firstOrNull()?.let { message = it.message }
            images = (images + prepared.mapNotNull { it.getOrNull() }).take(ImagePrep.MAX_IMAGES)
        } finally {
            preparingImages = false
        }
    }

    fun removeImage(id: Long) {
        images = images.filter { it.id != id }
    }

    fun setAltText(id: Long, alt: String) {
        images = images.map { if (it.id == id) it.copy(altText = alt) else it }
    }

    suspend fun loadArchive() {
        settings = withContext(Dispatchers.Default) { settingsRepository.load() }
        settingsLoaded = true
        changeArchive("Archiv lässt sich nicht lesen") {}
    }

    suspend fun setArchiveSize(size: Int) = changeArchive("Einstellung nicht gespeichert") {
        val changed = settings.copy(archiveSize = size.coerceIn(0, AppSettings.MAX_ARCHIVE_SIZE))
        settingsRepository.save(changed)
        settings = changed
        postArchive.trim(changed.archiveSize)
    }

    suspend fun setSplitThreads(on: Boolean) = changeArchive("Einstellung nicht gespeichert") {
        val changed = settings.copy(splitThreads = on)
        settingsRepository.save(changed)
        settings = changed
    }

    /** Gilt auch dann fuer diese Sitzung, wenn das Speichern scheitert; sonst kaeme niemand weiter. */
    suspend fun acceptTerms() {
        val changed = settings.copy(acceptedTerms = TERMS_VERSION)
        settings = changed
        changeArchive("Einstellung nicht gespeichert") { settingsRepository.save(changed) }
    }

    suspend fun deleteArchived(post: ArchivedPost) = changeArchive("Löschen fehlgeschlagen") { postArchive.remove(post.id) }

    suspend fun clearArchive() = changeArchive("Löschen fehlgeschlagen") { postArchive.trim(0) }

    /** Fuehrt [change] aus und laedt die Liste neu; Fehler landen als Meldung bei der Nutzerin oder dem Nutzer. */
    private suspend fun changeArchive(errorPrefix: String, change: () -> Unit) {
        try {
            archive = withContext(Dispatchers.Default) { change(); postArchive.load() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            message = "$errorPrefix: ${e.message ?: e}"
        }
    }

    /**
     * Uebernimmt einen Beitrag aus dem Archiv als Entwurf (Text, Sprache, Bilder, Konten). Postet nicht.
     * Liefert false, wenn gerade gepostet wird oder Bilder vorbereitet werden.
     */
    suspend fun reuse(post: ArchivedPost): Boolean {
        if (posting || preparingImages) return false
        preparingImages = true
        try {
            val restored = withContext(Dispatchers.Default) { postArchive.images(post).map { ImagePrep.restore(it) } }
            text = post.text
            language = post.language.orEmpty()
            images = restored
            results = emptyList()
            val wanted = post.results.map { it.accountId }.toSet()
            selected = wanted.filter { it in targets }.toSet()
            val notes = buildList {
                if (restored.size < post.images.size) add("Nicht alle Bilder sind noch vorhanden.")
                val gone = post.results.filter { it.accountId !in targets }
                if (gone.isNotEmpty()) add("Nicht mehr eingerichtet: ${gone.joinToString { it.displayName }}.")
            }
            if (notes.isNotEmpty()) message = notes.joinToString(" ")
            return true
        } finally {
            preparingImages = false
        }
    }

    suspend fun load() {
        val loaded = withContext(Dispatchers.Default) { manager.accounts() }
        groups = withContext(Dispatchers.Default) { manager.groups() }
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
        // Beim Start: mit Gruppen ist nichts gewaehlt (man waehlt eine Gruppe), sonst alles.
        // Spaeter neu hinzugefuegte Konten sind vorausgewaehlt, entfernte fallen raus.
        val fresh = if (!loadedOnce && groups.isNotEmpty()) emptyList() else loaded.map { it.id }.filter { it !in before }
        loadedOnce = true
        selected = (selected + fresh).filter { it in newTargets }.toSet()
    }

    /** Gruppe gilt als gewaehlt, wenn alle ihre Konten gewaehlt sind. */
    fun isGroupSelected(group: AccountGroup) = group.accountIds.isNotEmpty() && selected.containsAll(group.accountIds)

    /** Waehlt alle Konten der Gruppe; ist sie schon gewaehlt, fallen ihre Konten wieder raus (ausser sie stecken in einer anderen gewaehlten Gruppe). */
    fun toggleGroup(group: AccountGroup) {
        val usable = group.accountIds.filter { it in targets }
        selected = if (isGroupSelected(group)) {
            val keep = groups.filter { it.id != group.id && isGroupSelected(it) }.flatMap { it.accountIds }.toSet()
            selected - (usable.toSet() - keep)
        } else {
            selected + usable
        }
    }

    suspend fun saveGroup(id: String?, name: String, accountIds: List<String>) {
        val group = AccountGroup(id ?: "g" + Random.nextLong(Long.MAX_VALUE).toString(36), name, accountIds)
        withContext(Dispatchers.Default) { manager.saveGroup(group) }
        groups = withContext(Dispatchers.Default) { manager.groups() }
    }

    suspend fun removeGroup(group: AccountGroup) {
        withContext(Dispatchers.Default) { manager.removeGroup(group.id) }
        groups = withContext(Dispatchers.Default) { manager.groups() }
    }

    fun toggle(id: String) {
        selected = if (id in selected) selected - id else selected + id
    }

    /** Zeichen fuer alle Konten zaehlen; Mastodon laedt dabei einmalig das Instanz-Limit. */
    suspend fun updateChecks() {
        val current = text
        val currentImages = images
        val attachments = currentImages.map { it.toAttachment() }
        val problems = if (attachments.isEmpty()) emptyMap() else coroutineScope {
            targets.map { (id, t) -> async { id to runCatching { t.checkImages(attachments) }.getOrDefault(emptyList()) } }.awaitAll()
        }.toMap()
        if (currentImages == images) imageProblems = problems
        val result = coroutineScope {
            targets.map { (id, t) ->
                async { id to runCatching { t.checkLength(current) }.getOrNull() }
            }.awaitAll()
        }.mapNotNull { (id, c) -> c?.let { id to it } }.toMap()
        val split = if (!settings.splitThreads) emptyMap() else coroutineScope {
            result.filterValues { !it.ok }.keys.mapNotNull { id -> targets[id]?.let { id to it } }.map { (id, t) ->
                async { id to runCatching { Crossposter.splitForThread(t, current) }.getOrNull() }
            }.awaitAll()
        }.mapNotNull { (id, p) -> p?.let { id to it } }.toMap()
        if (current == text) {
            checks = result
            threads = split
        }
    }

    suspend fun post() {
        if (!canPost) return
        posting = true
        results = emptyList()
        try {
            val chosen = accounts.filter { it.id in selected }.mapNotNull { targets[it.id] }
            val post = Post(
                text.trim(),
                language = language.trim().ifEmpty { null },
                images = images.map { it.toAttachment() },
                splitIntoThread = settings.splitThreads,
            )
            val r = Crossposter(chosen).post(post)
            results = r
            if (r.all { it is PostResult.Success }) {
                text = ""
                images = emptyList()
                imageProblems = emptyMap()
            }
            // Nur ablegen, was mindestens einmal veroeffentlicht wurde; sonst steht der Entwurf ja noch da.
            if (r.any { it is PostResult.Success }) {
                changeArchive("Gepostet, aber nicht archiviert") { postArchive.add(post, r, settings.archiveSize) }
            }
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
