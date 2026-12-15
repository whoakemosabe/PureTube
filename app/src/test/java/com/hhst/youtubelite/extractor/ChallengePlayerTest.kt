package com.hhst.youtubelite.extractor

import org.junit.Assert.assertEquals
import org.junit.Test

class ChallengePlayerTest {
    @Test fun webPlayerBecomesTheTvBuildOfTheSameVersion() {
        assertEquals("https://www.youtube.com/s/player/6a2b8527/tv-player-ias.vflset/tv-player-ias.js",
            challengePlayerUrl("https://www.youtube.com/s/player/6a2b8527/player_ias.vflset/en_US/base.js"))
        assertEquals("/s/player/6a2b8527/tv-player-ias.vflset/tv-player-ias.js",
            challengePlayerUrl("/s/player/6a2b8527/player_ias.vflset/en_US/base.js"))
    }

    @Test fun theTvBuildStaysAsItIs() {
        val tv = "https://www.youtube.com/s/player/6a2b8527/tv-player-ias.vflset/tv-player-ias.js"
        assertEquals(tv, challengePlayerUrl(tv))
    }

    @Test fun otherUrlsAreLeftAlone() {
        assertEquals("https://www.youtube.com/watch?v=x", challengePlayerUrl("https://www.youtube.com/watch?v=x"))
    }
}
