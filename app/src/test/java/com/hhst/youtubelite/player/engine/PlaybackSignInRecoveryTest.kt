package com.hhst.youtubelite.player.engine

import com.hhst.youtubelite.extractor.PlaybackResolutionException
import com.liskovsoft.youtubeapi.videoinfo.V2.RequestError
import com.liskovsoft.youtubeapi.videoinfo.V2.RequestFailure
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class PlaybackSignInRecoveryTest {
    private fun failure(kind: RequestFailure) = IOException("load", PlaybackResolutionException(RequestError(kind, "x")))

    @Test fun signedInVerificationFailureRenewsOnce() {
        val t = failure(RequestFailure.VERIFICATION)
        assertTrue(PlaybackSignInRecovery.shouldRenew(t, signedIn = true, nowMs = 1_000, renewedAtMs = null))
        assertFalse(PlaybackSignInRecovery.askToSignInAgain(t, signedIn = true, nowMs = 1_000, renewedAtMs = null))
    }

    @Test fun authFailureAlsoRenews() {
        assertTrue(PlaybackSignInRecovery.shouldRenew(failure(RequestFailure.AUTH), true, 1_000, null))
    }

    @Test fun sameFailureRightAfterARenewalAsksToSignInAgain() {
        val t = failure(RequestFailure.VERIFICATION)
        assertFalse(PlaybackSignInRecovery.shouldRenew(t, true, 61_000, 1_000))
        assertTrue(PlaybackSignInRecovery.askToSignInAgain(t, true, 61_000, 1_000))
    }

    @Test fun renewsAgainOnceTheWindowHasPassed() {
        val t = failure(RequestFailure.VERIFICATION)
        val later = 1_000 + PlaybackSignInRecovery.WINDOW_MS
        assertTrue(PlaybackSignInRecovery.shouldRenew(t, true, later, 1_000))
        assertFalse(PlaybackSignInRecovery.askToSignInAgain(t, true, later, 1_000))
    }

    @Test fun signedOutOrOtherFailuresAreLeftAlone() {
        assertFalse(PlaybackSignInRecovery.shouldRenew(failure(RequestFailure.VERIFICATION), false, 1_000, null))
        assertFalse(PlaybackSignInRecovery.askToSignInAgain(failure(RequestFailure.VERIFICATION), false, 61_000, 1_000))
        assertFalse(PlaybackSignInRecovery.shouldRenew(failure(RequestFailure.TRANSPORT), true, 1_000, null))
        assertFalse(PlaybackSignInRecovery.shouldRenew(IOException("plain"), true, 1_000, null))
    }
}
