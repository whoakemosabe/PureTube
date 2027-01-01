package com.hhst.youtubelite.player.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackAttemptTest {
    @Test fun recoveryBudgetsAreIndependentAndCannotBeGrantedTwice() {
        val attempt = PlaybackAttempt("video-a")

        assertTrue(attempt.tryTransportManifest())
        assertTrue(attempt.tryLightRefresh())
        assertEquals(0, attempt.fullRefreshes)
        assertTrue(attempt.tryFullRefresh())
        assertTrue(attempt.tryBackup())

        repeat(3) {
            assertFalse(attempt.tryTransportManifest())
            assertFalse(attempt.tryLightRefresh())
            assertFalse(attempt.tryFullRefresh())
            assertFalse(attempt.tryBackup())
        }
        assertEquals(1, attempt.lightRefreshes)
        assertEquals(1, attempt.fullRefreshes)
    }

    @Test fun theMainClientIsAskedOnceMoreBeforeTheFullRefresh() {
        val attempt = PlaybackAttempt("video-a")
        assertTrue(attempt.tryFreshAnswer())
        assertFalse(attempt.tryFreshAnswer())
        // Nothing of the old chain is used up by it.
        assertFalse(attempt.tryBackup())
        assertTrue(attempt.tryFullRefresh())
        assertTrue(attempt.tryBackup())

        assertTrue(attempt.played(60_000))
        assertTrue(attempt.tryFreshAnswer())
        // Once the full refresh has run there is no going back to it.
        val later = PlaybackAttempt("video-b")
        assertTrue(later.tryFullRefresh())
        assertFalse(later.tryFreshAnswer())
    }

    @Test fun backupIsOnlyAvailableAfterAFullRefreshAndStaysConsumedWithoutACandidate() {
        val attempt = PlaybackAttempt("video-a")
        assertFalse(attempt.tryBackup())
        assertFalse(attempt.backupAttempted)
        assertTrue(attempt.tryFullRefresh())

        assertTrue(attempt.tryBackup())
        // The engine may find no compatible candidate; that does not grant another lookup.
        assertTrue(attempt.backupAttempted)
        assertFalse(attempt.tryBackup())
    }

    @Test fun explicitRetryOrAnotherVideoStartsWithFreshBudgetsAndHistory() {
        val old = PlaybackAttempt("video-a")
        old.tryLightRefresh()
        old.tryFullRefresh()
        old.tryBackup()
        old.tryTransportManifest()
        old.recordRecovery(mapOf("reason" to "HTTP_403"))

        for (video in listOf("video-a", "video-b")) {
            val fresh = PlaybackAttempt(video)
            assertEquals(video, fresh.videoId)
            assertEquals(0, fresh.lightRefreshes)
            assertEquals(0, fresh.fullRefreshes)
            assertFalse(fresh.backupAttempted)
            assertFalse(fresh.transportManifestAttempted)
            assertTrue(fresh.history.isEmpty())
            assertNotEquals(old.diagnosticRoot.traceId, fresh.diagnosticRoot.traceId)
            assertTrue(fresh.tryLightRefresh())
            assertTrue(fresh.tryFullRefresh())
        }
        assertEquals(1, old.fullRefreshes)
        assertEquals(1, old.history.size)
    }

    @Test fun sourceGenerationsShareTheAttemptsDiagnosticRootAndConsumedBudget() {
        val attempt = PlaybackAttempt("video-a")
        val initial = attempt.diagnosticRoot.child().copy(generation = 1)
        assertTrue(attempt.tryFullRefresh())
        val recovery = attempt.diagnosticRoot.child().copy(generation = 2)

        assertEquals("video-a", initial.videoId)
        assertEquals(initial.videoId, recovery.videoId)
        assertEquals(initial.traceId, recovery.traceId)
        assertEquals(attempt.diagnosticRoot.operationId, recovery.parentOperationId)
        assertNotEquals(initial.operationId, recovery.operationId)
        assertFalse(attempt.tryFullRefresh())
    }

    @Test fun recoveryHistoryKeepsTheLatestSixEntriesAndStableSnapshots() {
        val attempt = PlaybackAttempt("video-a")
        val fields = mutableMapOf<String, Any?>("step" to 0)
        attempt.recordRecovery(fields)
        val earlier = attempt.history
        fields["step"] = "changed"
        for (step in 1..7) attempt.recordRecovery(mapOf("step" to step))

        assertEquals(listOf(mapOf("step" to 0)), earlier)
        assertEquals((2..7).toList(), attempt.history.map { it["step"] })
    }

    @Test fun recoveredPlaybackThatPlaysAMinuteGetsItsBudgetsBack() {
        val attempt = PlaybackAttempt("video-a")
        assertTrue(attempt.tryLightRefresh())
        assertTrue(attempt.tryFullRefresh())
        assertTrue(attempt.tryBackup())
        assertTrue(attempt.tryTransportManifest())

        assertFalse(attempt.played(59_750))
        assertFalse(attempt.tryLightRefresh())
        assertTrue(attempt.played(250))

        // A later, unrelated 403 deep into a long video gets the whole chain again.
        assertTrue(attempt.tryLightRefresh())
        assertTrue(attempt.tryFullRefresh())
        assertTrue(attempt.tryBackup())
        assertTrue(attempt.tryTransportManifest())
    }

    @Test fun playedTimeWithoutARecoveryChangesNothing() {
        val attempt = PlaybackAttempt("video-a")
        assertFalse(attempt.played(120_000))
        assertTrue(attempt.tryLightRefresh())
        assertFalse(attempt.tryLightRefresh())
        assertFalse(attempt.played(0))
    }

    @Test fun adaptiveRestoreAfterAMuxedFallbackIsGrantedOnce() {
        val attempt = PlaybackAttempt("video-a")
        attempt.recovering()
        assertTrue(attempt.played(60_000))
        assertTrue(attempt.tryRestoreAdaptive())
        attempt.recovering()
        assertTrue(attempt.played(60_000))
        assertFalse(attempt.tryRestoreAdaptive())
    }

    @Test fun liveRejoinIsBoundedAndComesBackAfterHealthyPlayback() {
        val attempt = PlaybackAttempt("live")
        repeat(3) { assertTrue(attempt.tryLiveRejoin()) }
        assertFalse(attempt.tryLiveRejoin())
        assertTrue(attempt.played(60_000))
        assertTrue(attempt.tryLiveRejoin())
    }
}
