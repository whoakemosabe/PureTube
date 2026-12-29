package com.hhst.youtubelite.extractor

import com.hhst.youtubelite.data.media.CONSENT_COOKIE
import com.liskovsoft.youtubeapi.videoinfo.V2.HttpRequest
import com.liskovsoft.youtubeapi.videoinfo.V2.PlayerClient
import com.liskovsoft.youtubeapi.videoinfo.V2.playerUserAgent
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * What a video's embed page carries for the embedded player. YouTube answers "This video is
 * unavailable" to an embedded /player request without the page's host flags, the visitor they
 * were issued to and an embedding site.
 */
internal class WebEmbedConfig(
    val visitor: String,
    val hostFlags: String,
    val scriptUrl: String?,
    val readAtMillis: Long = System.currentTimeMillis(),
)

internal const val WEB_EMBED_CONFIG_MS = 30 * 60_000L

/** An outside site: without one the page carries reduced host flags that /player refuses. */
private const val EMBEDDING_SITE = "https://www.reddit.com/"
private const val EMBED_ANCHOR = "WEB_PLAYER_CONTEXT_CONFIG_ID_EMBEDDED_PLAYER"
private val VISITOR = Regex("\"(?:VISITOR_DATA|visitorData)\"\\s*:\\s*\"([^\"]{1,8192})\"")
private val HOST_FLAGS = Regex("\"encryptedHostFlags\"\\s*:\\s*\"([^\"]+)\"")
private val SCRIPT = Regex("\"jsUrl\"\\s*:\\s*\"(/s/player/[^\"]+)\"")

internal val WEB_EMBED_PAGE_HEADERS: Map<String, List<String>> = mapOf(
    "User-Agent" to listOf(playerUserAgent(PlayerClient.WEB_EMBED)),
    "Referer" to listOf(EMBEDDING_SITE),
    "Cookie" to listOf(CONSENT_COOKIE),
)

internal fun webEmbedPage(videoId: String) = "${YoutubeSessionProvider.ORIGIN}/embed/$videoId?html5=1&hl=en&gl=US"

internal fun parseWebEmbedConfig(html: String): WebEmbedConfig? {
    val anchor = html.indexOf(EMBED_ANCHOR)
    if (anchor < 0) return null
    val visitor = VISITOR.find(html)?.groupValues?.get(1) ?: return null
    val flags = HOST_FLAGS.find(html, anchor)?.groupValues?.get(1) ?: return null
    return WebEmbedConfig(visitor, flags, SCRIPT.find(html, anchor)?.let { YoutubeSessionProvider.ORIGIN + it.groupValues[1] })
}

internal fun isWebEmbedPlayerRequest(request: HttpRequest): Boolean = request.method == "POST" &&
    PlayerStoryboard.isPlayerRequest(request.url) && "\"WEB_EMBEDDED_PLAYER\"" in request.body

/** [request] with the page's details; [timestamp] null keeps the one it came with. */
internal fun webEmbedRequest(request: HttpRequest, config: WebEmbedConfig, timestamp: Int?): HttpRequest {
    val root = runCatching { parseJson(request.body) }.getOrNull() as? JsonObject ?: return request
    fun JsonObject.with(vararg fields: Pair<String, JsonElement>) = JsonObject(this + fields)
    val context = root.obj("context")
    val playback = root.obj("playbackContext")
    var content = playback.obj("contentPlaybackContext").with("encryptedHostFlags" to JsonPrimitive(config.hostFlags))
    if (timestamp != null) content = content.with("signatureTimestamp" to JsonPrimitive(timestamp))
    val body = root.with(
        "context" to context.with(
            "client" to context.obj("client").with("visitorData" to JsonPrimitive(config.visitor)),
            "thirdParty" to jsonObjectOf("embedUrl" to EMBEDDING_SITE),
        ),
        "playbackContext" to playback.with("contentPlaybackContext" to content),
    )
    val headers = request.headers.filterKeys { !it.equals("X-Goog-Visitor-Id", true) } + ("X-Goog-Visitor-Id" to config.visitor)
    return request.copy(headers = headers, body = body.toString())
}
