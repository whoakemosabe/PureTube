package com.hhst.youtubelite.dearrow

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import com.hhst.youtubelite.ui.design.sharedState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalInspectionMode
import org.koin.java.KoinJavaComponent.get
import com.hhst.youtubelite.preview.PreviewLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInWindow

/**
 * Display-layer DeArrow decoration for video cards. Originals stay canonical:
 * these helpers return the original value until (and unless) a replacement
 * arrives, so item identity, keys and persistence are untouched.
 */
@Composable
fun rememberDeArrowTitle(videoId: String?, original: String): String {
    // Previews and screenshot tests have no app services or network: show YouTube's own.
    if (videoId.isNullOrBlank() || LocalInspectionMode.current) return original
    val service = remember { get<DeArrowService>(DeArrowService::class.java) }
    val enabled by service.titlesEnabled.sharedState()
    // Switched off (the default): a card holds no state and starts no lookup for it.
    if (!enabled) return original
    var replaced by remember(videoId, original) { mutableStateOf<String?>(null) }
    LaunchedEffect(videoId, original) {
        replaced = null
        val branding = service.branding(videoId) ?: return@LaunchedEffect
        // The toggle may have flipped while the bucket was in flight.
        if (service.titlesEnabled.value) replaced = branding.title
    }
    return replaced?.takeIf { it.isNotBlank() } ?: original
}

@Composable
fun rememberDeArrowArtwork(videoId: String?, original: String): String {
    // Previews and screenshot tests have no app services or network: show YouTube's own.
    if (videoId.isNullOrBlank() || LocalInspectionMode.current) return original
    val service = remember { get<DeArrowService>(DeArrowService::class.java) }
    val enabled by service.thumbnailsEnabled.sharedState()
    if (!enabled) return original
    var replaced by remember(videoId, original) { mutableStateOf<String?>(null) }
    LaunchedEffect(videoId, original) {
        replaced = null
        val branding = service.branding(videoId) ?: return@LaunchedEffect
        if (service.thumbnailsEnabled.value) replaced = deArrowThumbnailUrl(videoId, branding.thumbTime)
    }
    return replaced ?: original
}

@Composable
fun VideoArtwork(videoId: String?, original: String, modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    membersOnly: Boolean = false) {
    val view = androidx.compose.ui.platform.LocalView.current
    val displayed = rememberDeArrowArtwork(videoId, original)
    val label = com.hhst.youtubelite.player.sponsor.rememberSponsorLabel(videoId)
    val slots = com.hhst.youtubelite.preview.LocalPreviewSlots.current
    androidx.compose.foundation.layout.Box(modifier) {
        com.hhst.youtubelite.ui.design.Artwork(displayed,
            androidx.compose.ui.Modifier.matchParentSize().onGloballyPositioned { coordinates ->
                if (videoId == null) return@onGloballyPositioned
                // This runs for every card on every scrolled frame: it writes no state, so
                // nothing recomposes, and the opening animation starts from where the
                // picture is now.
                val bounds = coordinates.boundsInWindow()
                com.hhst.youtubelite.navigation.WatchTransition.artwork(view, videoId, bounds)
                // In a feed, where the card sits decides whether its preview plays.
                slots?.report(videoId, bounds)
            }, fallback = original)
        PreviewLayer(videoId, slots)
        // YouTube's "Members only" badge first, then SponsorBlock's whole-video label under it.
        if (membersOnly || label != null) androidx.compose.foundation.layout.Column(
            androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.TopStart)) {
            if (membersOnly) com.hhst.youtubelite.ui.design.MembersBadge()
            label?.let { com.hhst.youtubelite.player.sponsor.SponsorLabelBadge(it) }
        }
    }
}

fun deArrowThumbnailUrl(videoId: String, thumbTime: Double?): String? {
    val time = thumbTime ?: return null
    return "https://dearrow-thumb.ajay.app/api/v1/getThumbnail?videoID=$videoId&time=$time"
}
