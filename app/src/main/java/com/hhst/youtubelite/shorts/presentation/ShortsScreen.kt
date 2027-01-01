package com.hhst.youtubelite.shorts.presentation

import com.hhst.youtubelite.ui.design.skeleton

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hhst.youtubelite.R
import com.hhst.youtubelite.library.presentation.LibraryError
import com.hhst.youtubelite.shorts.domain.ShortItem
import com.hhst.youtubelite.shorts.domain.ShortsAction
import com.hhst.youtubelite.shorts.domain.ShortsContent
import com.hhst.youtubelite.shorts.domain.ShortsFeed
import com.hhst.youtubelite.shorts.domain.ShortsUiState
import com.hhst.youtubelite.ui.design.AppIconButton
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.ui.design.AppText
import com.hhst.youtubelite.ui.design.DesignTokens
import com.hhst.youtubelite.ui.design.SubscribeButton
import androidx.compose.ui.res.stringResource
import com.hhst.youtubelite.ui.design.appDescription
import com.hhst.youtubelite.dearrow.rememberDeArrowTitle

@Composable
fun ShortsScreen(state: ShortsUiState, onAction: (ShortsAction) -> Unit, modifier: Modifier = Modifier,
    videoContent: (@Composable (String) -> Unit)? = null,
    isVideoReady: (String) -> Boolean = { false },
    playbackControls: (@Composable BoxScope.(String, Boolean) -> Unit)? = null,
    onSwipeStart: (() -> Unit)? = null, onSwipeCancel: ((String) -> Unit)? = null,
    onSearch: (() -> Unit)? = null,
    onSignIn: (() -> Unit)? = null) {
    Box(modifier.fillMaxSize().background(Color.Black).testTag("shorts-screen")) {
        when (val content = state.content) {
            ShortsContent.Loading -> ShortsSkeleton()
            ShortsContent.Failed -> androidx.compose.runtime.CompositionLocalProvider(
                com.hhst.youtubelite.ui.design.LocalAppColors provides com.hhst.youtubelite.ui.design.DarkAppPalette,
            ) {
                com.hhst.youtubelite.ui.theme.AppTheme(darkTheme = true) {
                    LibraryError("shorts-error") { onAction(ShortsAction.Retry) }
                }
            }
            ShortsContent.Empty -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                AppText(stringResource(if (state.feeds.isEmpty()) R.string.ui_no_shorts_available else R.string.shorts_caught_up),
                    Modifier.padding(horizontal = 32.dp).testTag("shorts-empty"), color = Color.White, size = 16, line = 22,
                    align = androidx.compose.ui.text.style.TextAlign.Center)
            }
            ShortsContent.SignedOut -> Column(Modifier.fillMaxSize().padding(horizontal = 32.dp).testTag("shorts-signed-out"),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                AppText(stringResource(R.string.shorts_subscriptions_sign_in), color = Color.White, size = 16, line = 22,
                    align = androidx.compose.ui.text.style.TextAlign.Center)
                if (onSignIn != null) {
                    Spacer(Modifier.height(16.dp))
                    com.hhst.youtubelite.home.presentation.PillButton(stringResource(R.string.ui_sign_in), onSignIn)
                }
            }
            is ShortsContent.Ready -> ShortsPager(content.page.items, state.currentItemId, onAction, videoContent, isVideoReady, playbackControls, state, onSwipeStart, onSwipeCancel)
        }
        ShortsTopBar(state, onAction, onSearch)
    }
}

/** The two feeds on the left and search on the right, over whatever the feed shows. */
@Composable
private fun BoxScope.ShortsTopBar(state: ShortsUiState, onAction: (ShortsAction) -> Unit, onSearch: (() -> Unit)?) {
    Row(Modifier.align(Alignment.TopStart).fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing)
        .padding(start = 8.dp, top = 8.dp, end = 56.dp), verticalAlignment = Alignment.CenterVertically) {
        if (state.feeds.size > 1) state.feeds.forEach { feed ->
            val picked = feed == state.feed
            val accent = DesignTokens.Accent
            Box(Modifier.heightIn(min = 40.dp).clip(DesignTokens.ControlShape)
                .selectable(selected = picked, role = Role.Tab) { onAction(ShortsAction.SelectFeed(feed)) }
                .padding(horizontal = 8.dp)
                .drawWithContent {
                    drawContent()
                    if (picked) drawRect(accent, androidx.compose.ui.geometry.Offset(0f, size.height - 3.dp.toPx()),
                        androidx.compose.ui.geometry.Size(size.width, 3.dp.toPx()))
                }.testTag("shorts-feed-${feed.name}"), contentAlignment = Alignment.Center) {
                AppText(stringResource(if (feed == ShortsFeed.ForYou) R.string.shorts_feed_for_you else R.string.shorts_feed_subscriptions),
                    size = 16, line = 22, weight = FontWeight.Bold, maxLines = 1,
                    color = if (picked) Color.White else Color.White.copy(alpha = 0.72f))
            }
        }
        Spacer(Modifier.weight(1f))
        if (onSearch != null) AppIconButton(AppIcon.Search, stringResource(R.string.shorts_search),
            modifier = Modifier.testTag("shorts-search"), diameter = 40.dp, color = Color.White, onClick = onSearch)
    }
}

/** A Short's own upright picture, the shape the video will have; the wide one stands in when YouTube has none. */
internal fun shortCoverUrl(videoId: String): String = "https://i.ytimg.com/vi/$videoId/oardefault.jpg"

@Composable
private fun ShortsSkeleton() {
    Box(Modifier.fillMaxSize().background(Color.Black).testTag("shorts-skeleton").clearAndSetSemantics {}
        .windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 16.dp, end = 80.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(36.dp).skeleton(CircleShape))
                Box(Modifier.width(112.dp).height(16.dp).skeleton(com.hhst.youtubelite.ui.design.SkeletonShapes.Text))
            }
            Box(Modifier.fillMaxWidth().height(16.dp).skeleton(com.hhst.youtubelite.ui.design.SkeletonShapes.Text))
            Box(Modifier.fillMaxWidth(0.65f).height(16.dp).skeleton(com.hhst.youtubelite.ui.design.SkeletonShapes.Text))
        }
        Column(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)) {
            repeat(4) { Box(Modifier.size(40.dp).skeleton(CircleShape)) }
        }
    }
}

@Composable
private fun ShortsPager(items: List<ShortItem>, startItemId: String?, onAction: (ShortsAction) -> Unit, videoContent: (@Composable (String) -> Unit)?,
    isVideoReady: (String) -> Boolean,
    playbackControls: (@Composable BoxScope.(String, Boolean) -> Unit)?,
    state: ShortsUiState, onSwipeStart: (() -> Unit)?, onSwipeCancel: ((String) -> Unit)?) {
    val pagerState = rememberPagerState(initialPage = items.indexOfFirst { it.id == startItemId }.coerceAtLeast(0)) { items.size }
    val currentAction by rememberUpdatedState(onAction)
    val currentItems by rememberUpdatedState(items)
    val currentSwipeStart by rememberUpdatedState(onSwipeStart)
    val currentSwipeCancel by rememberUpdatedState(onSwipeCancel)
    val currentSelectedId by rememberUpdatedState(state.currentItemId)
    // End-of-playback selection moves the visible page along with the engine.
    LaunchedEffect(state.currentItemId) {
        val index = items.indexOfFirst { it.id == state.currentItemId }
        if (index >= 0 && index != pagerState.settledPage) pagerState.scrollToPage(index)
    }
    // Keyed on the pager only: hydration and appends mutate `items`, and a
    // restart here would replay SelectItem for the settled page.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }.collect { page ->
            currentItems.getOrNull(page)?.let { currentAction(ShortsAction.SelectItem(it.id)) }
            if (page >= currentItems.size - 3) currentAction(ShortsAction.LoadMore)
        }
    }
    // A swipe silences the settled short while it is in progress; one that
    // settles back onto the short it started on resumes it.
    LaunchedEffect(pagerState) {
        var holding = false
        snapshotFlow { pagerState.isScrollInProgress }.collect { scrolling ->
            when {
                scrolling && !holding -> { holding = true; currentSwipeStart?.invoke() }
                !scrolling && holding -> {
                    holding = false
                    val item = currentItems.getOrNull(pagerState.settledPage)
                    if (item != null && item.id == currentSelectedId) currentSwipeCancel?.invoke(item.id)
                }
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
    // Keep one neighbor composed so a fast fling lands on its cover instead of
    // an unpainted window background; the video surface still attaches to the
    // settled page only.
    VerticalPager(state = pagerState, key = { items[it].id }, beyondViewportPageCount = 1,
        modifier = Modifier.fillMaxSize().testTag("shorts-pager")) { page ->
        ShortPage(items[page], onAction, if (page == pagerState.settledPage) videoContent else null,
            showArtwork = videoContent == null,
            videoReady = page == pagerState.settledPage && isVideoReady(items[page].id),
            playbackControls = if (page == pagerState.settledPage) playbackControls?.let { controls ->
                { id -> controls(this, id, !pagerState.isScrollInProgress && id == state.currentItemId) }
            } else null,
            rating = state.ratings[items[page].id] ?: com.hhst.youtubelite.watch.domain.VideoRating.None,
            subscribed = state.subscriptions[items[page].channelId] == true,
            subscribePending = items[page].channelId in state.subscriptionsPending,
            ratingPending = items[page].id in state.ratingsPending)
    }
    if (state.appendFailed) AppText(androidx.compose.ui.res.stringResource(R.string.retry),
        Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(bottom = 16.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF272727))
            .clickable(role = Role.Button) { onAction(ShortsAction.RetryMore) }
            .heightIn(min = 48.dp).padding(horizontal = 20.dp, vertical = 12.dp)
            .testTag("shorts-append-retry"), color = Color.White)
    }
}

@Composable
private fun ShortPage(item: ShortItem, onAction: (ShortsAction) -> Unit, videoContent: (@Composable (String) -> Unit)?,
    showArtwork: Boolean = true,
    videoReady: Boolean = false,
    playbackControls: (@Composable BoxScope.(String) -> Unit)? = null,
    rating: com.hhst.youtubelite.watch.domain.VideoRating = com.hhst.youtubelite.watch.domain.VideoRating.None,
    subscribed: Boolean = false, subscribePending: Boolean = false, ratingPending: Boolean = false, menuVisible: Boolean = true) {
    Box(Modifier.fillMaxSize().testTag("short-page-${item.id}")) {
        videoContent?.invoke(item.id)
        if (!videoReady) {
            val cover = Modifier.fillMaxSize().background(Color.Black).testTag("short-cover-${item.id}")
            // The picture fills the same space the video will, so the first frame takes over in place.
            if (!showArtwork) com.hhst.youtubelite.ui.YoutubeThumb(shortCoverUrl(item.id), cover, contentScale = ContentScale.Fit,
                placeholderColor = Color.Black, fallbackUrl = item.artwork.takeIf { it.startsWith("https://") })
            else com.hhst.youtubelite.ui.design.Artwork(item.artwork,
                cover.appDescription(R.string.a11y_play_title, item.title), contentScale = ContentScale.Fit)
        }
        Box(Modifier.matchParentSize().background(
            Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.6f))))
        playbackControls?.invoke(this, item.id)
        BoxWithConstraints(Modifier.matchParentSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
        if (menuVisible) AppIconButton(AppIcon.More, stringResource(R.string.a11y_more_actions_for, item.title),
            modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp).testTag("short-more-${item.id}"), diameter = 40.dp, color = Color.White) {
            onAction(ShortsAction.OpenMenu(item.id))
        }
        val railWidth = if (LocalDensity.current.fontScale > 1.5f) 80.dp else 56.dp
        Column(Modifier.align(Alignment.BottomEnd).width(railWidth)
            .padding(end = 8.dp, bottom = minOf(76.dp, maxHeight / 5))
            .heightIn(max = (maxHeight - 48.dp).coerceAtLeast(0.dp)).verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            val liked = rating == com.hhst.youtubelite.watch.domain.VideoRating.Like
            val disliked = rating == com.hhst.youtubelite.watch.domain.VideoRating.Dislike
            RailAction(if (liked) AppIcon.LikeFilled else AppIcon.Like, stringResource(R.string.ui_like_1_s , item.title), item.likes,
                tinted = liked, pending = ratingPending,
                onClick = { onAction(ShortsAction.Like(item.id)) })
            Spacer(Modifier.height(12.dp))
            RailAction(if (disliked) AppIcon.DislikeFilled else AppIcon.Dislike, stringResource(R.string.ui_dislike_1_s, item.title),
                stringResource(R.string.watch_tile_dislike), tinted = disliked, enabled = !ratingPending,
                onClick = { onAction(ShortsAction.Dislike(item.id)) })
            Spacer(Modifier.height(12.dp))
            RailAction(AppIcon.Comment, stringResource(R.string.ui_comments_for_1_s , item.title), item.comments, onClick = {
                onAction(ShortsAction.OpenComments(item.id))
            })
            Spacer(Modifier.height(12.dp))
            RailAction(AppIcon.Share, stringResource(R.string.ui_share_1_s , item.title), stringResource(R.string.share), onClick = { onAction(ShortsAction.Share(item.id)) })
        }
        Column(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = railWidth + 8.dp, bottom = SHORT_SEEK_BAR_HEIGHT)
            .heightIn(max = (maxHeight - 48.dp).coerceAtLeast(0.dp)).verticalScroll(rememberScrollState())) {
            Row(Modifier.heightIn(min = 40.dp).testTag("short-channel-${item.id}"),
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f, fill = false).clickable(enabled = item.channelId.isNotBlank(), role = Role.Button) {
                    onAction(ShortsAction.OpenChannel(item.channelId))
                }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(32.dp).clip(CircleShape).background(Color(0xFF272727))
                        .appDescription(R.string.a11y_go_to_channel, item.author), contentAlignment = Alignment.Center) {
                        if (item.avatar.isNotBlank()) Artwork(item.avatar, Modifier.fillMaxSize())
                        else AppText(item.author.take(1).uppercase(), size = 16, line = 20, color = Color.White)
                    }
                    AppText(item.author, Modifier.padding(start = 8.dp), size = 14, line = 20, color = Color.White, maxLines = 1)
                }
                SubscribeButton(subscribed, { onAction(ShortsAction.Subscribe(item.channelId)) },
                    Modifier.padding(start = 8.dp), enabled = item.channelId.isNotBlank(),
                    pending = subscribePending, onDarkSurface = true,
                    testTag = "short-subscribe-${item.id}", channelId = item.channelId)
            }
            AppText(rememberDeArrowTitle(item.id, item.title), Modifier.padding(top = 8.dp).testTag("short-title-${item.id}"),
                size = 14, line = 20, color = Color.White, maxLines = 3)
        }
        }
    }
}

@Composable
private fun RailAction(icon: AppIcon, description: String, label: String, onClick: () -> Unit, tinted: Boolean = false, pending: Boolean = false, enabled: Boolean = true) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(40.dp).clickable(enabled = enabled && !pending, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
            if (pending) com.hhst.youtubelite.ui.design.ActionProgress(color = Color.White)
            else AppIcon(icon, color = if (tinted) DesignTokens.Accent else Color.White)
        }
        if (label.isNotEmpty()) {
            AppText(label, Modifier.testTag("rail-label-$description"), size = 12, line = 16,
                weight = FontWeight.Medium, color = Color.White, maxLines = 1)
        } else {
            // Keep the rail row's height stable when an action has no count label.
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Image(asset: String, modifier: Modifier, description: String) {
    com.hhst.youtubelite.ui.design.Artwork(asset, modifier.semantics { contentDescription = description })
}

@Composable
private fun Artwork(asset: String, modifier: Modifier) {
    com.hhst.youtubelite.ui.design.Artwork(asset, modifier)
}
