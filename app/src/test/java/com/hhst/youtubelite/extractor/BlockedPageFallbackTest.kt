package com.hhst.youtubelite.extractor

import com.hhst.youtubelite.data.media.CONSENT_COOKIE
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** YouTube bounced every watch page off youtube.com on 2026-12-21, and no video could start. */
class BlockedPageFallbackTest {
    private val device = (0..20).joinToString(",") {
        when (it) { 13 -> "\"visitor%3D\""; 16 -> "\"2.20261217.11.00\""; else -> "null" }
    }
    private val worker = ")]}'\n\n[[\"yt.sw.adr\",null,[[[$device],null,2],\"key\"]]]"
    private val iframe = "var scriptUrl = 'https:\\/\\/www.youtube.com\\/s\\/player\\/e03ac44d\\/www-widgetapi.vflset\\/www-widgetapi.js';"

    @Test fun publicFilesGiveAPlayableSignedOutConfiguration() {
        val config = requireNotNull(BlockedPageFallback.configuration(worker, iframe))
        assertEquals("visitor%3D", config.text("VISITOR_DATA"))
        assertEquals("2.20261217.11.00", config.obj("INNERTUBE_CONTEXT").obj("client").text("clientVersion"))
        assertFalse(config.flag("LOGGED_IN", true))
        assertEquals("https://www.youtube.com/s/player/e03ac44d/tv-player-ias.vflset/tv-player-ias.js",
            challengePlayerUrl(config.text("PLAYER_JS_URL")!!))
    }

    @Test fun oneMissingOrChangedFileStillGivesTheOther() {
        val script = requireNotNull(BlockedPageFallback.configuration("<html>changed</html>", iframe))
        assertTrue(script.containsKey("PLAYER_JS_URL"))
        assertFalse(script.containsKey("VISITOR_DATA"))
        val visitor = requireNotNull(BlockedPageFallback.configuration(worker, null))
        assertFalse(visitor.containsKey("PLAYER_JS_URL"))
        assertEquals("visitor%3D", visitor.text("VISITOR_DATA"))
        assertNull(BlockedPageFallback.configuration(null, "nothing here"))
    }

    @Test fun onlyARefusedPageUsesTheFallback() {
        assertTrue(BlockedPageFallback.refused(IOException("PAGE_REDIRECT_ORIGIN")))
        assertTrue(BlockedPageFallback.refused(PageHttpException("PAGE", 429, 0)))
        assertFalse(BlockedPageFallback.refused(PageHttpException("PAGE", 404, 0)))
        for (code in listOf("SESSION_CHANGED_OR_CANCELLED", "EXTRACTION_DEADLINE", "timeout"))
            assertFalse(BlockedPageFallback.refused(IOException(code)))
    }

    @Test fun consentIsAnsweredOnlyWhileYoutubeHasNoAnswer() {
        assertEquals(CONSENT_COOKIE, BlockedPageFallback.withConsent(""))
        assertEquals("PREF=f; $CONSENT_COOKIE", BlockedPageFallback.withConsent("SOCS=CAAaBgiA; PREF=f"))
        assertEquals("PREF=f; SOCS=CAI", BlockedPageFallback.withConsent("PREF=f; SOCS=CAI"))
        assertEquals("SAPISID=a; PREF=f", BlockedPageFallback.withConsent("SAPISID=a; PREF=f"))
    }

    @Test fun theLogNamesTheKindOfRedirectAndNeverItsAddress() {
        assertEquals("CONSENT", BlockedPageFallback.redirectKind("https://consent.youtube.com/m?continue=x"))
        assertEquals("TRAFFIC_CHECK", BlockedPageFallback.redirectKind("https://www.google.com/sorry/index?q=x"))
        assertEquals("ACCOUNTS", BlockedPageFallback.redirectKind("https://accounts.google.com/ServiceLogin"))
        assertEquals("YOUTUBE", BlockedPageFallback.redirectKind("/watch?v=x"))
        assertEquals("OTHER", BlockedPageFallback.redirectKind("https://example.test/"))
    }
}
