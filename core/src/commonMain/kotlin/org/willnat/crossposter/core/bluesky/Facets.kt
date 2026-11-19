package org.willnat.crossposter.core.bluesky

import org.willnat.crossposter.core.text.RichText
import org.willnat.crossposter.core.text.TextSpan

/**
 * Erzeugt Bluesky-Facets fuer Links, Erwaehnungen und Hashtags.
 * Erwaehnungen, deren Handle sich nicht aufloesen laesst, bleiben normaler Text.
 */
suspend fun buildFacets(text: String, resolveHandle: suspend (String) -> String?): List<Facet> {
    val links = RichText.findLinks(text)
    fun insideLink(span: TextSpan) = links.any { RichText.overlaps(it, span) }

    val facets = mutableListOf<Facet>()
    links.forEach { facets += Facet(byteSlice(text, it), listOf(FacetFeature.Link(it.value))) }
    RichText.findMentions(text).filterNot(::insideLink).forEach { span ->
        resolveHandle(span.value)?.let { did ->
            facets += Facet(byteSlice(text, span), listOf(FacetFeature.Mention(did)))
        }
    }
    RichText.findHashtags(text).filterNot(::insideLink).forEach {
        facets += Facet(byteSlice(text, it), listOf(FacetFeature.Tag(it.value)))
    }
    return facets.sortedBy { it.index.byteStart }
}

internal fun utf8Offset(text: String, charIndex: Int): Int =
    text.substring(0, charIndex).encodeToByteArray().size

internal fun byteSlice(text: String, span: TextSpan) =
    ByteSlice(utf8Offset(text, span.start), utf8Offset(text, span.end))
