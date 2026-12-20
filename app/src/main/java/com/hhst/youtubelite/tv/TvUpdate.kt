package com.hhst.youtubelite.tv

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.focusGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hhst.youtubelite.update.UpdateUi
import com.hhst.youtubelite.update.UpdateWatch

/** True when a newer version is waiting and its panel wasn't closed. */
internal fun tvUpdateWaiting(): Boolean {
    val version = UpdateWatch.waitingVersion ?: return false
    return UpdateWatch.bannerHidden != version
}

/**
 * The update panel, over the browse screens: what's new, then Download with its progress,
 * then Install. "Not now" hides it until the next version.
 */
@Composable
internal fun TvUpdatePanel(
    waiting: String? = UpdateWatch.waitingVersion,
    ui: UpdateUi = UpdateWatch.ui,
    progress: Float = UpdateWatch.progress,
) {
    val context = LocalContext.current
    val version = waiting ?: return
    val main = remember { FocusRequester() }
    val close = {
        UpdateWatch.notNow()
        UpdateWatch.hideBanner(context, version)
    }
    LaunchedEffect(Unit) {
        // The panel only knows the version until GitHub is asked for the notes.
        if (ui !is UpdateUi.Available && ui !is UpdateUi.Downloading && ui !is UpdateUi.Ready) UpdateWatch.bannerTap(context)
        requestFocusSoon(main)
    }
    // Each step swaps the main button (Download, then Install): the new one takes focus.
    LaunchedEffect(ui::class) { requestFocusSoon(main) }
    BackHandler(onBack = close)
    val card = com.hhst.youtubelite.ui.about.updateCardState(ui, progress)
    val accent = com.hhst.youtubelite.ui.design.DesignTokens.Accent
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.7f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .width(760.dp)
                .clip(TvSharp.Slab)
                .background(TvSharp.SlabFill)
                .border(TvSharp.EdgeStroke, TvSharp.Slab)
                // The panel is in front of everything: the D-pad stays on its buttons, and
                // nothing behind it can pull focus away, until it closes.
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
        ) {
            // The picture, as on the phone: the mark and the new version on a band of the accent.
            Row(Modifier.fillMaxWidth().background(accent.copy(alpha = 0.16f)).padding(horizontal = 36.dp, vertical = 26.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(72.dp).clip(TvSharp.Slab).background(Color(0xFF0F0F0F)), contentAlignment = Alignment.Center) {
                    com.hhst.youtubelite.ui.design.PuretubeMark(Modifier.size(44.dp))
                }
                Spacer(Modifier.width(20.dp))
                Column {
                    Text("Puretube $version", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = TvColors.Text)
                    Text(com.hhst.youtubelite.ui.about.updateHeroLine(card?.behind ?: 0), style = MaterialTheme.typography.titleMedium, color = TvColors.Muted)
                }
            }
            Column(Modifier.padding(horizontal = 36.dp, vertical = 22.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                card?.notes?.take(MAX_NOTES)?.forEach { line ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(TvSharp.Control).background(accent.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                            com.hhst.youtubelite.ui.design.AppIcon(com.hhst.youtubelite.ui.about.updateNoteIcon(line), Modifier.size(22.dp), color = accent)
                        }
                        Spacer(Modifier.width(16.dp))
                        Text(line, style = MaterialTheme.typography.bodyLarge, color = TvColors.Text, maxLines = 2)
                    }
                }
                when (ui) {
                    UpdateUi.Checking -> Text("Getting what's new…", style = MaterialTheme.typography.bodyLarge, color = TvColors.Muted)
                    is UpdateUi.Error -> Text(ui.message, style = MaterialTheme.typography.bodyLarge, color = TvColors.Text)
                    is UpdateUi.Ready -> ui.note?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = TvColors.Text) }
                    else -> {}
                }
            }
            Row(Modifier.padding(start = 36.dp, end = 36.dp, bottom = 30.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                when (ui) {
                    is UpdateUi.Available, is UpdateUi.Ready, is UpdateUi.Downloading -> TvProgressButton(card?.action ?: "Download",
                        card?.progress, { UpdateWatch.tap(context) }, Modifier.focusRequester(main), done = ui is UpdateUi.Ready)
                    is UpdateUi.Error -> FrostPill("Try again", { UpdateWatch.bannerTap(context) }, Modifier.focusRequester(main))
                    else -> {}
                }
                FrostPill("Not now", close,
                    if (ui is UpdateUi.Available || ui is UpdateUi.Ready || ui is UpdateUi.Error) Modifier else Modifier.focusRequester(main))
            }
        }
    }
}

/**
 * The panel's main button, squared like every TV control; while downloading, the accent fills
 * it from the left. Focused it turns white, as the other buttons do.
 */
@Composable
private fun TvProgressButton(label: String, progress: Float?, onClick: () -> Unit, modifier: Modifier, done: Boolean = false) {
    val accent = com.hhst.youtubelite.ui.design.DesignTokens.Accent
    androidx.tv.material3.Surface(
        onClick = { if (progress == null) onClick() },
        modifier = modifier.height(PILL_HEIGHT).width(320.dp),
        shape = androidx.tv.material3.ClickableSurfaceDefaults.shape(TvSharp.Control),
        colors = androidx.tv.material3.ClickableSurfaceDefaults.colors(
            containerColor = if (progress != null) accent.copy(alpha = 0.25f) else accent,
            contentColor = Color.White,
            focusedContainerColor = if (progress != null) accent.copy(alpha = 0.25f) else TvColors.Focused,
            focusedContentColor = if (progress != null) Color.White else TvColors.OnFocused,
        ),
        scale = androidx.tv.material3.ClickableSurfaceDefaults.scale(focusedScale = 1.04f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (progress != null) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().fillMaxWidth(progress).background(accent))
            // The arrow fills with the download, then turns into a check for Install, as on the phone.
            Row(verticalAlignment = Alignment.CenterVertically) {
                com.hhst.youtubelite.ui.design.DownloadGlyph(progress, done, androidx.tv.material3.LocalContentColor.current,
                    Modifier.size(22.dp), working = progress != null)
                Spacer(Modifier.width(10.dp))
                Text(label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
        }
    }
}

private const val MAX_NOTES = 6

/** "You're 3 updates behind." once more than one release was skipped; one behind needs no line. */
internal fun behindLine(behind: Int): String? =
    if (behind > 1) "You're $behind updates behind. Here's everything new:" else null
