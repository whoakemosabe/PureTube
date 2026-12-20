package com.hhst.youtubelite.tv.browse

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.hhst.youtubelite.tv.TvColors
import com.hhst.youtubelite.tv.TvSharp
import com.hhst.youtubelite.tv.requestFocusSoon
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.ui.design.Artwork
import com.hhst.youtubelite.ui.design.Backdrop
import com.hhst.youtubelite.ui.design.BlurredBackdrop
import com.hhst.youtubelite.ui.design.HoldLivePreview
import com.hhst.youtubelite.ui.design.HoldMotion
import com.hhst.youtubelite.ui.design.captureBackdrop

/** One action of a TV hold menu: what it says, its icon, and whether it can be picked now. */
internal data class TvHoldAction(val label: String, val icon: AppIcon, val enabled: Boolean = true, val detail: String? = null)

/**
 * The TV's hold menu, the phone's in TV size: the screen behind blurs, the video's picture pops
 * up big and plays, and the actions sit beside it as squared tiles. Focus starts on the first
 * tile, the D-pad stays inside, Back closes it.
 */
@Composable
internal fun TvHoldMenu(
    title: String,
    meta: String?,
    artwork: String,
    videoId: String?,
    actions: List<TvHoldAction>,
    onPick: (Int) -> Unit,
    onClose: () -> Unit,
    focusKey: Any,
    /** A ready-made blur, for screenshots, where the window can't be copied. */
    presetBackdrop: Backdrop? = null,
) {
    val context = LocalContext.current
    val inspection = LocalInspectionMode.current
    var backdrop by remember { mutableStateOf(presetBackdrop) }
    val progress = remember { Animatable(if (inspection) 1f else 0f) }
    val first = remember { FocusRequester() }
    LaunchedEffect(focusKey) {
        if (!inspection) backdrop = captureBackdrop(context)
        progress.animateTo(1f, tween(HoldMotion.enterMs, easing = FastOutSlowInEasing))
        requestFocusSoon(first)
    }
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize().testTag("tv-hold-menu")) {
        BlurredBackdrop(backdrop, Modifier.graphicsLayer { alpha = progress.value })
        Row(
            Modifier.fillMaxSize().padding(horizontal = 64.dp, vertical = 48.dp).graphicsLayer {
                alpha = progress.value
                val s = 0.94f + 0.06f * progress.value
                scaleX = s
                scaleY = s
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(40.dp),
        ) {
            Column(Modifier.weight(1.1f)) {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(TvSharp.Slab).background(TvSharp.SlabFill)
                    .border(TvSharp.EdgeStroke, TvSharp.Slab)) {
                    Artwork(artwork, Modifier.fillMaxSize())
                    if (videoId != null) HoldLivePreview(videoId)
                }
                Spacer(Modifier.height(18.dp))
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = TvColors.Text,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                meta?.takeIf(String::isNotBlank)?.let {
                    Text(it, style = MaterialTheme.typography.titleMedium, color = TvColors.Muted, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                }
            }
            Column(Modifier.weight(1f).focusGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val rows = actions.indices.chunked(TV_HOLD_COLUMNS)
                rows.forEachIndexed { rowIndex, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEachIndexed { column, index ->
                            val action = actions[index]
                            TvHoldTile(action, { onPick(index) },
                                Modifier.weight(1f)
                                    .then(if (index == 0) Modifier.focusRequester(first) else Modifier)
                                    .focusProperties {
                                        // The D-pad stays on the tiles until the menu closes.
                                        if (column == 0) left = FocusRequester.Cancel
                                        if (column == row.size - 1) right = FocusRequester.Cancel
                                        if (rowIndex == 0) up = FocusRequester.Cancel
                                        if (rowIndex == rows.size - 1) down = FocusRequester.Cancel
                                    }
                                    .okPress(index))
                        }
                        repeat(TV_HOLD_COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

private const val TV_HOLD_COLUMNS = 3

/** A squared action tile: dark slab at rest, white when focused, as every TV control. */
@Composable
private fun TvHoldTile(action: TvHoldAction, onClick: () -> Unit, modifier: Modifier) {
    Surface(
        onClick = onClick,
        enabled = action.enabled,
        modifier = modifier.height(112.dp),
        shape = ClickableSurfaceDefaults.shape(TvSharp.Control),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = TvHoldFill,
            contentColor = TvColors.Text,
            focusedContainerColor = TvColors.Focused,
            focusedContentColor = TvColors.OnFocused,
            pressedContainerColor = TvColors.Focused,
            pressedContentColor = TvColors.OnFocused,
            disabledContainerColor = TvHoldFill,
            disabledContentColor = TvColors.Muted,
        ),
        border = ClickableSurfaceDefaults.border(border = Border(TvSharp.EdgeStroke), focusedBorder = Border.None),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        val ink = LocalContentColor.current
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            com.hhst.youtubelite.ui.design.AppIcon(action.icon, Modifier.size(28.dp), color = ink)
            Spacer(Modifier.height(10.dp))
            Text(action.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 2,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            action.detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = ink.copy(alpha = 0.7f), maxLines = 1,
                    overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            }
        }
    }
}

/** The slab over the blur: the dock's dark, a little see-through. */
private val TvHoldFill = Color(0xD917191B)
