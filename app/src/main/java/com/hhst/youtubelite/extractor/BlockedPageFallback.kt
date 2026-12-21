package com.hhst.youtubelite.extractor

import com.hhst.youtubelite.data.media.CONSENT_COOKIE
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.IOException
import java.net.URI

/**
 * The public web configuration without the watch page. YouTube can bounce that page to a consent
 * or traffic check while the player API keeps answering, and playback needs only a visitor id,
 * the web client version and the current player script. Two small public files carry those.
 */
internal object BlockedPageFallback {
    const val WORKER_URL = "https://www.youtube.com/sw.js_data"
    const val IFRAME_URL = "https://www.youtube.com/iframe_api"

    /** The page itself was refused. Cancellations, deadlines and transport errors are not. */
    fun refused(failure: IOException): Boolean = when (failure) {
        is PageHttpException -> failure.status in setOf(403, 429) || failure.status >= 500
        else -> failure.message in setOf("PAGE_REDIRECT_ORIGIN", "PAGE_REDIRECT_LIMIT")
    }

    /** A fixed label for the log; never the address itself, which can carry identifiers. */
    fun redirectKind(location: String?): String {
        val uri = location?.let { runCatching { URI(it) }.getOrNull() }
        val host = uri?.host.orEmpty()
        return when {
            host.startsWith("consent.") -> "CONSENT"
            uri?.path.orEmpty().startsWith("/sorry") -> "TRAFFIC_CHECK"
            host.startsWith("accounts.") -> "ACCOUNTS"
            host.isEmpty() || host == "youtube.com" || host.endsWith(".youtube.com") -> "YOUTUBE"
            else -> "OTHER"
        }
    }

    /**
     * Adds the consent answer when YouTube still has none for this device (no SOCS cookie, or the
     * "CAA" pending value). A signed-in browser already answered with its account.
     */
    fun withConsent(cookies: String): String {
        if (YoutubeSessionProvider.authCookies(cookies).isNotEmpty()) return cookies
        val parts = cookies.split(';').map(String::trim).filter(String::isNotEmpty)
        val answer = parts.firstOrNull { it.startsWith("SOCS=") }?.substringAfter('=')
        if (answer != null && !answer.startsWith("CAA")) return cookies
        return (parts.filterNot { it.startsWith("SOCS=") } + CONSENT_COOKIE).joinToString("; ")
    }

    /** Null when neither file carries anything playback can use. Always a signed-out configuration. */
    fun configuration(worker: String?, iframeApi: String?): JsonObject? {
        val fields = LinkedHashMap<String, JsonElement>()
        iframeApi?.let(PLAYER::find)?.let {
            fields["PLAYER_JS_URL"] = JsonPrimitive(
                "${YoutubeSessionProvider.ORIGIN}/s/player/${it.groupValues[1]}/player_ias.vflset/en_US/base.js")
        }
        worker?.let(::workerClient)?.let { (visitor, version) ->
            fields["VISITOR_DATA"] = JsonPrimitive(visitor)
            fields["INNERTUBE_CONTEXT"] = jsonObjectOf("client" to jsonObjectOf("clientName" to "WEB",
                "clientVersion" to version, "visitorData" to visitor, "hl" to "en", "gl" to "US"))
        }
        if (fields.isEmpty()) return null
        fields["LOGGED_IN"] = JsonPrimitive(false)
        return JsonObject(fields)
    }

    /** Visitor id and web client version from the service worker's positional device record. */
    private fun workerClient(body: String): Pair<String, String>? {
        val root = runCatching { parseJson(body.trimStart().removePrefix(")]}'")) }.getOrNull()
        val device = root.at(0).at(2).at(0).at(0) as? JsonArray ?: return null
        val visitor = device.at(13).asText?.takeIf { it.isNotBlank() && it.length <= 4096 } ?: return null
        val version = device.at(16).asText?.takeIf(VERSION::matches) ?: return null
        return visitor to version
    }

    private fun JsonElement?.at(index: Int): JsonElement? = (this as? JsonArray)?.getOrNull(index)

    private val PLAYER = Regex("""\\?/s\\?/player\\?/([0-9a-zA-Z_-]+)\\?/""")
    private val VERSION = Regex("""\d+\.\d{8}\.[\d.]+""")
}
