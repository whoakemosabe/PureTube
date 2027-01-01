package com.hhst.youtubelite.tv.browse

import androidx.compose.foundation.border

import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hhst.youtubelite.search.domain.SearchFilters
import com.hhst.youtubelite.search.domain.SearchResultType
import com.hhst.youtubelite.search.domain.SearchSort
import com.hhst.youtubelite.search.domain.SearchUploadDate
import com.hhst.youtubelite.subscriptions.data.SubscriptionsFilter
import com.hhst.youtubelite.tv.FrostButton
import com.hhst.youtubelite.tv.FrostPill
import com.hhst.youtubelite.tv.TvColors
import com.hhst.youtubelite.tv.TvMenuRow
import com.hhst.youtubelite.tv.TvSidePanel
import com.hhst.youtubelite.tv.TvSwitch
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.hhst.youtubelite.tv.requestFocusSoon
import com.hhst.youtubelite.ui.design.AppIcon
import kotlinx.coroutines.delay

/**
 * Holding OK on a tile opens its menu; screens deep in the tree reach it through this. The
 * tile hands over its own focus handle, so focus goes back to it when the menu closes. Null
 * where tiles have no menu (the player's recommended row): there a hold is a plain press.
 */
internal val LocalTileMenu = staticCompositionLocalOf<((TvCard, FocusRequester) -> Unit)?> { null }

/**
 * Where a section's content takes focus when it is entered from the sidebar: its grid's first
 * tile, wherever the sidebar row happened to sit. The grid on screen keeps it up to date.
 */
internal class TvEntry {
    /** A section was picked or a page opened: its screen takes focus as soon as it can. */
    var pending by androidx.compose.runtime.mutableStateOf(false)
    /** The screen shows tiles, and puts focus on them itself. */
    var tiles by androidx.compose.runtime.mutableStateOf(false)
    /** The tiles are still being read: entering waits for them instead of landing on a filter. */
    var loading by androidx.compose.runtime.mutableStateOf(false)
}

internal val LocalTvEntry = staticCompositionLocalOf<TvEntry?> { null }

/** Each screen's scroll spot and focused tile, kept for the activity's life. */
internal val LocalTvPlaces = staticCompositionLocalOf<MutableMap<String, TvPlace>> { mutableMapOf() }

/** What a tile's menu offers, in YouTube's order. */
internal enum class TileAction(val label: String, val icon: AppIcon) {
    Channel("Open channel", AppIcon.ChannelGrid),
    Play("Play", AppIcon.Play),
    StartOver("Play from the start", AppIcon.Refresh),
    PlayNext("Play next", AppIcon.QueueAdd),
    NotInterested("Not interested", AppIcon.Block),
    BlockChannel("Don't recommend channel", AppIcon.Block),
    Dislike("Dislike", AppIcon.Dislike),
    WatchLater("Save to Watch later", AppIcon.Clock),
    Subscribe("Subscribe", AppIcon.Bell),
    Download("Download", AppIcon.Download),
}

/** The actions that make sense for [card]: videos get all of them, a playlist only opens. */
internal fun tileActions(card: TvCard, signedIn: Boolean): List<TileAction> = buildList {
    // Open channel leads a video's menu (Matt, 2026-12-08). Tiles that don't name their
    // channel look it up when it's picked.
    if (card.videoId != null) add(TileAction.Channel)
    add(TileAction.Play)
    if (card.videoId == null) return@buildList
    // Part-watched: Play carries on, this starts again.
    if ((card.progress ?: 0f) > 0f && !card.live) add(TileAction.StartOver)
    add(TileAction.PlayNext)
    // Only Home's own tiles carry what YouTube needs for this.
    // A Short is hidden on this TV too, so it needs neither an account nor YouTube's answer.
    if (card.short || (signedIn && card.key.startsWith("v-"))) add(TileAction.NotInterested)
    if (card.short && !card.ownerId.isNullOrBlank()) add(TileAction.BlockChannel)
    if (signedIn) add(TileAction.Dislike)
    if (signedIn) add(TileAction.WatchLater)
    val hasChannel = !card.ownerId.isNullOrBlank()
    if (signedIn && hasChannel) add(TileAction.Subscribe)
    if (!card.live) add(TileAction.Download)
}

/** The long-press menu over a tile: the hold menu, as on the phone (blurred screen, playing picture, action tiles). */
@Composable
internal fun TileMenu(
    card: TvCard,
    actions: List<TileAction>,
    subscribed: Boolean?,
    onPick: (TileAction) -> Unit,
    onClose: () -> Unit,
) {
    // Waits for YouTube's answer on Subscribe rather than guess which way it goes.
    val tiles = actions.map { action ->
        if (action == TileAction.Subscribe) TvHoldAction(
            when (subscribed) { true -> "Unsubscribe"; else -> "Subscribe" }, AppIcon.Bell,
            enabled = subscribed != null, detail = if (subscribed == null) "Checking…" else null,
        ) else TvHoldAction(action.label, action.icon)
    }
    TvHoldMenu(
        title = card.title,
        meta = listOfNotNull(card.author?.takeIf(String::isNotBlank), card.subtitle.takeIf(String::isNotBlank)).distinct().joinToString(" · "),
        artwork = card.artwork,
        videoId = card.videoId?.takeUnless { card.live },
        actions = tiles,
        onPick = { onPick(actions[it]) },
        onClose = onClose,
        focusKey = card.key,
    )
}

/** One account of the TV's Google sign-in, as the switcher lists it. */
internal data class TvAccount(val id: String, val name: String, val detail: String?, val photo: String?)

/**
 * The accounts the TV can switch between: the channels and brand accounts of its Google
 * sign-in, which one is in use, or none ("On this device": browse without an account while
 * the sign-in stays saved).
 */
internal data class TvAccounts(val list: List<TvAccount> = emptyList(), val selectedId: String? = null, val onThisDevice: Boolean = false)

/** What the account switcher was asked to do. */
internal sealed interface TvAccountPick {
    data class Use(val id: String) : TvAccountPick
    data object OnThisDevice : TvAccountPick
    data object AnotherGoogleAccount : TvAccountPick
    data object SignOut : TvAccountPick
}

/** The rows of the switcher, in order: every account, then the ways out of them. */
internal fun accountMenuRows(accounts: TvAccounts): List<TvAccountPick> =
    accounts.list.map { TvAccountPick.Use(it.id) } +
        listOf(TvAccountPick.OnThisDevice, TvAccountPick.AnotherGoogleAccount, TvAccountPick.SignOut)

/** Which row the switcher marks as in use: the device when browsing without an account. */
internal fun TvAccounts.inUse(pick: TvAccountPick): Boolean = when (pick) {
    is TvAccountPick.Use -> !onThisDevice && pick.id == selectedId
    TvAccountPick.OnThisDevice -> onThisDevice
    else -> false
}

/**
 * The profile picture's menu, as on YouTube TV: switch to another account of the sign-in,
 * browse without one, sign in with another Google account, or sign out. Focus starts on the
 * account in use.
 */
@Composable
internal fun AccountMenu(accounts: TvAccounts, onPick: (TvAccountPick) -> Unit, onClose: () -> Unit) {
    val rows = accountMenuRows(accounts)
    val current = rows.indexOfFirst { accounts.inUse(it) }.coerceAtLeast(0)
    SideMenu("Switch account", eyebrow = null, onClose = onClose, focusKey = "accounts") { first ->
        rows.forEachIndexed { index, pick ->
            val modifier = (if (index == current) Modifier.focusRequester(first) else Modifier).menuRow(index, rows.size)
            val inUse = accounts.inUse(pick)
            when (pick) {
                is TvAccountPick.Use -> {
                    val account = accounts.list.first { it.id == pick.id }
                    TvMenuRow(account.name, { if (!inUse) onPick(pick) else onClose() }, modifier,
                        summary = account.detail, value = if (inUse) "In use" else null,
                        leading = {
                            Box(Modifier.size(32.dp).clip(CircleShape).background(TvColors.Frost), contentAlignment = Alignment.Center) {
                                if (!account.photo.isNullOrBlank()) com.hhst.youtubelite.ui.design.Artwork(account.photo, Modifier.fillMaxSize())
                                else AppIcon(AppIcon.You, Modifier.size(20.dp), color = TvColors.Text)
                            }
                        })
                }
                TvAccountPick.OnThisDevice -> TvMenuRow("On this device", { if (!inUse) onPick(pick) else onClose() }, modifier,
                    icon = AppIcon.Device, summary = "Browse without an account; your sign-in stays saved",
                    value = if (inUse) "In use" else null)
                TvAccountPick.AnotherGoogleAccount -> TvMenuRow("Use another Google account", { onPick(pick) }, modifier,
                    icon = AppIcon.Add, summary = "Replaces the sign-in on this TV", opens = true)
                TvAccountPick.SignOut -> TvMenuRow("Sign out on this TV", { onPick(pick) }, modifier, icon = AppIcon.Back)
            }
        }
    }
}

/** What holding OK on a sidebar section offers. */
internal enum class SectionAction { Refresh, HideShorts, HideWatched, BetterTitles, SignIn, Search, Settings }

internal fun sectionActions(section: TvSection, signedIn: Boolean): List<SectionAction> = buildList {
    add(SectionAction.Refresh)
    // The feed switches matter where there's a feed of videos.
    if (section != TvSection.Shorts && section != TvSection.Playlists && section != TvSection.Channels && section != TvSection.Library) {
        add(SectionAction.HideShorts)
        add(SectionAction.HideWatched)
    }
    add(SectionAction.BetterTitles)
    if (!signedIn) add(SectionAction.SignIn)
    add(SectionAction.Search)
    add(SectionAction.Settings)
}

internal val SectionAction.key: String? get() = when (this) {
    SectionAction.HideShorts -> com.hhst.youtubelite.extension.PreferenceKeys.ENABLE_HIDE_SHORTS
    SectionAction.HideWatched -> com.hhst.youtubelite.extension.PreferenceKeys.ENABLE_HIDE_WATCHED
    SectionAction.BetterTitles -> com.hhst.youtubelite.extension.PreferenceKeys.DEARROW_TITLES
    else -> null
}

/**
 * The menu for a held sidebar section, opened in the sidebar right under that section:
 * refresh it, the feed switches, and quick ways out. Left, Right or Back closes it.
 */
@Composable
internal fun SectionMenu(
    section: TvSection,
    signedIn: Boolean,
    values: Map<String, Boolean>,
    onPick: (SectionAction) -> Unit,
    /** Back, Left or Right: focus goes back to the section. */
    onClose: () -> Unit,
    /** Focus moved off the menu (Up or Down past its ends) and already rests elsewhere. */
    onLeave: () -> Unit = onClose,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(section) { requestFocusSoon(first) }
    BackHandler(onBack = onClose)
    var hadFocus by remember(section) { androidx.compose.runtime.mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 6.dp)
            .background(SECTION_MENU_BACKGROUND, com.hhst.youtubelite.tv.TvSharp.Slab)
            .border(com.hhst.youtubelite.tv.TvSharp.EdgeStroke, com.hhst.youtubelite.tv.TvSharp.Slab)
            .padding(4.dp)
            .onFocusChanged {
                // Up past its first row or down past its last closes it, as leaving a dropdown does.
                if (it.hasFocus) hadFocus = true else if (hadFocus) onLeave()
            }
            .okPress(section)
            .onPreviewKeyEvent { event ->
                val sideways = event.key == Key.DirectionLeft || event.key == Key.DirectionRight
                if (sideways && event.type == KeyEventType.KeyDown) onClose()
                sideways
            }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("Options", style = MaterialTheme.typography.labelMedium, color = TvColors.Muted,
            modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 2.dp))
        sectionActions(section, signedIn).forEachIndexed { index, action ->
            val modifier = if (index == 0) Modifier.focusRequester(first) else Modifier
            val key = action.key
            when (action) {
                SectionAction.Refresh -> TvMenuRow("Refresh", { onPick(action) }, modifier, compact = true, icon = AppIcon.Refresh)
                SectionAction.SignIn -> TvMenuRow("Sign in", { onPick(action) }, modifier, compact = true, icon = AppIcon.You, opens = true)
                SectionAction.Search -> TvMenuRow("Search", { onPick(action) }, modifier, compact = true, icon = AppIcon.Search, opens = true)
                SectionAction.Settings -> TvMenuRow("All settings", { onPick(action) }, modifier, compact = true, icon = AppIcon.Settings, opens = true)
                else -> {
                    val on = key != null && values[key] == true
                    val (label, icon) = when (action) {
                        SectionAction.HideShorts -> "Hide Shorts" to AppIcon.Shorts
                        SectionAction.HideWatched -> "Hide watched" to AppIcon.Check
                        else -> "Better titles" to AppIcon.Sparkle
                    }
                    TvMenuRow(label, { onPick(action) }, modifier, compact = true, icon = icon) { TvSwitch(on) }
                }
            }
        }
    }
}

private val SECTION_MENU_BACKGROUND = Color(0xFF262626)

/** A small menu of [options] under a title, from the right. */
@Composable
internal fun ActionMenu(title: String, options: List<String>, onPick: (String) -> Unit, onClose: () -> Unit) {
    SideMenu(title, null, onClose = onClose, focusKey = title) { first ->
        options.forEachIndexed { index, option ->
            TvMenuRow(option, { onPick(option) },
                (if (index == 0) Modifier.focusRequester(first) else Modifier).menuRow(index, options.size))
        }
    }
}

/** A menu in the same right-hand panel the player uses, with focus on its first row. */
@Composable
private fun SideMenu(
    title: String,
    eyebrow: String?,
    onClose: () -> Unit,
    focusKey: Any,
    rows: @Composable (FocusRequester) -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(focusKey) { requestFocusSoon(first) }
    BackHandler(onBack = onClose)
    TvSidePanel(title, eyebrow = eyebrow) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).focusGroup().okPress(focusKey),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) { rows(first) }
    }
}

/**
 * A side menu row: the D-pad stays inside the menu. Left and right go nowhere, and up from the
 * first row or down from the last doesn't wander off to the tiles behind. Back closes the menu.
 */
internal fun Modifier.menuRow(index: Int, count: Int): Modifier = focusProperties {
    left = FocusRequester.Cancel
    right = FocusRequester.Cancel
    if (index == 0) up = FocusRequester.Cancel
    if (index == count - 1) down = FocusRequester.Cancel
}

/** What to do with one OK key event. */
internal enum class OkStep { Pass, Hold, Swallow }

/**
 * Follows the remote's OK key on one thing (a tile, a sidebar row, a menu), so a press and a
 * hold never get mixed up. TV buttons click when OK is let go, whoever saw it go down, and a
 * held OK keeps sending repeats, so three rules apply:
 * - only a press that started here counts: repeats and the release of an OK that went down
 *   somewhere else (the hold that opened this menu) are swallowed;
 * - with [holds], the first repeat is the hold, and it fires once;
 * - the release after a hold is swallowed, so a hold never also clicks.
 */
internal class OkPress {
    private var started = false
    private var held = false

    /** OK went down; [repeat] is 0 for the press itself and counts up while it is held. */
    fun down(repeat: Int, holds: Boolean): OkStep = when {
        repeat == 0 -> {
            started = true
            held = false
            OkStep.Pass
        }
        !started -> OkStep.Swallow
        !holds -> OkStep.Pass
        held -> OkStep.Swallow
        else -> {
            held = true
            OkStep.Hold
        }
    }

    /** OK was let go: a click only when the press started here and didn't become a hold. */
    fun up(): OkStep = (if (started && !held) OkStep.Pass else OkStep.Swallow).also { reset() }

    /** Focus left: whatever was pressed here is over. */
    fun reset() {
        started = false
        held = false
    }
}

/**
 * Applies [OkPress] to what follows: [onHold] runs when OK is held (null: holding is just a
 * press), and nothing here is clicked by an OK that was pressed elsewhere.
 */
@Composable
internal fun Modifier.okPress(key: Any? = null, onHold: (() -> Unit)? = null): Modifier {
    val press = remember(key) { OkPress() }
    return onFocusChanged { if (!it.hasFocus) press.reset() }.onPreviewKeyEvent { event ->
        if (!isOk(event.key)) return@onPreviewKeyEvent false
        when (event.type) {
            KeyEventType.KeyDown -> when (press.down(event.nativeKeyEvent.repeatCount, holds = onHold != null)) {
                OkStep.Pass -> false
                OkStep.Hold -> {
                    onHold?.invoke()
                    true
                }
                OkStep.Swallow -> true
            }
            KeyEventType.KeyUp -> press.up() == OkStep.Swallow
            else -> false
        }
    }
}

/**
 * Page up and down, and Channel up and down on remotes that have them, jump a screen's worth
 * of rows, as in other TV apps.
 */
@Composable
internal fun Modifier.pageKeys(rows: Int = PAGE_ROWS): Modifier {
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    return onPreviewKeyEvent { event ->
        val direction = when (event.key) {
            Key.PageDown, Key.ChannelDown -> androidx.compose.ui.focus.FocusDirection.Down
            Key.PageUp, Key.ChannelUp -> androidx.compose.ui.focus.FocusDirection.Up
            else -> return@onPreviewKeyEvent false
        }
        if (event.type == KeyEventType.KeyDown) repeat(rows) { focusManager.moveFocus(direction) }
        true
    }
}

private const val PAGE_ROWS = 2

private fun isOk(key: Key) = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter

/** A short line at the top of the screen that clears itself. */
@Composable
internal fun BrowseNotice(text: String?, onDone: () -> Unit, modifier: Modifier = Modifier) {
    if (text == null) return
    LaunchedEffect(text) {
        delay(NOTICE_MS)
        onDone()
    }
    Text(text, color = TvColors.Text, style = MaterialTheme.typography.titleMedium,
        modifier = modifier.padding(top = 24.dp).background(Color.Black.copy(alpha = 0.85f), com.hhst.youtubelite.tv.TvSharp.Slab)
            .border(com.hhst.youtubelite.tv.TvSharp.EdgeStroke, com.hhst.youtubelite.tv.TvSharp.Slab)
            .padding(horizontal = 24.dp, vertical = 10.dp))
}

/** A row of pills where one is picked, like YouTube's chips. */
@Composable
internal fun <T> ChipRow(options: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        options.forEach { option -> FrostPill(label(option), { onPick(option) }, selected = option == selected) }
    }
}

/** The filters Subscriptions offers on the TV (posts have no TV screen). */
internal val TV_SUBSCRIPTION_FILTERS = SubscriptionsFilter.entries.filter { it != SubscriptionsFilter.Posts }

internal fun SubscriptionsFilter.label(): String = when (this) {
    SubscriptionsFilter.All -> "All"
    SubscriptionsFilter.Today -> "Today"
    SubscriptionsFilter.ContinueWatching -> "Continue watching"
    SubscriptionsFilter.Unwatched -> "Unwatched"
    SubscriptionsFilter.Live -> "Live"
    SubscriptionsFilter.Posts -> "Posts"
}

/** Search's types as tabs, then upload date and order as pills that step to the next choice when pressed. */
@Composable
internal fun SearchFilterPills(
    filters: SearchFilters,
    onChange: (SearchFilters) -> Unit,
    modifier: Modifier = Modifier,
    /** Takes focus when a search starts: the picked type, which is always on screen. */
    first: FocusRequester? = null,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        // What to look for, side by side: one press on Shorts shows only Shorts.
        SearchResultType.entries.forEach { type ->
            val target = if (type == filters.type && first != null) Modifier.focusRequester(first) else Modifier
            FrostPill(type.label, { onChange(filters.copy(type = type)) }, target, selected = type == filters.type)
        }
        androidx.compose.foundation.layout.Spacer(Modifier.width(10.dp))
        FrostPill("Uploaded: ${filters.uploaded.label}", { onChange(filters.copy(uploaded = filters.uploaded.next())) },
            selected = filters.uploaded != SearchUploadDate.Anytime)
        FrostPill("Sort: ${filters.sort.label}", { onChange(filters.copy(sort = filters.sort.next())) },
            selected = filters.sort != SearchSort.Relevance)
    }
}

private inline fun <reified E : Enum<E>> E.next(): E {
    val all = enumValues<E>()
    return all[(ordinal + 1) % all.size]
}

/** The remote's mic: Google TV's voice search, its words go into the field and search. */
@Composable
internal fun VoiceButton(size: Dp = 52.dp, onHeard: (String) -> Unit) {
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.takeIf(String::isNotBlank)?.let(onHeard)
    }
    FrostButton(AppIcon.Voice, "Voice search", {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Search YouTube")
        runCatching { launcher.launch(intent) }
    }, size = size)
}

private const val NOTICE_MS = 3_000L
