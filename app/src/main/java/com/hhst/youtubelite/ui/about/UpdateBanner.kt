package com.hhst.youtubelite.ui.about

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.ui.design.AppIconButton
import com.hhst.youtubelite.ui.design.AppText
import com.hhst.youtubelite.ui.design.DesignTokens
import com.hhst.youtubelite.update.UpdateUi
import com.hhst.youtubelite.update.UpdateWatch

/** What the banner says and whether it shows, from the updater's state; pure so tests pin it. */
internal data class UpdateBannerState(val version: String, val detail: String, val action: String?, val progress: Float?)

internal fun updateBannerState(waiting: String?, hidden: String?, ui: UpdateUi, progress: Float): UpdateBannerState? {
    val readyVersion = (ui as? UpdateUi.Ready)?.release?.version
    val downloadingVersion = (ui as? UpdateUi.Downloading)?.release?.version
    val version = downloadingVersion ?: readyVersion ?: waiting ?: return null
    // Hiding only applies before the download starts; a download in progress always shows.
    if (hidden == version && downloadingVersion == null && readyVersion == null) return null
    return when (ui) {
        is UpdateUi.Downloading -> UpdateBannerState(version, "Downloading… ${(progress * 100).toInt()}%", null, progress)
        is UpdateUi.Ready -> UpdateBannerState(version, ui.note ?: "Downloaded and ready to install", "Install", null)
        UpdateUi.Checking -> UpdateBannerState(version, "Checking…", null, null)
        is UpdateUi.Error -> UpdateBannerState(version, ui.message, "Retry", null)
        else -> UpdateBannerState(version, "Tap to see what's new", "Update", null)
    }
}

/**
 * The update bar pinned under Home's header and chips: it appears when a newer version is
 * waiting and stays in view while the feed scrolls. A tap
 * on the bar or its Update button opens the What's new window (changelog, how many versions
 * behind, Download with a progress bar, then Install); while downloading, the bar shows it too. × hides it until the next version.
 */
@Composable
fun UpdateBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val state = updateBannerState(UpdateWatch.waitingVersion, UpdateWatch.bannerHidden, UpdateWatch.ui, UpdateWatch.progress)
    // The window the banner opens; it carries the download's progress bar too.
    if (UpdateWatch.whatsNewOpen) UpdateDialog(UpdateWatch.ui, UpdateWatch.progress,
        onMain = { UpdateWatch.tap(context) },
        onDismiss = { UpdateWatch.notNow() })
    AnimatedVisibility(state != null, modifier, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
        val shown = state ?: return@AnimatedVisibility
        val act: () -> Unit = { UpdateWatch.bannerTap(context) }
        val accentLine = DesignTokens.Accent.copy(alpha = 0.3f)
        // A full-width strip pinned under Home's chips: solid, so the feed never shows through,
        // with a red tint and a hairline so it reads as news and not as another video row.
        Column(Modifier.fillMaxWidth()
            .background(DesignTokens.Surface).background(DesignTokens.Accent.copy(alpha = 0.14f))
            .drawBehind {
                drawRect(accentLine, androidx.compose.ui.geometry.Offset(0f, size.height - 1.dp.toPx()),
                    androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx()))
            }
            .clickable(enabled = shown.action != null, role = Role.Button, onClick = act)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)
            .testTag("update-banner")) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.hhst.youtubelite.ui.design.DownloadGlyph(shown.progress, UpdateWatch.ui is UpdateUi.Ready, DesignTokens.Accent,
                    working = UpdateWatch.ui is UpdateUi.Downloading)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    AppText("Puretube ${shown.version} is out", size = 15, line = 20, weight = FontWeight.SemiBold, maxLines = 1)
                    AppText(shown.detail, size = 13, line = 18, color = DesignTokens.Secondary, maxLines = 2)
                }
                shown.action?.let { label ->
                    Box(Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(DesignTokens.Accent)
                        .clickable(role = Role.Button, onClick = act).padding(horizontal = 14.dp, vertical = 8.dp)
                        .testTag("update-banner-action")) {
                        AppText(label, size = 13, line = 18, weight = FontWeight.SemiBold, color = androidx.compose.ui.graphics.Color.White)
                    }
                }
                if (shown.progress == null) AppIconButton(AppIcon.Close, "Hide this update", diameter = 40.dp) {
                    UpdateWatch.hideBanner(context, shown.version)
                } else Spacer(Modifier.size(12.dp))
            }
            shown.progress?.let { p ->
                Spacer(Modifier.height(10.dp))
                androidx.compose.material3.LinearProgressIndicator(progress = { p },
                    modifier = Modifier.fillMaxWidth().padding(end = 12.dp).testTag("update-banner-progress"),
                    color = DesignTokens.Accent, trackColor = DesignTokens.Accent.copy(alpha = 0.2f))
            }
        }
    }
}
