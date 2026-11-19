package org.willnat.crossposter.core.mastodon

import org.willnat.crossposter.core.text.RichText
import org.willnat.crossposter.core.text.graphemeCount

/**
 * Zaehlt wie Mastodon: jeder Link zaehlt pauschal [urlLength] Zeichen,
 * bei @name@instanz zaehlt nur @name.
 */
object MastodonText {
    private val remoteMention = Regex("""(?<=^|[^/\w])@(\w+(?:[.-]+\w+)*)@[\w.-]+\w""")

    fun count(text: String, urlLength: Int = StatusLimits.DEFAULT_URL_LENGTH): Int {
        val withoutUrls = buildString {
            var pos = 0
            for (link in RichText.findLinks(text)) {
                append(text, pos, link.start)
                repeat(urlLength) { append('x') }
                pos = link.end
            }
            append(text, pos, text.length)
        }
        val withoutDomains = remoteMention.replace(withoutUrls) { "@" + it.groupValues[1] }
        return graphemeCount(withoutDomains)
    }
}
