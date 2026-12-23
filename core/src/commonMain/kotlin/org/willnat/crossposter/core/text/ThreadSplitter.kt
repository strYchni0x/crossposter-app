package org.willnat.crossposter.core.text

/**
 * Teilt zu lange Texte in nummerierte Thread-Teile ("…\n\n1/3"). Getrennt wird nur an Leerraum, also nie
 * mitten in Links, Erwaehnungen oder Hashtags; bevorzugt an Absaetzen und Satzenden. Nur ein einzelnes
 * Wort, das allein zu lang ist, wird hart geteilt.
 */
object ThreadSplitter {
    const val MAX_PARTS = 20

    /** Anhang fuer Teil [index] (ab 1) von [total]. */
    fun marker(index: Int, total: Int) = "\n\n$index/$total"

    /**
     * Liefert die fertigen Teile samt Nummer, oder nur [text], wenn er schon passt.
     * [fits] prueft nach den Regeln des Netzwerks, ob ein Beitrag ins Limit passt.
     */
    suspend fun split(text: String, fits: suspend (String) -> Boolean): List<String> {
        val clean = text.trim()
        if (fits(clean)) return listOf(clean)
        // Platz fuer die Nummer reservieren; waechst die Teilzahl um eine Stelle, noch einmal.
        var total = 2
        while (true) {
            val parts = cut(clean, marker(total, total), fits)
            if (parts.size <= total) return parts.mapIndexed { i, p -> p + marker(i + 1, parts.size) }
            require(parts.size <= MAX_PARTS) { "Text ergäbe mehr als $MAX_PARTS Beiträge." }
            total = parts.size
        }
    }

    private suspend fun cut(text: String, reserve: String, fits: suspend (String) -> Boolean): List<String> {
        val parts = mutableListOf<String>()
        var rest = text
        while (rest.isNotEmpty()) {
            if (parts.size > MAX_PARTS) break
            val end = nextEnd(rest) { fits(it + reserve) }
            parts += rest.substring(0, end).trimEnd()
            rest = rest.substring(end).trimStart()
        }
        return parts
    }

    /** Ende (exklusiv) des naechsten Teils von [rest]. */
    private suspend fun nextEnd(rest: String, fits: suspend (String) -> Boolean): Int {
        // Wortenden: hier darf getrennt werden.
        val ends = (1..rest.length).filter { k -> k == rest.length || (rest[k].isWhitespace() && !rest[k - 1].isWhitespace()) }
        val best = lastFitting(ends) { fits(rest.substring(0, it)) }
            ?: return hardEnd(rest, fits)
        if (best == rest.length) return best
        // Lieber frueher an einem Absatz (ab einem Viertel) oder Satzende (ab drei Fuenfteln) trennen.
        fun gapAfter(k: Int) = rest.substring(k).takeWhile { it.isWhitespace() }
        ends.lastOrNull { it <= best && it >= best * 0.25 && gapAfter(it).count { c -> c == '\n' } >= 2 }?.let { return it }
        ends.lastOrNull { it <= best && it >= best * 0.6 && (rest[it - 1] in ".!?…:;" || '\n' in gapAfter(it)) }?.let { return it }
        return best
    }

    /** Ein einzelnes Wort ist zu lang: so viel nehmen, wie passt, ohne ein Zeichen zu zerreissen. */
    private suspend fun hardEnd(rest: String, fits: suspend (String) -> Boolean): Int {
        val ends = (1..rest.length).filter { k -> !rest[k - 1].isHighSurrogate() }
        return lastFitting(ends) { fits(rest.substring(0, it)) }
            ?: throw IllegalArgumentException("Schon ein einzelnes Zeichen passt nicht in einen Beitrag.")
    }

    /** Binaersuche: groesster Wert aus [sorted], fuer den [ok] gilt (ok ist monoton fallend). */
    private suspend fun lastFitting(sorted: List<Int>, ok: suspend (Int) -> Boolean): Int? {
        var lo = 0
        var hi = sorted.size - 1
        var found: Int? = null
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (ok(sorted[mid])) { found = sorted[mid]; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }
}
