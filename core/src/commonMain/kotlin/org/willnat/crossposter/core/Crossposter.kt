package org.willnat.crossposter.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** Postet einen Beitrag parallel an mehrere Ziele. Ein Fehler bei einem Ziel stoppt die anderen nicht. */
class Crossposter(private val targets: List<PostTarget>) {

    suspend fun checkLength(text: String): List<Pair<Account, LengthCheck>> = coroutineScope {
        targets.map { t -> async { t.account to t.checkLength(text) } }.awaitAll()
    }

    suspend fun post(post: Post): List<PostResult> {
        require(post.text.isNotBlank()) { "Der Beitrag ist leer." }
        return coroutineScope { targets.map { t -> async { postTo(t, post) } }.awaitAll() }
    }

    private suspend fun postTo(target: PostTarget, post: Post): PostResult = try {
        val check = target.checkLength(post.text)
        if (!check.ok) {
            PostResult.Failure(target.account, "Text zu lang: ${check.count}/${check.limit} Zeichen")
        } else {
            PostResult.Success(target.account, target.post(post))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PostResult.Failure(target.account, e.message ?: e::class.simpleName ?: "Unbekannter Fehler")
    }
}
