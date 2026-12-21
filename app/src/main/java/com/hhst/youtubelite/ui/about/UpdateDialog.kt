package com.hhst.youtubelite.ui.about

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.ui.design.AppText
import com.hhst.youtubelite.ui.design.DesignTokens
import com.hhst.youtubelite.ui.design.PuretubeMark
import com.hhst.youtubelite.update.UpdateUi
import com.hhst.youtubelite.update.Updater

/** What the update card shows, from the updater's state; pure so phone, tablet and TV agree. */
internal data class UpdateCardState(
    val version: String,
    val behind: Int,
    val notes: List<String>,
    /** The main button's words. */
    val action: String,
    /** How far the download is, 0..1, while it runs; it fills the button. */
    val progress: Float?,
    val note: String?,
    val canClose: Boolean,
)

internal fun updateCardState(ui: UpdateUi, progress: Float): UpdateCardState? {
    val release: Updater.Release = when (ui) {
        is UpdateUi.Available -> ui.release
        is UpdateUi.Downloading -> ui.release
        is UpdateUi.Ready -> ui.release
        else -> return null
    }
    val downloading = ui is UpdateUi.Downloading
    return UpdateCardState(
        version = release.version,
        behind = release.behind,
        notes = release.notes.ifEmpty { listOf("Fixes and improvements") },
        action = when (ui) {
            is UpdateUi.Ready -> "Install"
            is UpdateUi.Downloading -> "Downloading ${(progress * 100).toInt().coerceIn(0, 100)}%"
            else -> "Download"
        },
        progress = if (downloading) progress.coerceIn(0f, 1f) else null,
        note = (ui as? UpdateUi.Ready)?.note,
        canClose = !downloading,
    )
}

/** The line under the version, the same on phone, tablet and TV. */
fun updateHeroLine(behind: Int): String = if (behind > 1) "You're $behind updates behind" else "New version"

/** An icon for one line of the changelog, from the words in it; a sparkle when nothing fits. */
fun updateNoteIcon(note: String): AppIcon {
    val text = note.lowercase()
    fun has(vararg words: String) = words.any { Regex("\\b$it").containsMatchIn(text) }
    return when {
        has("tv", "remote", "google tv") -> AppIcon.Device
        has("fix", "crash", "bug", "broke", "no longer", "stop") -> AppIcon.Check
        has("download") -> AppIcon.Download
        has("search") -> AppIcon.Search
        has("setting") -> AppIcon.Settings
        has("comment") -> AppIcon.Comment
        has("subscri", "channel") -> AppIcon.Subscriptions
        has("short") -> AppIcon.Shorts
        has("fast", "speed", "quick", "instant", "smooth") -> AppIcon.Trending
        has("look", "design", "colou?r", "theme", "dock", "sharp", "glass") -> AppIcon.Palette
        has("caption", "subtitle", "audio", "sound") -> AppIcon.VolumeOn
        has("play", "video", "seek", "quality") -> AppIcon.Play
        else -> AppIcon.Sparkle
    }
}

/**
 * The "What's new" card: a card in the middle of the screen (capped in width on a tablet) with
 * the new version up top, a short list of what changed with an icon each, and one button that
 * downloads, fills with the download's progress, then installs. Shown for Available,
 * Downloading and Ready.
 */
@Composable
fun UpdateDialog(ui: UpdateUi, progress: Float, onMain: () -> Unit, onDismiss: () -> Unit) {
    val state = updateCardState(ui, progress) ?: return
    Dialog(
        onDismissRequest = { if (state.canClose) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        UpdatePanel(state, onMain, onDismiss)
    }
}

/** The card centred between the system bars; long notes scroll inside it. A tap beside it closes it. */
@Composable
internal fun UpdatePanel(state: UpdateCardState, onMain: () -> Unit, onDismiss: () -> Unit) {
    Box(Modifier.fillMaxSize()
        .clickable(interactionSource = null, indication = null, enabled = state.canClose, onClick = onDismiss)
        .windowInsetsPadding(WindowInsets.safeDrawing).padding(16.dp),
        contentAlignment = Alignment.Center) {
        // Taps on the card stay on the card.
        UpdateCard(state, onMain, onDismiss, Modifier.widthIn(max = 560.dp)
            .clickable(interactionSource = null, indication = null) {})
    }
}

@Composable
internal fun UpdateCard(state: UpdateCardState, onMain: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().clip(DesignTokens.SlabShape).background(DesignTokens.Panel)
        .border(1.dp, DesignTokens.Border, DesignTokens.SlabShape).testTag("update-card")) {
        UpdateHero(state.version, state.behind)
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            state.notes.forEach { line ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(32.dp).clip(DesignTokens.ControlShape).background(DesignTokens.Accent.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center) {
                        com.hhst.youtubelite.ui.design.AppIcon(updateNoteIcon(line), Modifier.size(18.dp), color = DesignTokens.Accent)
                    }
                    Spacer(Modifier.width(12.dp))
                    AppText(line, Modifier.weight(1f).padding(top = 5.dp), size = 15, line = 21)
                }
            }
            state.note?.let { AppText(it, size = 13, line = 18, color = DesignTokens.Red) }
        }
        Row(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // Main button first, then Not now, as on the TV.
            ProgressButton(state.action, state.progress, onMain, Modifier.weight(1f), done = state.action == "Install")
            if (state.canClose) {
                Box(Modifier.height(52.dp).clip(DesignTokens.ControlShape).background(DesignTokens.Surface)
                    .clickable(role = Role.Button, onClick = onDismiss)
                    .padding(horizontal = 18.dp).testTag("update-card-later"), contentAlignment = Alignment.Center) {
                    AppText("Not now", size = 15, line = 20, weight = FontWeight.Medium)
                }
            }
        }
    }
}

/** The card's picture: the Puretube mark and the new version, big, on a band of the accent. */
@Composable
private fun UpdateHero(version: String, behind: Int) {
    val accent = DesignTokens.Accent
    Row(Modifier.fillMaxWidth().background(accent.copy(alpha = 0.16f)).padding(horizontal = 20.dp, vertical = 18.dp)
        .testTag("update-card-hero"), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(DesignTokens.SlabShape).background(Color(0xFF0F0F0F)), contentAlignment = Alignment.Center) {
            PuretubeMark(Modifier.size(34.dp))
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            AppText("Puretube $version", size = 22, line = 28, weight = FontWeight.Bold, maxLines = 1)
            AppText(updateHeroLine(behind), size = 14, line = 20, color = DesignTokens.Secondary, maxLines = 1)
        }
    }
}

/** The main button; while downloading, the accent fills it from the left as the bytes arrive. */
@Composable
internal fun ProgressButton(label: String, progress: Float?, onClick: () -> Unit, modifier: Modifier = Modifier, done: Boolean = false) {
    val accent = DesignTokens.Accent
    val onAccent = if (accent.luminance() > 0.6f) Color(0xFF0F0F0F) else Color.White
    val busy = progress != null
    Box(
        modifier.height(52.dp).clip(DesignTokens.ControlShape)
            .background(if (busy) accent.copy(alpha = 0.22f) else accent)
            .clickable(enabled = !busy, role = Role.Button, onClick = onClick)
            .semantics { if (progress != null) progressBarRangeInfo = ProgressBarRangeInfo(progress, 0f..1f) }
            .testTag("update-card-action"),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (progress != null) Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(accent).testTag("update-card-progress"))
        if (progress == null) {
            ProgressButtonLabel(label, null, done, onAccent)
        } else {
            // The label changes colour exactly where the fill's edge crosses it, so every letter
            // stays readable on what is behind it. The second copy is for the eye only.
            ProgressButtonLabel(label, progress, done, DesignTokens.Ink, Modifier.drawWithContent {
                clipRect(left = size.width * progress) { this@drawWithContent.drawContent() }
            })
            ProgressButtonLabel(label, progress, done, onAccent, Modifier.clearAndSetSemantics {}.drawWithContent {
                clipRect(right = size.width * progress) { this@drawWithContent.drawContent() }
            })
        }
    }
}

/** The arrow fills with the download, then turns into a check for Install. */
@Composable
private fun ProgressButtonLabel(label: String, progress: Float?, done: Boolean, ink: Color, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        com.hhst.youtubelite.ui.design.DownloadGlyph(progress, done, ink, Modifier.size(20.dp), working = progress != null)
        Spacer(Modifier.width(8.dp))
        AppText(label, size = 16, line = 20, weight = FontWeight.SemiBold, color = ink, align = TextAlign.Center, maxLines = 1)
    }
}
