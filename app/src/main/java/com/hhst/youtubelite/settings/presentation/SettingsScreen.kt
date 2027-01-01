package com.hhst.youtubelite.settings.presentation

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.hhst.youtubelite.R
import com.hhst.youtubelite.core.AppLocale
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.settings.domain.SettingsPage
import com.hhst.youtubelite.ui.design.AppIconButton
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.ui.design.AppText
import com.hhst.youtubelite.ui.design.DesignTokens
import com.hhst.youtubelite.ui.theme.AppAppearance
import com.hhst.youtubelite.ui.theme.ThemeMode
import com.hhst.youtubelite.ui.theme.AccentColor
import com.hhst.youtubelite.ui.design.withAccent
import androidx.compose.ui.graphics.luminance
import com.hhst.youtubelite.home.domain.FeedLayout

@Composable
fun SettingsScreen(
    page: SettingsPage,
    preferences: Map<String, Boolean>,
    notificationsEnabled: Boolean,
    onNavigate: (SettingsPage) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onAbout: () -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onAdvanced: (() -> Unit)? = null,
    onSelectTheme: (ThemeMode) -> Unit = {},
    onSelectAccent: (AccentColor) -> Unit = {},
    feedLayout: FeedLayout = FeedLayout.Cards,
    onSelectFeedLayout: (FeedLayout) -> Unit = {},
    onSelectLanguage: (String) -> Unit = {},
    youtubeLinks: Boolean? = null,
    onOpenLinkSettings: () -> Unit = {},
    onOpenYoutubeSettings: () -> Unit = {},
    choices: Map<String, String> = emptyMap(),
    onChoose: (String, String) -> Unit = { _, _ -> },
    /** Channels hidden from Shorts with Don't recommend channel. */
    blockedShortsChannels: Int = 0,
    onClearBlockedShorts: () -> Unit = {},
) {
    Column(modifier.fillMaxSize().background(DesignTokens.Background).testTag("settings-screen")) {
        SettingsTopBar(if (page == SettingsPage.Home) "" else stringResource(when (page) {
            SettingsPage.Home -> R.string.settings_title
            SettingsPage.General -> R.string.settings_general
            SettingsPage.Playback -> R.string.settings_playback
            SettingsPage.Notifications -> R.string.settings_notifications
        }), onBack)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.align(Alignment.TopCenter).widthIn(max = 720.dp).fillMaxWidth().fillMaxHeight()
                .verticalScroll(rememberScrollState()).testTag("settings-page-${page.argument}")) {
                when (page) {
                    SettingsPage.Home -> {
                        AppText(stringResource(R.string.settings_title), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp)
                            .semantics { heading() }, size = 34, line = 40, weight = FontWeight.Black)
                        // Everything on one page (Matt, 2026-11-23): no sub-page to open first.
                        GeneralSettings(preferences, onToggle, onSelectTheme, onSelectAccent, feedLayout, onSelectFeedLayout, onSelectLanguage,
                            youtubeLinks, onOpenLinkSettings, onOpenYoutubeSettings)
                        ShortsSettings(preferences, onToggle, choices, onChoose, blockedShortsChannels, onClearBlockedShorts)
                        PlaybackSettings(preferences, onToggle)
                        NotificationSettings(notificationsEnabled, onOpenNotificationSettings)
                        SettingsMore(onAbout, onAdvanced)
                    }
                    SettingsPage.General -> GeneralSettings(preferences, onToggle, onSelectTheme, onSelectAccent, feedLayout,
                        onSelectFeedLayout, onSelectLanguage,
                        youtubeLinks, onOpenLinkSettings, onOpenYoutubeSettings)
                    SettingsPage.Playback -> {
                        ShortsSettings(preferences, onToggle, choices, onChoose, blockedShortsChannels, onClearBlockedShorts)
                        PlaybackSettings(preferences, onToggle)
                    }
                    SettingsPage.Notifications -> NotificationSettings(notificationsEnabled, onOpenNotificationSettings)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

private val SettingsPage.title: String
    @Composable get() = when (this) {
        SettingsPage.Home -> stringResource(R.string.settings_title)
        SettingsPage.General -> stringResource(R.string.settings_general)
        SettingsPage.Playback -> stringResource(R.string.settings_playback)
        SettingsPage.Notifications -> stringResource(R.string.settings_notifications)
    }

@Composable
private fun SettingsTopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(DesignTokens.TopBarHeight).testTag("settings-topbar"),
        verticalAlignment = Alignment.CenterVertically) {
        AppIconButton(AppIcon.Back, stringResource(R.string.a11y_back), diameter = 48.dp, onClick = onBack)
        AppText(title, Modifier.padding(end = 16.dp), size = 20, line = 28, weight = FontWeight.Medium)
    }
}

@Composable
private fun SettingsMore(onAbout: () -> Unit, onAdvanced: (() -> Unit)?) {
    SettingsSection(stringResource(R.string.settings_group_about)) {
        if (onAdvanced != null) SettingsRow(stringResource(R.string.settings_advanced),
            stringResource(R.string.settings_advanced_summary), tag = "settings-row-advanced",
            icon = AppIcon.Settings, onClick = onAdvanced)
        SettingsRow(stringResource(R.string.settings_about_title), stringResource(R.string.settings_about_summary),
            tag = "settings-row-about", icon = AppIcon.Info, onClick = onAbout)
    }
}

@Composable
private fun GeneralSettings(
    preferences: Map<String, Boolean>,
    onToggle: (String, Boolean) -> Unit,
    onSelectTheme: (ThemeMode) -> Unit,
    onSelectAccent: (AccentColor) -> Unit,
    feedLayout: FeedLayout,
    onSelectFeedLayout: (FeedLayout) -> Unit,
    onSelectLanguage: (String) -> Unit,
    youtubeLinks: Boolean?,
    onOpenLinkSettings: () -> Unit,
    onOpenYoutubeSettings: () -> Unit,
) {
    var themeDialog by remember { mutableStateOf(false) }
    var accentDialog by remember { mutableStateOf(false) }
    var layoutDialog by remember { mutableStateOf(false) }
    var languageDialog by remember { mutableStateOf(false) }
    val context = LocalContext.current
    SettingsSection(stringResource(R.string.settings_group_appearance)) {
    SettingsRow(stringResource(R.string.settings_theme),
        value = stringResource(when (AppAppearance.mode) {
            ThemeMode.System -> R.string.settings_theme_system
            ThemeMode.Light -> R.string.settings_theme_light
            ThemeMode.Dark -> R.string.settings_theme_dark
            ThemeMode.DarkGrey -> R.string.settings_theme_dark_grey
        }), tag = "settings-row-theme", icon = AppIcon.Moon, onClick = { themeDialog = true })
    SettingsRow(stringResource(R.string.settings_accent), value = stringResource(AppAppearance.accent.labelRes),
        tag = "settings-row-accent", icon = AppIcon.Palette, onClick = { accentDialog = true })
    SettingsRow(stringResource(R.string.settings_feed_layout), value = stringResource(feedLayout.labelRes),
        tag = "settings-row-feed-layout", icon = AppIcon.ChannelGrid, onClick = { layoutDialog = true })
    SettingsToggle(stringResource(R.string.settings_player_glow), stringResource(R.string.settings_player_glow_summary),
        PreferenceKeys.PLAYER_GLOW, preferences, onToggle, AppIcon.Sparkle)
    }
    SettingsSection(stringResource(R.string.settings_group_feed)) {
    SettingsToggle(stringResource(R.string.settings_hide_shorts), stringResource(R.string.settings_hide_shorts_summary),
        PreferenceKeys.ENABLE_HIDE_SHORTS, preferences, onToggle, AppIcon.Shorts)
    SettingsToggle(stringResource(R.string.settings_hide_watched), stringResource(R.string.settings_hide_watched_summary),
        PreferenceKeys.ENABLE_HIDE_WATCHED, preferences, onToggle, AppIcon.Check)
    SettingsToggle(stringResource(R.string.settings_hide_related), stringResource(R.string.settings_hide_related_summary),
        PreferenceKeys.ENABLE_HIDE_RELATED, preferences, onToggle, AppIcon.Playlist)
    }
    SettingsSection(stringResource(R.string.settings_group_privacy)) {
    SettingsToggle(stringResource(R.string.settings_private_browsing), stringResource(R.string.settings_private_browsing_summary),
        PreferenceKeys.PRIVATE_BROWSING, preferences, onToggle, AppIcon.Lock)
    SettingsToggle(stringResource(R.string.settings_data_saver), stringResource(R.string.settings_data_saver_summary),
        PreferenceKeys.DATA_SAVER, preferences, onToggle, AppIcon.DataSaver)
    }
    SettingsSection(stringResource(R.string.settings_group_links)) {
    // LiTube #65: Android 12+ only sends YouTube links here once they're on in the app's settings.
    SettingsRow(stringResource(R.string.settings_open_links), stringResource(R.string.settings_open_links_summary),
        value = youtubeLinks?.let { stringResource(if (it) R.string.settings_notifications_state_on else R.string.settings_notifications_state_off) },
        tag = "settings-row-open-links", icon = AppIcon.Globe, onClick = onOpenLinkSettings)
    // LiTube #389: Restricted Mode and the other account settings live on YouTube's own site.
    SettingsRow(stringResource(R.string.settings_youtube_account), stringResource(R.string.settings_youtube_account_summary),
        tag = "settings-row-youtube-account", icon = AppIcon.You, onClick = onOpenYoutubeSettings)
    }
    if (themeDialog) RadioDialog(
        title = stringResource(R.string.settings_theme),
        options = ThemeMode.entries.map { mode ->
            stringResource(when (mode) {
                ThemeMode.System -> R.string.settings_theme_system
                ThemeMode.Light -> R.string.settings_theme_light
                ThemeMode.Dark -> R.string.settings_theme_dark
                ThemeMode.DarkGrey -> R.string.settings_theme_dark_grey
            }) to (mode == AppAppearance.mode)
        },
        tag = "theme-dialog",
        onSelect = { index -> onSelectTheme(ThemeMode.entries[index]); themeDialog = false },
        onDismiss = { themeDialog = false })
    if (accentDialog) RadioDialog(
        title = stringResource(R.string.settings_accent),
        options = AccentColor.entries.map { color ->
            stringResource(if (color == AccentColor.Wallpaper && !wallpaperAvailable()) R.string.settings_accent_wallpaper_unavailable
                else color.labelRes) to (color == AppAppearance.accent)
        },
        tag = "accent-dialog",
        swatches = AccentColor.entries.map { accentSwatch(it) },
        onSelect = { index -> onSelectAccent(AccentColor.entries[index]); accentDialog = false },
        onDismiss = { accentDialog = false })
    if (layoutDialog) RadioDialog(
        title = stringResource(R.string.settings_feed_layout),
        options = FeedLayout.entries.map { stringResource(it.labelRes) to (it == feedLayout) },
        tag = "feed-layout-dialog",
        onSelect = { index -> onSelectFeedLayout(FeedLayout.entries[index]); layoutDialog = false },
        onDismiss = { layoutDialog = false })
    if (languageDialog) RadioDialog(
        title = stringResource(R.string.settings_language),
        options = AppLocale.OPTIONS.map { (tag, label) ->
            label to (tag == AppLocale.tag(context))
        },
        tag = "language-dialog",
        onSelect = { index -> onSelectLanguage(AppLocale.OPTIONS[index].first); languageDialog = false },
        onDismiss = { languageDialog = false })
}

@Composable
private fun ShortsSettings(preferences: Map<String, Boolean>, onToggle: (String, Boolean) -> Unit,
    choices: Map<String, String>, onChoose: (String, String) -> Unit, blockedChannels: Int, onClearBlocked: () -> Unit) {
    SettingsSection(stringResource(R.string.settings_group_shorts)) {
    SettingsToggle(stringResource(R.string.settings_shorts_auto_advance), stringResource(R.string.settings_shorts_auto_advance_summary),
        PreferenceKeys.SHORTS_AUTO_ADVANCE, preferences, onToggle, AppIcon.ShortsPlay)
    SettingsToggle(stringResource(R.string.settings_hide_seen_shorts), stringResource(R.string.settings_hide_seen_shorts_summary),
        PreferenceKeys.HIDE_SEEN_SHORTS, preferences, onToggle, AppIcon.Check)
    SettingsToggle(stringResource(R.string.settings_remember_shorts), stringResource(R.string.settings_remember_shorts_summary),
        PreferenceKeys.REMEMBER_SHORTS_PLAYBACK, preferences, onToggle, AppIcon.Settings)
    SettingsChoice(stringResource(R.string.settings_shorts_limit), com.hhst.youtubelite.extension.PreferenceChoices.SHORTS_DAILY_LIMIT,
        choices, onChoose, stringResource(R.string.settings_shorts_limit_summary), AppIcon.Clock)
    SettingsRow(stringResource(R.string.settings_shorts_blocked),
        stringResource(if (blockedChannels == 0) R.string.settings_shorts_blocked_none else R.string.settings_shorts_blocked_clear),
        value = blockedChannels.takeIf { it > 0 }?.toString(), tag = "settings-row-shorts-blocked", icon = AppIcon.Block,
        onClick = if (blockedChannels == 0) null else onClearBlocked)
    }
}

@Composable
private fun PlaybackSettings(preferences: Map<String, Boolean>, onToggle: (String, Boolean) -> Unit) {
    SettingsSection(stringResource(R.string.settings_playback)) {
    SettingsToggle(stringResource(R.string.settings_background_play), stringResource(R.string.settings_background_play_summary),
        PreferenceKeys.ENABLE_BACKGROUND_PLAY, preferences, onToggle, AppIcon.Play)
    SettingsToggle(stringResource(R.string.settings_stop_on_swipe), stringResource(R.string.settings_stop_on_swipe_summary),
        PreferenceKeys.STOP_ON_SWIPE_AWAY, preferences, onToggle, AppIcon.Close)
    SettingsToggle(stringResource(R.string.settings_pip), stringResource(R.string.settings_pip_summary),
        PreferenceKeys.ENABLE_PIP, preferences, onToggle, AppIcon.PictureInPicture)
    SettingsToggle(stringResource(R.string.settings_remember_position), stringResource(R.string.settings_remember_position_summary),
        PreferenceKeys.REMEMBER_LAST_POSITION, preferences, onToggle, AppIcon.Clock)
    SettingsToggle(stringResource(R.string.settings_show_player_title), stringResource(R.string.settings_show_player_title_summary),
        PreferenceKeys.SHOW_PLAYER_TITLE, preferences, onToggle, AppIcon.VideoOutline)
    // The same switch as on the TV. A screen with one refresh rate can't follow the video, and says so.
    val activity = LocalContext.current as? android.app.Activity
    val canSwitch = remember(activity) { activity?.let { com.hhst.youtubelite.player.FrameRateMatch.canSwitch(it) } ?: false }
    SettingsToggle(stringResource(R.string.settings_match_frame_rate),
        stringResource(if (canSwitch) R.string.settings_match_frame_rate_summary else R.string.settings_match_frame_rate_unsupported),
        PreferenceKeys.MATCH_FRAME_RATE, preferences, onToggle, AppIcon.Sparkle)
    }
}

@Composable
private fun NotificationSettings(notificationsEnabled: Boolean, onOpen: () -> Unit) {
    SettingsSection(stringResource(R.string.settings_notifications)) {
    SettingsRow(stringResource(R.string.settings_notifications),
        value = stringResource(if (notificationsEnabled) R.string.settings_notifications_state_on
        else R.string.settings_notifications_state_off),
        tag = "settings-notifications-state", icon = AppIcon.Bell)
    SettingsRow(stringResource(R.string.settings_open_system_settings), stringResource(R.string.settings_open_system_settings_summary),
        tag = "settings-open-notification-settings", icon = AppIcon.OpenWith, onClick = onOpen)
    }
}

@Composable
internal fun RadioDialog(title: String, options: List<Pair<String, Boolean>>, tag: String,
                        onSelect: (Int) -> Unit, onDismiss: () -> Unit,
                        swatches: List<androidx.compose.ui.graphics.Color>? = null) {
    val haptic = com.hhst.youtubelite.ui.design.rememberHapticAction()
    com.hhst.youtubelite.ui.components.AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { AppText(title, size = 16, line = 22, weight = FontWeight.Medium) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag(tag)) {
                options.forEachIndexed { index, (label, selected) ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp)
                        .selectable(selected = selected, role = Role.RadioButton, onClick = { if (!selected) haptic(); onSelect(index) })
                        .testTag("$tag-option-$index").padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        swatches?.getOrNull(index)?.let { swatch ->
                            Box(Modifier.padding(end = 12.dp).size(20.dp)
                                .background(swatch, androidx.compose.foundation.shape.RoundedCornerShape(4.dp)))
                        }
                        AppText(label, Modifier.weight(1f), size = 14, line = 20)
                        if (selected) AppIcon(AppIcon.Check, color = com.hhst.youtubelite.ui.theme.AppStyle.Action,
                            modifier = Modifier.size(18.dp))
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            com.hhst.youtubelite.ui.components.AppTextButton(onClick = onDismiss) {
                AppText(stringResource(R.string.cancel))
            }
        })
}

internal val AccentColor.labelRes: Int get() = when (this) {
    AccentColor.Red -> R.string.settings_accent_red
    AccentColor.Blue -> R.string.settings_accent_blue
    AccentColor.Green -> R.string.settings_accent_green
    AccentColor.Purple -> R.string.settings_accent_purple
    AccentColor.Wallpaper -> R.string.settings_accent_wallpaper
}

internal val FeedLayout.labelRes: Int get() = when (this) {
    FeedLayout.Cards -> R.string.settings_feed_layout_cards
    FeedLayout.List -> R.string.settings_feed_layout_list
    FeedLayout.Grid -> R.string.settings_feed_layout_grid
}

private fun wallpaperAvailable() = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S

/** The colour each choice shows on this page, so the dialog previews the real shade. */
@Composable
private fun accentSwatch(color: AccentColor): androidx.compose.ui.graphics.Color {
    val dark = com.hhst.youtubelite.ui.design.DesignTokens.Background.let {
        it.luminance() < 0.5f }
    val context = LocalContext.current
    return com.hhst.youtubelite.ui.design.LightAppPalette.withAccent(color, dark,
        com.hhst.youtubelite.ui.design.wallpaperAccent(context, dark)).accent
}
