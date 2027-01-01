package com.hhst.youtubelite.tv.browse

import com.hhst.youtubelite.ui.showMessage

import com.hhst.youtubelite.tv.pickedMark

import androidx.compose.ui.draw.drawWithContent

import androidx.compose.foundation.border

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.LocalContentColor
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.hhst.youtubelite.extension.ExtensionManager
import com.hhst.youtubelite.extension.PreferenceKeys
import com.hhst.youtubelite.tv.TvColors
import com.hhst.youtubelite.tv.TvMenu
import com.hhst.youtubelite.tv.TvMenuHeader
import com.hhst.youtubelite.tv.TvMenuRow
import com.hhst.youtubelite.tv.TvSwitch
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.tv.TvLinkUiState
import androidx.compose.ui.platform.LocalContext
import com.hhst.youtubelite.update.UpdateUi
import com.hhst.youtubelite.update.UpdateWatch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The app's settings, shared with the phone screens through the same store. */
internal interface TvSettingsStore {
    val values: StateFlow<Map<String, Boolean>>
    fun set(key: String, enabled: Boolean)
    /** Settings with a list of values (quality, languages, skip step), by key. */
    val choices: StateFlow<Map<String, String>> get() = MutableStateFlow(emptyMap())
    fun choose(key: String, value: String) {}
    fun clearSearchHistory() {}
    /** Channels hidden with Don't recommend channel, and showing their Shorts again. */
    val blockedShortsChannels: Int get() = 0
    fun clearBlockedShorts() {}
    /** The accent colour, shared with the phone screens. */
    val accent: com.hhst.youtubelite.ui.theme.AccentColor get() = com.hhst.youtubelite.ui.theme.AppAppearance.accent
    fun setAccent(color: com.hhst.youtubelite.ui.theme.AccentColor) = com.hhst.youtubelite.ui.theme.AppAppearance.updateAccent(color)
}

internal class ExtensionTvSettings(private val prefs: ExtensionManager) : TvSettingsStore {
    private val _values = MutableStateFlow(prefs.allPreferences())
    override val values: StateFlow<Map<String, Boolean>> = _values.asStateFlow()
    private val _choices = MutableStateFlow(prefs.allChoices())
    override val choices: StateFlow<Map<String, String>> = _choices.asStateFlow()
    private val listener: (String) -> Unit = {
        _values.value = prefs.allPreferences()
        _choices.value = prefs.allChoices()
    }

    init { prefs.addOnChangedListener(listener) }

    override fun set(key: String, enabled: Boolean) = prefs.setEnabled(key, enabled)

    override fun choose(key: String, value: String) = prefs.setChoice(key, value)

    override fun setAccent(color: com.hhst.youtubelite.ui.theme.AccentColor) {
        prefs.setAccentColor(color)
        com.hhst.youtubelite.ui.theme.AppAppearance.updateAccent(color)
    }

    override fun clearSearchHistory() {
        org.koin.java.KoinJavaComponent.get<com.hhst.youtubelite.data.media.ContentRepositories>(
            com.hhst.youtubelite.data.media.ContentRepositories::class.java).suggestions.clear()
    }

    private val shortsMemory get() = org.koin.java.KoinJavaComponent.getKoin().getOrNull<com.hhst.youtubelite.shorts.data.ShortsMemory>()
    override val blockedShortsChannels: Int get() = shortsMemory?.blockedCount ?: 0
    override fun clearBlockedShorts() { shortsMemory?.clearBlocked() }

    fun close() = prefs.removeOnChangedListener(listener)
}

/** One setting on the right of Settings. */
internal sealed interface TvSetting {
    val title: String
}

internal data class TvToggle(val key: String, override val title: String, val summary: String = "") : TvSetting

/** A setting with a list of values: pressing opens the list on the right. */
internal data class TvChoice(val key: String, override val title: String) : TvSetting

/** Account, phones, updates, clear history: a row that does something. */
internal data class TvAction(val id: String, override val title: String) : TvSetting

internal data class TvToggleGroup(val title: String, val toggles: List<TvSetting>, val icon: AppIcon? = null)

/** Keys whose change alters what browse lists show, so they are read again. */
internal val LIST_KEYS = setOf(PreferenceKeys.ENABLE_HIDE_SHORTS, PreferenceKeys.ENABLE_HIDE_WATCHED, PreferenceKeys.HIDE_SEEN_SHORTS)

internal const val ACTION_ACCOUNT = "account"
internal const val ACTION_PHONES = "phones"
internal const val ACTION_UPDATES = "updates"
internal const val ACTION_CLEAR_SEARCH = "clear_search"
internal const val ACTION_SEND_LOG = "send_log"
internal const val ACTION_ACCENT = "accent"
internal const val ACTION_CLEAR_BLOCKED = "clear_blocked_shorts"

/**
 * Every phone setting that means something on a TV (gestures, PiP and haptics don't), in
 * groups of what you'd look for together: who you are, what the feeds show, how videos
 * play and what the player shows, sound and captions, SponsorBlock, privacy, the look, and
 * the app itself.
 */
internal val TV_SETTING_GROUPS = listOf(
    TvToggleGroup(GROUP_ACCOUNT, listOf(
        TvAction(ACTION_ACCOUNT, "Account"),
        TvAction(ACTION_PHONES, "Forget paired phones"),
    ), AppIcon.You),
    TvToggleGroup("Home and feeds", listOf(
        TvToggle(PreferenceKeys.ENABLE_HIDE_SHORTS, "Hide Shorts", "Leave Shorts out of Home, Subscriptions and Explore"),
        TvToggle(PreferenceKeys.ENABLE_HIDE_WATCHED, "Hide watched videos", "Leave out videos you've already watched"),
        TvChoice(com.hhst.youtubelite.extension.PreferenceChoices.FEED_PREVIEWS, "Video previews"),
        TvToggle(PreferenceKeys.FEED_PREVIEW_SOUND, "Preview sound", "Previews play with sound, unless music is playing"),
        TvToggle(PreferenceKeys.DEARROW_TITLES, "Better titles (DeArrow)", "Crowd-sourced titles instead of clickbait"),
        TvToggle(PreferenceKeys.DEARROW_THUMBNAILS, "Better thumbnails (DeArrow)", "Crowd-sourced thumbnails instead of clickbait"),
        TvToggle(PreferenceKeys.USE_ORIGINAL_TITLE, "Original titles", "Show titles in their original language, not translated"),
    ), AppIcon.Home),
    TvToggleGroup("Playback", listOf(
        TvToggle(PreferenceKeys.ENABLE_AUTOPLAY, "Autoplay", "Play the next video when one ends"),
        TvToggle(PreferenceKeys.REMEMBER_LAST_POSITION, "Resume videos", "Start where you left off"),
        TvChoice(com.hhst.youtubelite.extension.PreferenceChoices.DEFAULT_QUALITY_WIFI, "Default quality"),
        TvToggle(PreferenceKeys.REMEMBER_QUALITY, "Remember quality", "Keep the quality you last picked for the next video"),
        TvToggle(PreferenceKeys.REMEMBER_PLAYBACK_SPEED, "Remember speed", "Keep the speed you last picked for the next video"),
        TvChoice(com.hhst.youtubelite.extension.PreferenceChoices.SEEK_STEP, "Skip step"),
        TvToggle(PreferenceKeys.MATCH_FRAME_RATE, "Match frame rate", "Smoother films: the TV follows the video's frame rate"),
        TvToggle(PreferenceKeys.ENABLE_SHOW_LIKES, "Show likes", "Like counts on the video's info"),
        TvToggle(PreferenceKeys.ENABLE_DISPLAY_DISLIKES, "Show dislikes", "Dislike counts from Return YouTube Dislike"),
        TvToggle(PreferenceKeys.ENABLE_HIDE_RELATED, "Hide recommended videos", "No recommended row under the player"),
        TvToggle(PreferenceKeys.FAST_CONNECTION, "Fast connection (HTTP/3)", "Turn off if videos stop loading"),
    ), AppIcon.Play),
    TvToggleGroup("Shorts", listOf(
        TvToggle(PreferenceKeys.SHORTS_AUTO_ADVANCE, "Play next Short automatically", "When a Short ends, go to the next one instead of replaying it"),
        TvToggle(PreferenceKeys.HIDE_SEEN_SHORTS, "Hide Shorts you've seen", "A Short you've watched doesn't come back in the Shorts feeds"),
        TvToggle(PreferenceKeys.REMEMBER_SHORTS_PLAYBACK, "Remember speed and quality", "Shorts keep their own, apart from your other videos"),
        TvChoice(com.hhst.youtubelite.extension.PreferenceChoices.SHORTS_DAILY_LIMIT, "Daily Shorts limit"),
        TvAction(ACTION_CLEAR_BLOCKED, "Hidden Shorts channels"),
    ), AppIcon.Shorts),
    TvToggleGroup("Captions & audio", listOf(
        TvToggle(PreferenceKeys.CAPTIONS_ON, "Captions on", "Turn captions on for every video"),
        TvChoice(com.hhst.youtubelite.extension.PreferenceChoices.CAPTION_LANGUAGE, "Caption language"),
        TvChoice(com.hhst.youtubelite.extension.PreferenceChoices.AUDIO_LANGUAGE, "Audio language"),
        TvChoice(com.hhst.youtubelite.extension.PreferenceChoices.AUDIO_DELAY_MS, "Audio delay"),
        TvToggle(PreferenceKeys.VOLUME_LEVELLING, "Volume levelling", "Loud videos play at an even level"),
        TvToggle(PreferenceKeys.SKIP_SILENCE, "Skip silence", "Skip quiet parts in talks and podcasts"),
    ), AppIcon.Comment),
    TvToggleGroup("SponsorBlock", listOf(
        TvToggle(PreferenceKeys.SKIP_SPONSORS, "Skip sponsors", "Paid ads read out in the video"),
        TvToggle(PreferenceKeys.SKIP_SELF_PROMO, "Skip self-promotion", "Merch, Patreon and the creator's other channels"),
        TvToggle(PreferenceKeys.SKIP_INTERACTION, "Skip subscribe reminders", "\"Like and subscribe\" asks"),
        TvToggle(PreferenceKeys.SKIP_INTRO, "Skip intros", "Opening animations and intro music"),
        TvToggle(PreferenceKeys.SKIP_OUTRO, "Skip end cards", "Credits and end screens"),
        TvToggle(PreferenceKeys.SKIP_PREVIEW, "Skip previews and recaps", "Clips of what's coming or what happened before"),
        TvToggle(PreferenceKeys.SKIP_FILLER, "Skip filler", "Tangents and jokes that aren't the main content"),
        TvToggle(PreferenceKeys.SKIP_MUSIC_OFFTOPIC, "Skip non-music parts", "Talking in music videos"),
        TvToggle(PreferenceKeys.SKIP_POI_HIGHLIGHT, "Jump to the highlight", "Start at the part most people came for"),
        TvToggle(PreferenceKeys.SPONSOR_COUNTDOWN, "Count down before skipping", "A few seconds' warning, so you can stay"),
        TvToggle(PreferenceKeys.SPONSOR_LABELS, "Label sponsored videos", "A tag on videos that are one long ad"),
    ), AppIcon.Block),
    TvToggleGroup("Privacy and data", listOf(
        TvToggle(PreferenceKeys.PRIVATE_BROWSING, "Private browsing", "Don't add what you watch to your history"),
        TvToggle(PreferenceKeys.SEARCH_HISTORY_PAUSED, "Pause search history", "Don't save what you search for"),
        TvAction(ACTION_CLEAR_SEARCH, "Clear search history"),
        TvToggle(PreferenceKeys.DATA_SAVER, "Data saver", "Lower quality and smaller thumbnails"),
    ), AppIcon.Lock),
    TvToggleGroup("Look and screen", listOf(
        TvAction(ACTION_ACCENT, "Accent colour"),
        TvToggle(PreferenceKeys.TV_SCREENSAVER, "Screensaver", "Pictures from Home after 3 minutes idle; the TV sleeps as usual after 30 more"),
    ), AppIcon.Moon),
    TvToggleGroup("About", listOf(TvAction(ACTION_UPDATES, "Check for updates"),
        TvAction(ACTION_SEND_LOG, "Send diagnostic log")), AppIcon.Info),
)

/** The group Settings opens on: the first, except in still pictures of the others. */
internal val LocalSettingsGroup = androidx.compose.runtime.staticCompositionLocalOf { 0 }

private const val GROUP_ACCOUNT = "Account and phones"

/** The accent colours a TV offers, in the order Accent colour steps through them (no wallpaper on a TV). */
internal val TV_ACCENTS = com.hhst.youtubelite.ui.theme.AccentColor.entries - com.hhst.youtubelite.ui.theme.AccentColor.Wallpaper

/** The accent after [current], round to the first again. */
internal fun nextTvAccent(current: com.hhst.youtubelite.ui.theme.AccentColor): com.hhst.youtubelite.ui.theme.AccentColor =
    TV_ACCENTS[(TV_ACCENTS.indexOf(current) + 1) % TV_ACCENTS.size]

/**
 * Settings in two panes: the groups down the left, the picked group's settings in two
 * columns on the right. Moving through the groups shows each one; Right goes into it and
 * Left comes back. A setting with a list of values opens that list on the right.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun SettingsSection(
    link: TvLinkUiState,
    account: String?,
    settings: TvSettingsStore,
    version: String,
    onForgetPhones: () -> Unit,
    onSignOut: () -> Unit,
    onSignIn: () -> Unit,
) {
    val values by settings.values.collectAsStateWithLifecycle()
    val choices by settings.choices.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val startGroup = LocalSettingsGroup.current
    var selected by rememberSaveable { mutableIntStateOf(startGroup) }
    val groupFocus = remember { TV_SETTING_GROUPS.map { FocusRequester() } }
    val firstSetting = remember { FocusRequester() }
    var picking by remember { mutableStateOf<TvChoice?>(null) }
    // Send diagnostic log: null closed, Writing while the log is written, then the code to scan.
    var logShare by remember { mutableStateOf<LogShareUi?>(null) }
    val logRow = remember { FocusRequester() }
    // The row a list was opened from, to come back to when it closes.
    var returnToRow by remember { mutableStateOf<FocusRequester?>(null) }
    val scope = rememberCoroutineScope()
    // Settings opens on its group list, at the group last looked at.
    LaunchedEffect(Unit) { com.hhst.youtubelite.tv.requestFocusSoon(groupFocus[selected]) }
    val group = TV_SETTING_GROUPS[selected]
    var blocked by remember { mutableIntStateOf(settings.blockedShortsChannels) }

    fun act(action: TvAction) { when (action.id) {
        ACTION_ACCOUNT -> if (account != null) onSignOut() else onSignIn()
        ACTION_PHONES -> onForgetPhones()
        ACTION_ACCENT -> settings.setAccent(nextTvAccent(settings.accent))
        ACTION_SEND_LOG -> {
            logShare = LogShareUi.Writing
            scope.launch {
                val offer = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { com.hhst.youtubelite.tv.TvLogShare.start(context) }.getOrNull()
                }
                if (logShare == LogShareUi.Writing) logShare = offer?.let(LogShareUi::Ready) ?: LogShareUi.Failed
                else com.hhst.youtubelite.tv.TvLogShare.stop()
            }
        }
        ACTION_CLEAR_BLOCKED -> {
            settings.clearBlockedShorts()
            blocked = settings.blockedShortsChannels
            context.showMessage("Their Shorts show again")
        }
        ACTION_CLEAR_SEARCH -> {
            settings.clearSearchHistory()
            context.showMessage("Search history cleared")
        }
        else -> {
            // A newer version opens its panel, even one closed with Not now before.
            UpdateWatch.showBanner(context)
            if (UpdateWatch.waitingVersion == null) UpdateWatch.checkOnly(context)
        }
    } }

    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize()) {
        // The groups, under a header that stays put: the list scrolls beneath it, so coming back
        // up from the bottom never leaves "Settings" half off the top of the screen.
        Column(
            Modifier.width(GROUPS_WIDTH).fillMaxHeight().background(com.hhst.youtubelite.tv.TvSharp.SlabFill)
                .drawWithContent {
                    drawContent()
                    drawRect(com.hhst.youtubelite.tv.TvSharp.Edge, androidx.compose.ui.geometry.Offset(size.width - 1.dp.toPx(), 0f),
                        androidx.compose.ui.geometry.Size(1.dp.toPx(), size.height))
                },
        ) {
        // The title, then the version under it, the same as the group's title and note on the right, on one line with them.
        Column(Modifier.padding(start = 28.dp, top = 28.dp, end = 16.dp, bottom = 12.dp)) {
            Text("Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = TvColors.Text)
            Text("Puretube $version", style = MaterialTheme.typography.bodyMedium, color = TvColors.Muted,
                maxLines = 1, modifier = Modifier.padding(top = 4.dp))
        }
        com.hhst.youtubelite.tv.TvMenuScroll {
        LazyColumn(
            modifier = Modifier.fillMaxWidth().weight(1f).focusRestorer(groupFocus[selected]),
            contentPadding = PaddingValues(start = 20.dp, top = 4.dp, end = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            items(TV_SETTING_GROUPS.size, key = { TV_SETTING_GROUPS[it].title }) { index ->
                val item = TV_SETTING_GROUPS[index]
                val count = item.toggles.count { it is TvToggle || it is TvChoice }
                TvMenuRow(
                    item.title,
                    { runCatching { firstSetting.requestFocus() } },
                    Modifier.focusRequester(groupFocus[index]).onFocusChanged { if (it.isFocused) selected = index }
                        // The open group keeps a soft fill and the accent mark while you're in its settings.
                        .then(if (index == selected) Modifier.background(com.hhst.youtubelite.tv.TvSharp.Picked, TvMenu.RowShape) else Modifier)
                        .pickedMark(index == selected, com.hhst.youtubelite.ui.design.DesignTokens.Accent),
                    icon = item.icon,
                    value = count.takeIf { it > 1 }?.toString(),
                    checked = index == selected,
                    compact = true,
                )
            }
        }
        }
        }
        // The picked group's settings.
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 32.dp, top = 28.dp, end = 32.dp)) {
            Text(group.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = TvColors.Text)
            Text(groupNote(group, account, link), style = MaterialTheme.typography.bodyMedium, color = TvColors.Muted,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))
            com.hhst.youtubelite.tv.TvMenuScroll {
            key(selected) {
            LazyVerticalGrid(
                // One column, as on Google TV: every name and note has the full width and wraps
                // onto a second line instead of being cut short.
                columns = GridCells.Fixed(1),
                modifier = Modifier.fillMaxSize().focusRestorer(firstSetting),
                contentPadding = PaddingValues(bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(group.toggles.size, key = { group.toggles[it].title }) { index ->
                    val setting = group.toggles[index]
                    val base = if (index == 0) Modifier.focusRequester(firstSetting) else Modifier
                    val cell = Modifier.heightIn(min = SETTING_CARD).background(com.hhst.youtubelite.tv.TvSharp.SlabFill, TvMenu.RowShape)
                        .border(com.hhst.youtubelite.tv.TvSharp.EdgeStroke, TvMenu.RowShape)
                    when (setting) {
                        is TvToggle -> {
                            val on = values[setting.key] == true
                            TvMenuRow(setting.title, { settings.set(setting.key, !on) }, base.then(cell),
                                summary = setting.summary) { TvSwitch(on) }
                        }
                        is TvChoice -> {
                            val options = com.hhst.youtubelite.extension.PreferenceChoices.setting(setting.key)
                            val current = choices[setting.key] ?: options?.default.orEmpty()
                            val me = remember { FocusRequester() }
                            TvMenuRow(setting.title, {
                                picking = setting
                                returnToRow = me
                            }, base.then(cell).focusRequester(me), summary = options?.label(current), opens = true)
                        }
                        is TvAction -> TvMenuRow(actionTitle(setting, account), { act(setting) },
                            base.then(cell).then(if (setting.id == ACTION_SEND_LOG) Modifier.focusRequester(logRow) else Modifier),
                            summary = if (setting.id == ACTION_CLEAR_BLOCKED) when (blocked) {
                                0 -> "None. Hide one from a Short's menu with Don't recommend channel"
                                1 -> "1 channel. Press to show its Shorts again"
                                else -> "$blocked channels. Press to show their Shorts again"
                            } else actionSummary(setting, account, link, version),
                            enabled = when (setting.id) {
                                ACTION_PHONES -> link.pairedPhones.isNotEmpty()
                                ACTION_CLEAR_BLOCKED -> blocked > 0
                                else -> true
                            })
                    }
                }
            }
            }
            }
        }
    }
    logShare?.let { share ->
        val close = {
            logShare = null
            com.hhst.youtubelite.tv.TvLogShare.stop()
            scope.launch { com.hhst.youtubelite.tv.requestFocusSoon(logRow) }
            Unit
        }
        androidx.activity.compose.BackHandler(onBack = close)
        DisposableEffect(Unit) { onDispose { com.hhst.youtubelite.tv.TvLogShare.stop() } }
        com.hhst.youtubelite.tv.TvSidePanel("Send diagnostic log", eyebrow = "About") {
            LogSharePanel(share, close)
        }
    }
    picking?.let { choice ->
        val options = com.hhst.youtubelite.extension.PreferenceChoices.setting(choice.key) ?: return@let
        val current = choices[choice.key] ?: options.default
        val close = {
            picking = null
            returnToRow?.let { row -> scope.launch { com.hhst.youtubelite.tv.requestFocusSoon(row) } }
            Unit
        }
        androidx.activity.compose.BackHandler(onBack = close)
        com.hhst.youtubelite.tv.TvSidePanel(choice.title, eyebrow = group.title) {
            Box(Modifier.okPress(choice.key)) {
                com.hhst.youtubelite.tv.TvPanelList(
                    options.options.map { com.hhst.youtubelite.tv.TvPanelRow(it.value.ifEmpty { "-" }, it.label, checked = it.value == current) },
                    focusKey = current.ifEmpty { "-" },
                ) { row ->
                    settings.choose(choice.key, if (row.key == "-") "" else row.key)
                    close()
                }
            }
        }
    }
    }
}

/** The line under a group's title. */
private fun groupNote(group: TvToggleGroup, account: String?, link: TvLinkUiState): String = when (group.title) {
    GROUP_ACCOUNT -> (if (account != null) "Signed in as $account" else "Not signed in") +
        link.tvName.takeIf(String::isNotBlank)?.let { ". This TV is $it." }.orEmpty()
    else -> "Left goes back to the list. Changes save at once."
}

private fun actionTitle(action: TvAction, account: String?): String = when (action.id) {
    ACTION_ACCOUNT -> if (account != null) "Sign out on this TV" else "Sign in"
    ACTION_UPDATES -> UpdateWatch.waitingVersion?.let { "Update to Puretube $it" } ?: action.title
    else -> action.title
}

private fun actionSummary(action: TvAction, account: String?, link: TvLinkUiState, version: String): String = when (action.id) {
    ACTION_ACCOUNT -> if (account != null) "Signed in as $account" else "See your subscriptions, history and playlists"
    ACTION_PHONES -> if (link.pairedPhones.isEmpty()) "No paired phones" else link.pairedPhones.joinToString(", ")
    ACTION_CLEAR_SEARCH -> "Forget past searches on this TV"
    ACTION_ACCENT -> "${com.hhst.youtubelite.ui.theme.AppAppearance.accent.name}. Press for the next colour"
    ACTION_SEND_LOG -> "Get this TV's log on your phone, to send when something goes wrong"
    ACTION_UPDATES -> updateSummary(UpdateWatch.ui, version, UpdateWatch.waitingVersion)
    else -> ""
}

private val GROUPS_WIDTH = 260.dp

/** What the Check for updates row says under its title. */
internal fun updateSummary(ui: UpdateUi, installed: String, waiting: String?): String = when {
    ui is UpdateUi.Checking -> "Checking…"
    ui is UpdateUi.Error -> ui.message
    waiting != null -> "You have $installed. Press to see what's new and install."
    ui is UpdateUi.UpToDate -> "You have the latest version, $installed."
    else -> "You have Puretube $installed."
}

internal sealed interface LogShareUi {
    data object Writing : LogShareUi
    data object Failed : LogShareUi
    data class Ready(val offer: com.hhst.youtubelite.tv.TvLogShare.Offer) : LogShareUi
}

/** The code to scan with the phone, the address for typing, and a Done button. */
@Composable
private fun LogSharePanel(share: LogShareUi, onDone: () -> Unit) {
    val done = remember { FocusRequester() }
    LaunchedEffect(Unit) { com.hhst.youtubelite.tv.requestFocusSoon(done) }
    Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        when (share) {
            LogShareUi.Writing -> Text("Writing the log…", color = TvColors.Text, style = MaterialTheme.typography.titleMedium)
            LogShareUi.Failed -> Text("This TV isn't on Wi-Fi, so the log can't reach your phone. Connect the TV and try again.",
                color = TvColors.Text, style = MaterialTheme.typography.bodyLarge)
            is LogShareUi.Ready -> {
                Text("Point your phone's camera at the code and open the link. The phone downloads the log, then send it on from there.",
                    color = TvColors.Text, style = MaterialTheme.typography.bodyLarge)
                androidx.compose.foundation.Image(share.offer.qr.asImageBitmap(), contentDescription = "Code for the log",
                    modifier = Modifier.size(220.dp))
                Text("Or type: ${share.offer.url}", color = TvColors.Muted, style = MaterialTheme.typography.bodyMedium)
                Text("Your phone must be on the same Wi-Fi. The link works for 10 minutes.",
                    color = TvColors.Muted, style = MaterialTheme.typography.bodySmall)
            }
        }
        TvMenuRow("Done", onDone, Modifier.focusRequester(done))
    }
}

/** A setting's card at its shortest: a name and one line of note. */
private val SETTING_CARD = 68.dp
