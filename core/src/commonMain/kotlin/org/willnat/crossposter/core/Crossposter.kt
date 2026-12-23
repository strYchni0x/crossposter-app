package org.willnat.crossposter.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.willnat.crossposter.core.text.ThreadSplitter

/** Postet einen Beitrag parallel an mehrere Ziele. Ein Fehler bei einem Ziel stoppt die anderen nicht. */
class Crossposter(private val targets: List<PostTarget>) {

    suspend fun checkLength(text: String): List<Pair<Account, LengthCheck>> = coroutineScope {
        targets.map { t -> async { t.account to t.checkLength(text) } }.awaitAll()
    }

    suspend fun post(post: Post): List<PostResult> {
        require(post.text.isNotBlank() || post.images.isNotEmpty()) { "Der Beitrag ist leer." }
        return coroutineScope { targets.map { t -> async { postTo(t, post) } }.awaitAll() }
    }

    private suspend fun postTo(target: PostTarget, post: Post): PostResult = try {
        val check = target.checkLength(post.text)
        val imageProblems = if (post.images.isEmpty()) emptyList() else target.checkImages(post.images)
        when {
            !check.ok && !post.splitIntoThread ->
                PostResult.Failure(target.account, "Text zu lang: ${check.count}/${check.limit} Zeichen")
            imageProblems.isNotEmpty() -> PostResult.Failure(target.account, imageProblems.joinToString(" "))
            check.ok -> PostResult.Success(target.account, target.publish(post).url)
            else -> postThread(target, post, splitForThread(target, post.text))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PostResult.Failure(target.account, errorText(e))
    }

    /** Teile nacheinander, jeder als Antwort auf den vorigen. Faellt einer aus, bleibt der Anfang stehen. */
    private suspend fun postThread(target: PostTarget, post: Post, parts: List<String>): PostResult {
        var root: PostRef? = null
        var parent: PostRef? = null
        parts.forEachIndexed { i, text ->
            val part = post.copy(text = text, images = if (i == 0) post.images else emptyList())
            val ref = try {
                target.publish(part, root?.let { ReplyTo(it, parent!!) })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (root == null) throw e
                return PostResult.Failure(
                    target.account,
                    "Teil ${i + 1}/${parts.size} fehlgeschlagen: ${errorText(e)} Die Teile davor sind online.",
                    url = root!!.url,
                )
            }
            if (root == null) root = ref
            parent = ref
        }
        return PostResult.Success(target.account, root!!.url, parts.size)
    }

    private fun errorText(e: Exception) = e.message ?: e::class.simpleName ?: "Unbekannter Fehler"

    companion object {
        /** Thread-Teile fuer [target]; passt der Text, ist es genau ein Teil ohne Nummer. */
        suspend fun splitForThread(target: PostTarget, text: String): List<String> =
            ThreadSplitter.split(text) { target.checkLength(it).ok }
    }
}
