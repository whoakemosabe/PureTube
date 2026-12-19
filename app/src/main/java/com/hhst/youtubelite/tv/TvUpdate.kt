package com.hhst.youtubelite.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.update.UpdateUi
import com.hhst.youtubelite.update.UpdateWatch

/** What the TV's update bar says and offers; pure, so tests pin it. */
internal data class TvUpdateBarState(val text: String, val action: String?, val progress: Float?)

internal fun tvUpdateBarState(waiting: String?, hidden: String?, ui: UpdateUi, progress: Float): TvUpdateBarState? {
    val downloading = (ui as? UpdateUi.Downloading)?.release?.version
    val ready = (ui as? UpdateUi.Ready)?.release?.version
    val version = downloading ?: ready ?: waiting ?: return null
    // Later hides it until the next version, but never a download already under way.
    if (hidden == version && downloading == null && ready == null) return null
    return when (ui) {
        is UpdateUi.Downloading -> TvUpdateBarState("Downloading Puretube $version… ${(progress * 100).toInt()}%", null, progress)
        is UpdateUi.Ready -> TvUpdateBarState(ui.note ?: "Puretube $version is ready", "Install", null)
        UpdateUi.Checking -> TvUpdateBarState("Puretube $version is out", null, null)
        is UpdateUi.Error -> TvUpdateBarState(ui.message, "Try again", null)
        else -> TvUpdateBarState("Puretube $version is out", "Update", null)
    }
}

/**
 * The update bar at the top of the TV's Home, beside the search bar: it shows when a newer
 * version is waiting, Update downloads with the progress along the bar's bottom edge, then
 * Install. Later hides it until the next version. It replaced a window that popped up over
 * everything; Up from the first row reaches it like the search bar.
 */
@Composable
internal fun TvUpdateBar(height: Dp, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val state = tvUpdateBarState(UpdateWatch.waitingVersion, UpdateWatch.bannerHidden, UpdateWatch.ui, UpdateWatch.progress) ?: return
    val shape = TvMenu.RowShape
    Row(
        modifier
            .height(height)
            .clip(shape)
            .background(TvColors.Red.copy(alpha = 0.18f))
            .border(1.dp, TvColors.Red.copy(alpha = 0.45f), shape)
            .drawBehind {
                val p = state.progress ?: return@drawBehind
                val line = 3.dp.toPx()
                drawRect(TvColors.Red, Offset(0f, size.height - line), Size(size.width * p.coerceIn(0f, 1f), line))
            }
            .testTag("tv-update-bar"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        AppIcon(AppIcon.Download, Modifier.padding(start = 16.dp).size(20.dp), color = TvColors.Red)
        Text(state.text, Modifier.weight(1f), color = TvColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        state.action?.let { label -> FrostPill(label, { UpdateWatch.updateNow(context) }, Modifier.height(height)) }
        if (state.progress == null) FrostPill("Later", {
            val version = (UpdateWatch.ui as? UpdateUi.Ready)?.release?.version ?: UpdateWatch.waitingVersion
            UpdateWatch.notNow()
            version?.let { UpdateWatch.hideBanner(context, it) }
        }, Modifier.height(height))
    }
}
