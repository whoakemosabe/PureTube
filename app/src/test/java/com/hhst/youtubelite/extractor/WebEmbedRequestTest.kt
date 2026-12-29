package com.hhst.youtubelite.extractor

import com.liskovsoft.youtubeapi.videoinfo.V2.HttpRequest
import com.liskovsoft.youtubeapi.videoinfo.V2.PlayerClient
import com.liskovsoft.youtubeapi.videoinfo.V2.RequestContext
import com.liskovsoft.youtubeapi.videoinfo.V2.playerQuery
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class WebEmbedRequestTest {
    private val id = "abcdefghijk"
    private val page = """<script>ytcfg.set({"VISITOR_DATA":"embed-visitor","WEB_PLAYER_CONTEXT_CONFIGS":
        {"WEB_PLAYER_CONTEXT_CONFIG_ID_EMBEDDED_PLAYER":{"jsUrl":"/s/player/cafe1234/player_embed_es6.vflset/en_US/base.js",
        "encryptedHostFlags":"host-flags"}}})</script>"""

    private fun request(client: PlayerClient) = playerQuery(client, id, "session-visitor", 7)
        .let { HttpRequest("POST", it.url, it.headers, it.body) }

    @Test fun readsTheEmbedPage() {
        val config = parseWebEmbedConfig(page)!!
        assertEquals("embed-visitor", config.visitor)
        assertEquals("host-flags", config.hostFlags)
        assertEquals("https://www.youtube.com/s/player/cafe1234/player_embed_es6.vflset/en_US/base.js", config.scriptUrl)
        assertNull(parseWebEmbedConfig("<html>unavailable</html>"))
        assertNull(parseWebEmbedConfig(page.replace("encryptedHostFlags", "other")))
    }

    @Test fun theRequestCarriesThePagesDetails() {
        val sent = webEmbedRequest(request(PlayerClient.WEB_EMBED), parseWebEmbedConfig(page)!!, 20802)
        val body = parseJson(sent.body) as JsonObject
        val content = body.obj("playbackContext").obj("contentPlaybackContext")
        assertEquals("host-flags", content.text("encryptedHostFlags"))
        assertEquals("20802", content.text("signatureTimestamp"))
        assertEquals("https://www.reddit.com/", body.obj("context").obj("thirdParty").text("embedUrl"))
        assertEquals("embed-visitor", body.obj("context").obj("client").text("visitorData"))
        assertEquals("WEB_EMBEDDED_PLAYER", body.obj("context").obj("client").text("clientName"))
        assertEquals(id, body.text("videoId"))
        assertEquals(listOf("embed-visitor"), sent.headers.filterKeys { it.equals("x-goog-visitor-id", true) }.values.toList())
    }

    @Test fun onlyTheEmbeddedPlayerIsChanged() {
        assertTrue(isWebEmbedPlayerRequest(request(PlayerClient.WEB_EMBED)))
        PlayerClient.entries.filter { it != PlayerClient.WEB_EMBED }.forEach { assertFalse(it.name, isWebEmbedPlayerRequest(request(it))) }
    }

    /** Every other client refuses, so the walk reaches the embedded player and plays its answer. */
    @Test fun theEmbedAnswerIsSolvedWithItsOwnScript() {
        val solvedWith = mutableListOf<String>()
        val pages = mutableListOf<String>()
        val solver = object : SignatureSolver {
            override fun signatureTimestamp(playerUrl: String, context: ExtractionContext) = if ("cafe1234" in playerUrl) 20802 else 1
            override fun playerScript(playerUrl: String, context: ExtractionContext) = "signatureTimestamp:1"
            override fun solve(playerUrl: String, signatures: Set<String>, throttles: Set<String>, context: ExtractionContext): SignatureSolver.Solutions {
                solvedWith += playerUrl
                return SignatureSolver.Solutions(emptyMap(), throttles.associateWith { "solved" })
            }
        }
        val tokens = object : PoTokenMinter {
            override fun mint(request: PoTokenMinter.TokenRequest, context: ExtractionContext): PoTokenMinter.Token {
                check(request.client != StreamClient.WEB_EMBED) { "the session's token does not belong to the embed visitor" }
                return PoTokenMinter.Token("token", Long.MAX_VALUE)
            }
            override fun invalidate(scope: String) = Unit
        }
        val transport = object : ExtractionTransport {
            override fun get(context: ExtractionContext, url: String, headers: Map<String, List<String>>): PageResponse {
                pages += url
                return PageResponse(200, emptyMap(), page, url)
            }
            override fun post(context: ExtractionContext, url: String, headers: Map<String, List<String>>, body: ByteArray): PageResponse {
                val text = String(body)
                val answer = if ("host-flags" in text && "\"signatureTimestamp\":20802" in text)
                    """{"playabilityStatus":{"status":"OK"},"streamingData":{"formats":[{"itag":18,"mimeType":"video/mp4; codecs=\"avc1.42001E, mp4a.40.2\"","height":360,"url":"https://media.example.test/video?n=raw"}]}}"""
                else """{"playabilityStatus":{"status":"ERROR","reason":"This video is unavailable"}}"""
                return PageResponse(200, emptyMap(), answer, url)
            }
        }
        val session = YoutubeWebSession("session", WebAccount.ANONYMOUS, 0, null, null, null, "session-visitor",
            "agent", 0, "https://www.youtube.com/s/player/test/base.js", "test", JsonObject(emptyMap())) { "" }
        val context = ExtractionContext(session, transport, false, false, true, "",
            System.nanoTime() + TimeUnit.SECONDS.toNanos(10), { true }, object : EngineDiagnostics {
                override fun event(stage: String, profile: String, detail: String, elapsedMillis: Long, httpStatus: Int) = Unit
            })
        val resolved = MscPlayback(solver, tokens, { RequestContext(visitor = "session-visitor") })
            .resolve(id, context, null, false, emptySet())
        val format = resolved.stream.formats.single()
        assertEquals(StreamClient.WEB_EMBED, format.requestPlan?.client)
        assertEquals("https://media.example.test/video?n=solved", format.url)
        assertEquals(listOf("https://www.youtube.com/s/player/cafe1234/tv-player-ias.vflset/tv-player-ias.js"), solvedWith)
        assertEquals(1, pages.count { "/embed/$id" in it })
    }
}
