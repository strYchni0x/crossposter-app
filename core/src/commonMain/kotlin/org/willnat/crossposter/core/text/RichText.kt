package org.willnat.crossposter.core.text

/** Ein Treffer im Text: [start] inklusive, [end] exklusive (Char-Indizes), [value] ohne Praefix. */
data class TextSpan(val start: Int, val end: Int, val value: String)

object RichText {
    private val urlRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private const val TRAILING_PUNCTUATION = ".,;:!?'\"»«“”„’"

    private val tagRegex = Regex("""(?<=^|\s)[#＃]([\p{L}\p{N}_]*[\p{L}_][\p{L}\p{N}_]*)""")

    private val mentionRegex = Regex(
        """(?<=^|[\s(])@((?:[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?\.)+[a-zA-Z](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?)(?![\w@.-]*@)""",
    )

    fun findLinks(text: String): List<TextSpan> = urlRegex.findAll(text).mapNotNull { m ->
        var url = m.value
        while (url.isNotEmpty()) {
            val last = url.last()
            url = when {
                last in TRAILING_PUNCTUATION -> url.dropLast(1)
                last == ')' && url.count { it == '(' } < url.count { it == ')' } -> url.dropLast(1)
                else -> break
            }
        }
        val host = url.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }
        if (host.isEmpty()) null else TextSpan(m.range.first, m.range.first + url.length, url)
    }.toList()

    fun findHashtags(text: String): List<TextSpan> = tagRegex.findAll(text)
        .map { TextSpan(it.range.first, it.range.last + 1, it.groupValues[1]) }
        .filter { graphemeCount(it.value) <= 64 }
        .toList()

    /** Bluesky-Erwaehnungen wie @name.bsky.social (Value ohne @). */
    fun findMentions(text: String): List<TextSpan> = mentionRegex.findAll(text)
        .map { TextSpan(it.range.first, it.range.last + 1, it.groupValues[1]) }
        .toList()

    fun overlaps(a: TextSpan, b: TextSpan): Boolean = a.start < b.end && b.start < a.end
}
