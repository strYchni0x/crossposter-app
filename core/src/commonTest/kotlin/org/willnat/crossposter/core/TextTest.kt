package org.willnat.crossposter.core

import kotlinx.coroutines.test.runTest
import org.willnat.crossposter.core.bluesky.ByteSlice
import org.willnat.crossposter.core.bluesky.FacetFeature
import org.willnat.crossposter.core.bluesky.buildFacets
import org.willnat.crossposter.core.mastodon.MastodonText
import org.willnat.crossposter.core.text.RichText
import org.willnat.crossposter.core.text.graphemeCount
import kotlin.test.Test
import kotlin.test.assertEquals

class TextTest {

    @Test
    fun graphemesCountEmojiSequencesOnce() {
        assertEquals(1, graphemeCount("👨‍👩‍👧"))
        assertEquals(1, graphemeCount("🇩🇪"))
        assertEquals(5, graphemeCount("Grüße"))
        assertEquals(0, graphemeCount(""))
    }

    @Test
    fun linksDropTrailingPunctuation() {
        val links = RichText.findLinks("Siehe https://example.com/a?x=1. Und (https://de.wikipedia.org/wiki/Diepholz_(Stadt)).")
        assertEquals(listOf("https://example.com/a?x=1", "https://de.wikipedia.org/wiki/Diepholz_(Stadt)"), links.map { it.value })
    }

    @Test
    fun hashtagsAndMentions() {
        val text = "Hallo @alice.bsky.social und @bob@mastodon.social #Diepholz #2026 x#nein"
        assertEquals(listOf("Diepholz"), RichText.findHashtags(text).map { it.value })
        assertEquals(listOf("alice.bsky.social"), RichText.findMentions(text).map { it.value })
    }

    @Test
    fun facetsUseUtf8ByteOffsets() = runTest {
        val text = "Grüße 👋 @alice.bsky.social https://example.com/ä #Möwe"
        val facets = buildFacets(text) { handle -> if (handle == "alice.bsky.social") "did:plc:alice" else null }

        // "Grüße 👋 " = G r ü(2) ß(2) e space 👋(4) space = 13 Bytes
        assertEquals(ByteSlice(13, 31), facets[0].index)
        assertEquals(FacetFeature.Mention("did:plc:alice"), facets[0].features.single())

        val link = facets[1]
        assertEquals(FacetFeature.Link("https://example.com/ä"), link.features.single())
        assertEquals(32, link.index.byteStart)
        assertEquals(32 + "https://example.com/ä".encodeToByteArray().size, link.index.byteEnd)

        val tag = facets[2]
        assertEquals(FacetFeature.Tag("Möwe"), tag.features.single())
        assertEquals(text.encodeToByteArray().size, tag.index.byteEnd)
    }

    @Test
    fun unresolvedMentionsGetNoFacet() = runTest {
        assertEquals(emptyList(), buildFacets("Hi @gibtsnicht.example") { null })
    }

    @Test
    fun hashtagInsideUrlIsNotATag() = runTest {
        val facets = buildFacets("https://example.com/seite #anker") { null }
        assertEquals(2, facets.size)
        val facetsInUrl = buildFacets("https://example.com/seite?q=a #b") { null }
        assertEquals(listOf("b"), facetsInUrl.mapNotNull { (it.features.single() as? FacetFeature.Tag)?.tag })
    }

    @Test
    fun mastodonCountsUrlsAsFixedLength() {
        val longUrl = "https://example.com/" + "a".repeat(100)
        assertEquals(6 + 23, MastodonText.count("Lies: $longUrl"))
        assertEquals("Hallo @bob".length, MastodonText.count("Hallo @bob@mastodon.social"))
        assertEquals(1, MastodonText.count("🇩🇪"))
    }
}
