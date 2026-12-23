package org.willnat.crossposter.core.bluesky

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonElement

@Serializable
internal data class CreateSessionRequest(val identifier: String, val password: String)

@Serializable
data class BlueskySession(
    val did: String,
    val handle: String,
    val accessJwt: String,
    val refreshJwt: String,
)

@Serializable
internal data class XrpcError(val error: String? = null, val message: String? = null)

@Serializable
internal data class CreateRecordRequest(
    val repo: String,
    val collection: String,
    val record: PostRecord,
)

@Serializable
internal data class CreateRecordResponse(val uri: String, val cid: String)

@Serializable
internal data class ResolveHandleResponse(val did: String)

@Serializable
data class PostRecord(
    val text: String,
    val createdAt: String,
    val facets: List<Facet>? = null,
    val langs: List<String>? = null,
    val embed: ImagesEmbed? = null,
    val reply: ReplyRef? = null,
    @SerialName("\$type") val type: String = "app.bsky.feed.post",
)

/** Antwort im Thread: Wurzel und direkter Vorgaenger, je als AT-URI und CID. */
@Serializable
data class ReplyRef(val root: StrongRef, val parent: StrongRef)

@Serializable
data class StrongRef(val uri: String, val cid: String)

@Serializable
data class ImagesEmbed(
    val images: List<EmbedImage>,
    @SerialName("\$type") val type: String = "app.bsky.embed.images",
)

/** [image] ist das Blob-Objekt aus uploadBlob, unveraendert durchgereicht. */
@Serializable
data class EmbedImage(val alt: String, val image: JsonElement, val aspectRatio: AspectRatio? = null)

@Serializable
data class AspectRatio(val width: Int, val height: Int)

@Serializable
internal data class UploadBlobResponse(val blob: JsonElement)

@Serializable
data class Facet(val index: ByteSlice, val features: List<FacetFeature>)

/** UTF-8-Byte-Offsets: [byteStart] inklusive, [byteEnd] exklusive. */
@Serializable
data class ByteSlice(val byteStart: Int, val byteEnd: Int)

@Serializable
@JsonClassDiscriminator("\$type")
sealed interface FacetFeature {
    @Serializable
    @SerialName("app.bsky.richtext.facet#link")
    data class Link(val uri: String) : FacetFeature

    @Serializable
    @SerialName("app.bsky.richtext.facet#mention")
    data class Mention(val did: String) : FacetFeature

    @Serializable
    @SerialName("app.bsky.richtext.facet#tag")
    data class Tag(val tag: String) : FacetFeature
}
