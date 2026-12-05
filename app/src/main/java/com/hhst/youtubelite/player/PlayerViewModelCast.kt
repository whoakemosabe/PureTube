@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.hhst.youtubelite.player

import androidx.lifecycle.viewModelScope
import com.hhst.youtubelite.core.PipSupport
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.player.engine.CastSource
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

internal fun PlayerViewModel.teardownCast() {
    cast.stopCasting()
    cast.endSession()
    onHint(hintCastFailed)
}

internal fun PlayerViewModel.dlnaActive(): Boolean = dlna?.state?.value?.session == true

internal fun PlayerViewModel.isCasting(): Boolean = cast.state.value.chromecastSession || dlnaActive() || tvActive()

internal fun PlayerViewModel.tvActive(): Boolean = tv?.state?.value?.session == true

/**
 * Ends whichever route is active after a receiver error. The engine has
 * already detached (and resumed local unless a recast was in flight).
 */
internal fun PlayerViewModel.teardownCasting() {
    castReloadJob?.cancel()
    castReloadJob = null
    if (dlnaActive()) {
        dlna?.stopCasting()
        dlna?.endSession()
        cast.stopLink()
        onHint(hintCastFailed)
    } else {
        teardownCast()
    }
}

/**
 * Loads the current video on whichever route is active. DLNA needs the
 * muxed pick and a range-served URL from the shared proxy; chromecast
 * keeps the adaptive DASH path. Null = load failed, caller tears down.
 */
internal suspend fun PlayerViewModel.recastToActiveRoute(positionMs: Long): CastSource? {
    val token = playbackRequestSeq
    if (tvActive()) {
        val source = tvSource() ?: return null
        return source.takeIf { tv?.startCasting(it.videoId, it.title, it.author, positionMs) == true && token == playbackRequestSeq }
    }
    if (dlnaActive()) {
        val dlna = dlna ?: return null
        val source = engine.prepareMuxedCastSource() ?: return null
        if (token != playbackRequestSeq || !dlnaActive()) return null
        val streamUrl = cast.dlnaStreamUrl(source, dlna.selectedHost()) ?: return null
        return source.takeIf { dlna.startCasting(source, positionMs, streamUrl) && token == playbackRequestSeq }
    }
    if (!cast.state.value.chromecastSession) return null
    val source = engine.prepareCastSource() ?: return null
    return source.takeIf { cast.startCasting(source, positionMs) }
}

/** What a Puretube TV needs to play the current video: it fetches the streams itself. */
internal fun PlayerViewModel.tvSource(): CastSource? {
    val snapshot = engine.snapshot.value
    val videoId = _uiState.value.videoId ?: snapshot.videoId ?: return null
    val sameVideo = snapshot.videoId == videoId
    return CastSource(
        videoId = videoId,
        title = (if (sameVideo) snapshot.title else _uiState.value.title).ifBlank { _uiState.value.title },
        durationSec = if (sameVideo) snapshot.durationMs / 1000 else 0,
        video = null,
        audio = null,
        author = if (sameVideo) snapshot.author else _uiState.value.author,
    )
}

/**
 * Puretube TV route: connect (or pair with the code the user typed), then hand over the
 * video id and position. One active route, so Chromecast and DLNA yield first.
 */
internal fun PlayerViewModel.startTvCast(deviceId: String, code: String?) {
    val tv = tv ?: return
    tvTransfer?.cancel()
    val token = playbackRequestSeq
    tvTransfer = viewModelScope.launch {
        try {
            val result = tv.connect(deviceId, code)
            if (result != com.hhst.youtubelite.tvlink.TvLinkController.ConnectResult.Connected) {
                if (result is com.hhst.youtubelite.tvlink.TvLinkController.ConnectResult.Failed) {
                    showTvFailure(deviceId, "connect", IllegalStateException(result.reason))
                    onHint(hintCastFailed)
                }
                return@launch
            }
            if (token != playbackRequestSeq) { tv.endSession(); return@launch }
            if (cast.state.value.chromecastSession) {
                userCastStop = true
                detachCastAndResumeLocal(cast.stopCasting(), resume = false)
                cast.endSession()
            }
            if (dlnaActive()) {
                userCastStop = true
                detachCastAndResumeLocal(dlna?.stopCasting() ?: 0L, resume = false)
                dlna?.endSession()
            }
            cast.stopLink()
            val source = tvSource()
            if (source == null) {
                // Nothing is open on the phone yet: the TV waits connected for the first video.
                return@launch
            }
            engine.pause()
            if (tv.startCasting(source.videoId, source.title, source.author, _positionState.longValue)) {
                userCastStop = false
                engine.attachCastPlayer(tv.remotePlayer())
                engine.markReceiverSource(source)
            } else {
                tv.endSession()
                engine.play()
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            showTvFailure(deviceId, "start", error)
            tv.endSession()
        }
    }
}

internal fun PlayerViewModel.showTvFailure(deviceId: String, stage: String, error: Throwable) {
    val device = _uiState.value.castDevices.firstOrNull { it.id == deviceId }
    val report = com.hhst.youtubelite.cast.CastFailureReport.create("PURETUBE_TV", device, _uiState.value.videoId, stage, error)
    _uiState.update { it.copy(castFailure = report) }
}

/**
 * DLNA route selection: no session handshake exists, so the load happens
 * immediately. One active route — a chromecast session and any live link
 * proxy yield before the muxed URL is published.
 */
internal fun PlayerViewModel.startDlnaCast(deviceId: String) {
    val dlna = dlna ?: return
    if (dlna.state.value.session || dlnaTransfer?.isActive == true) onCastStop()
    dlna.selectDevice(deviceId)
    val token = playbackRequestSeq
    val resumeOnFailure = engine.snapshot.value.userWantsPlay
    dlnaTransfer = viewModelScope.launch {
        var stage = "media"
        try {
            if (cast.state.value.chromecastSession) {
                userCastStop = true
                detachCastAndResumeLocal(cast.stopCasting(), resume = false)
                cast.endSession()
            }
            cast.stopLink()
            val source = engine.prepareMuxedCastSource()
            if (token != playbackRequestSeq) return@launch
            if (source == null) {
                showCastFailure(deviceId, "media", IllegalStateException("No compatible combined audio and video stream is available"))
                dlna.endSession()
                onHint(hintCastFailed)
                return@launch
            }
            stage = "proxy"
            val streamUrl = cast.dlnaStreamUrl(source, dlna.selectedHost())
            if (streamUrl == null) {
                showCastFailure(deviceId, "proxy", IllegalStateException("Could not publish media on the local network"))
                dlna.endSession()
                onHint(hintCastFailed)
                return@launch
            }
            engine.pause()
            stage = "start"
            if (dlna.startCasting(source, _positionState.longValue, streamUrl)) {
                if (token != playbackRequestSeq) {
                    dlna.stopCasting()
                    dlna.endSession()
                    cast.stopLink()
                    return@launch
                }
                // Re-arm the remote-stop echo for the new DLNA session: the
                // stale userCastStop from a previous user stop (or from the
                // chromecast yield above) would suppress TV-side teardown.
                userCastStop = false
                engine.attachCastPlayer(dlna.remotePlayer())
                engine.markReceiverSource(source)
            } else {
                val report = dlna.state.value.failure
                if (report != null) _uiState.update { it.copy(castFailure = report) }
                else showCastFailure(deviceId, "start", IllegalStateException("The selected renderer is no longer available"))
                dlna.stopCasting()
                dlna.endSession()
                cast.stopLink()
                onHint(hintCastFailed)
                if (resumeOnFailure) engine.play()
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (token != playbackRequestSeq) return@launch
            showCastFailure(deviceId, stage, error)
            dlna.stopCasting()
            dlna.endSession()
            cast.stopLink()
            if (resumeOnFailure) engine.play()
        }
    }
}

internal fun PlayerViewModel.showCastFailure(deviceId: String, stage: String, error: Throwable) {
    val device = _uiState.value.castDevices.firstOrNull { it.id == deviceId }
    val report = com.hhst.youtubelite.cast.CastFailureReport.create("DLNA", device, _uiState.value.videoId, stage, error)
    _uiState.update { it.copy(castFailure = report) }
}

internal fun PlayerViewModel.detachCastAndResumeLocal(positionMs: Long, resume: Boolean) {
    val keepLocal = engine.attachCastPlayer(null)
    if (!keepLocal && resume) {
        if (positionMs > 0L) engine.seekTo(positionMs)
        engine.play()
    }
}

internal fun PlayerViewModel.pipEnabled(): Boolean = appContext?.let(PipSupport::isSupported) == true &&
    prefs.isEnabled(PreferenceKeys.ENABLE_PIP)

/**
 * Session established: push the current video onto the receiver. Control
 * delegation attaches only on a successful load — a failed load resumes
 * local playback instead of delegating to a dead receiver.
 */
internal fun PlayerViewModel.onCastSessionStarted() {
    // A fresh session re-arms the session-end echo: the user is casting
    // again, so a later TV-side disconnect must hand playback back.
    userCastStop = false
    val token = playbackRequestSeq
    viewModelScope.launch {
        // One active route: a DLNA session yields the proxy to the receiver.
        if (dlnaActive()) {
            dlna?.stopCasting()
            dlna?.endSession()
        }
        val source = engine.prepareCastSource()
        if (token != playbackRequestSeq || !cast.state.value.chromecastSession) return@launch
        if (source == null) { teardownCast(); return@launch }
        engine.pause()
        if (cast.startCasting(source, _positionState.longValue)) {
            engine.attachCastPlayer(cast.remotePlayer())
            engine.markReceiverSource(source)
        } else {
            teardownCast()
            engine.play()
        }
    }
}

/**
 * Quality/audio change while casting: publish a new proxy generation and
 * reload the active receiver at the current position — the adaptive
 * receiver-capable pick for chromecast, the best muxed file for DLNA.
 */
internal fun PlayerViewModel.recastPublishedSource() {
    castReloadJob?.cancel()
    castReloadJob = null
    // A Puretube TV picks its own formats: a local quality change has nothing to resend.
    if (tvActive()) return
    if (dlnaActive()) {
        val dlna = dlna ?: return
        val token = playbackRequestSeq
        val remote = dlna.remotePlayer() ?: return
        val position = remote.currentPosition
        val autoplay = remote.playWhenReady
        castReloadJob = viewModelScope.launch {
            val source = engine.currentMuxedCastSource() ?: return@launch
            val streamUrl = cast.dlnaStreamUrl(source, dlna.selectedHost()) ?: return@launch
            if (dlna.startCasting(source, position, streamUrl, autoplay)) {
                if (token == playbackRequestSeq) engine.markReceiverSource(source)
            } else if (token == playbackRequestSeq) {
                teardownCasting()
            }
        }
        return
    }
    if (!cast.state.value.chromecastSession) return
    val remote = cast.remotePlayer() ?: return
    val source = engine.currentCastSource() ?: return
    if (cast.startCasting(source, remote.currentPosition, remote.playWhenReady)) {
        engine.markReceiverSource(source)
    } else {
        teardownCast()
    }
}
