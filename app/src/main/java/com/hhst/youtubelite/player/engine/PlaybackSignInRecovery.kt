package com.hhst.youtubelite.player.engine

import com.hhst.youtubelite.extractor.PlaybackResolutionException
import com.liskovsoft.youtubeapi.videoinfo.V2.RequestFailure

/**
 * A signed-in TV once failed every video with "YouTube requires verification" while the phone,
 * on the same network and account, played fine; signing out and back in fixed it. The saved
 * sign-in had gone stale without being revoked. On such a failure the engine renews the
 * sign-in once and retries; when that does not help, the message says to sign in again.
 */
internal object PlaybackSignInRecovery {
    /** One renewal per this window, so a real network block cannot loop renewals. */
    const val WINDOW_MS = 10 * 60_000L

    fun staleSignIn(t: Throwable): Boolean = generateSequence(t) { it.cause }.take(12)
        .filterIsInstance<PlaybackResolutionException>()
        .any { it.error.kind == RequestFailure.VERIFICATION || it.error.kind == RequestFailure.AUTH }

    private fun recent(nowMs: Long, renewedAtMs: Long?) = renewedAtMs != null && nowMs - renewedAtMs in 0 until WINDOW_MS

    /** Renew and retry: signed in, the failure looks like a stale session, and no renewal ran lately. */
    fun shouldRenew(t: Throwable, signedIn: Boolean, nowMs: Long, renewedAtMs: Long?): Boolean =
        signedIn && staleSignIn(t) && !recent(nowMs, renewedAtMs)

    /** A renewal already ran and the same kind of failure came back: only a new sign-in can help. */
    fun askToSignInAgain(t: Throwable, signedIn: Boolean, nowMs: Long, renewedAtMs: Long?): Boolean =
        signedIn && staleSignIn(t) && recent(nowMs, renewedAtMs)
}
