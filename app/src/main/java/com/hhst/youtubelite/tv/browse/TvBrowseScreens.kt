package com.hhst.youtubelite.tv.browse

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Border
import androidx.tv.material3.DrawerValue
import androidx.tv.material3.ModalNavigationDrawer
import androidx.tv.material3.rememberDrawerState
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.graphics.SolidColor
import androidx.tv.material3.Button
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.compose.foundation.shape.CircleShape
import com.hhst.youtubelite.dearrow.rememberDeArrowArtwork
import com.hhst.youtubelite.preview.PreviewLayer
import com.hhst.youtubelite.dearrow.rememberDeArrowTitle
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.launch
import com.hhst.youtubelite.tv.FrostPill
import com.hhst.youtubelite.tv.pickedMark
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import com.hhst.youtubelite.tv.TvColors
import com.hhst.youtubelite.tv.TvLinkUiState
import com.hhst.youtubelite.tv.requestFocusSoon
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.ui.design.Artwork

private val TvSection.icon: AppIcon get() = when (this) {
    TvSection.Search -> AppIcon.Search
    TvSection.Home -> AppIcon.Home
    TvSection.Shorts -> AppIcon.Shorts
    TvSection.Subscriptions -> AppIcon.Subscriptions
    TvSection.Channels -> AppIcon.ChannelGrid
    TvSection.Library -> AppIcon.Bookmark
    TvSection.History -> AppIcon.Clock
    TvSection.Playlists -> AppIcon.Playlist
    TvSection.WatchLater -> AppIcon.Bookmark
    TvSection.Music -> AppIcon.Mix
    TvSection.Gaming -> AppIcon.Sparkle
    TvSection.News -> AppIcon.Globe
    TvSection.Sports -> AppIcon.Trending
    TvSection.Downloads -> AppIcon.Download
    TvSection.Phone -> AppIcon.Device
    TvSection.Settings -> AppIcon.Settings
}

/**
 * The TV's browse screens: a sidebar on the left in SmartTube's order, the section's tiles on
 * the right. Going all the way left opens the sidebar over the blurred, dimmed section.
 */
@Composable
internal fun TvBrowse(
    browse: TvBrowseModels,
    link: TvLinkUiState,
    account: String?,
    accountPhoto: String?,
    settings: TvSettingsStore,
    version: String,
    /** The sign-in's accounts, for the profile picture's switcher. */
    accounts: TvAccounts,
    onAccount: (TvAccountPick) -> Unit,
    onPlay: (TvCard, List<TvCard>) -> Unit,
    onPlayNext: (TvCard) -> Unit,
    onForgetPhones: () -> Unit,
    onSignOut: () -> Unit,
    onSignIn: () -> Unit,
    onOpenDownloads: () -> Unit,
    onDownload: (videoId: String, title: String, author: String?, artwork: String?) -> Unit,
    onExit: () -> Unit,
) {
    val identity by browse.identity.collectAsStateWithLifecycle()
    val section by browse.section.collectAsStateWithLifecycle()
    val opened by browse.opened.collectAsStateWithLifecycle()
    // The sidebar is Android TV's navigation drawer: it opens while it holds focus and closes
    // when focus leaves. A pick closes it at once, even before the new section can take focus.
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val sidebarOpen = drawer.currentValue == DrawerValue.Open
    var sidebarFocused by remember { mutableStateOf(false) }
    // Focus is about to land in the sidebar only because nothing else can take it: keep it closed.
    var closeOnArrival by remember { mutableStateOf(false) }
    // The section now on screen, so focus moves only once the new tiles exist.
    var shown by remember { mutableStateOf<TvSection?>(null) }
    var typeSearch by remember { mutableStateOf(false) }
    val sidebarFocus = remember { FocusRequester() }
    val contentFocus = remember { FocusRequester() }
    val values by settings.values.collectAsStateWithLifecycle()
    val hidden = if (values[com.hhst.youtubelite.extension.PreferenceKeys.ENABLE_HIDE_SHORTS] == true) setOf(TvSection.Shorts) else emptySet()
    val notice by browse.notice.collectAsStateWithLifecycle()
    var menuCard by remember { mutableStateOf<TvCard?>(null) }
    /** The tile whose menu is open: it takes focus back when the menu closes. */
    var menuReturn by remember { mutableStateOf<FocusRequester?>(null) }
    val entry = remember { TvEntry() }
    // Read here, so picking a filter swaps the list under it straight away.
    val subscriptionsFilter by browse.subscriptionsFilter.collectAsStateWithLifecycle()
    // Library's tab stays where you left it while you visit other sections.
    var libraryTab by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(TvSection.History) }
    var sectionMenu by remember { mutableStateOf<TvSection?>(null) }
    var accountMenu by remember { mutableStateOf(false) }
    val profileFocus = remember { FocusRequester() }
    var lastHeld by remember { mutableStateOf<TvSection?>(null) }
    val heldFocus = remember { FocusRequester() }
    // Back at the top asks once more before leaving, as on YouTube TV.
    var exitArmedAt by remember { mutableStateOf(0L) }
    var exitHint by remember { mutableStateOf<String?>(null) }

    // Start in the section's tiles, like YouTube TV, once they are on screen. Coming back from
    // a video, the screen puts focus back on the tile you played instead (its saved place).
    LaunchedEffect(identity) {
        val place = when (val top = opened.lastOrNull()) {
            is TvOpen.Playlist -> "p-${top.id}"
            is TvOpen.Channel -> channelPlace(top.model.channelId, top.model.state.value.tab)
            null -> when (section) {
                TvSection.Home -> HOME_PLACE
                TvSection.Search -> searchPlace(browse.query.value, browse.searchFilters.value)
                TvSection.Shorts -> TvBrowseModels.shortsPlace(browse.shortsFeed.value)
                else -> section.name
            }
        }
        if (browse.places[place]?.focusedKey == null) requestFocusSoon(contentFocus)
    }
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    // Focus has nowhere to be (what held it left the screen): the screen takes it back the same
    // way as after a pick, on its first tile; with nothing to focus there, the closed sidebar does.
    val rest: () -> Unit = { entry.pending = true }
    // Opening a page (a playlist, a channel) or going back from one: its screen takes focus as
    // soon as it can, the same way a section does after a pick.
    val open: (TvCard) -> Unit = { card -> entry.pending = true; browse.open(card) }
    // A section, page or filter that can't focus anything of its own (no tiles) is stepped into
    // by the frame once it is on screen and done loading.
    LaunchedEffect(entry.pending, shown, entry.loading, entry.tiles) {
        if (!entry.pending || shown != section) return@LaunchedEffect
        // One frame for the screen's own first focus (a grid's first tile) to go first.
        withFrameNanos { }
        if (!entry.pending || entry.loading || entry.tiles) return@LaunchedEffect
        if (runCatching { contentFocus.requestFocus() }.getOrDefault(false)) {
            entry.pending = false
        } else if (!sidebarFocused) {
            // Nothing in the content can take focus (an empty list): rest in the closed sidebar.
            entry.pending = false
            closeOnArrival = true
            runCatching { sidebarFocus.requestFocus() }
        }
    }
    val closeTileMenu: () -> Unit = {
        val tile = menuReturn
        menuCard = null
        menuReturn = null
        // Focus goes back to the tile before the menu leaves the screen, so it never drops to
        // nothing; a tile that is gone by now leaves it to rest().
        if (tile == null || !runCatching { tile.requestFocus() }.getOrDefault(false)) rest()
    }
    // The section menu closes with focus already back on its section, for the same reason.
    val leaveSectionMenu: () -> Unit = {
        runCatching { heldFocus.requestFocus() }
        sectionMenu = null
    }
    BackHandler {
        when {
            opened.isNotEmpty() -> { entry.pending = true; browse.closeTop() }
            !sidebarOpen -> runCatching { sidebarFocus.requestFocus() }
            android.os.SystemClock.elapsedRealtime() - exitArmedAt < EXIT_WINDOW_MS -> onExit()
            else -> {
                exitArmedAt = android.os.SystemClock.elapsedRealtime()
                exitHint = "Press Back again to exit"
            }
        }
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalTileMenu provides { card, tile -> menuCard = card; menuReturn = tile },
        LocalTvPlaces provides browse.places,
        LocalTvEntry provides entry,
    ) {
    // Focus parked in the sidebar for want of anywhere else keeps it closed.
    LaunchedEffect(sidebarOpen) {
        if (sidebarOpen && closeOnArrival) drawer.setValue(DrawerValue.Closed)
        closeOnArrival = false
    }
    // Close the sidebar at once and go into the picked section as soon as it can take focus.
    val pick: (TvSection) -> Unit = { target ->
        entry.pending = true
        drawer.setValue(DrawerValue.Closed)
        browse.select(target)
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(TvColors.Background)
            // When the focused thing leaves the screen (a menu closes, a list reloads), nothing
            // holds focus, and the next key would let Android pick the item nearest the top left
            // corner: the sidebar, which sprang open by itself. Entering the screen from nothing
            // goes into the content instead, or the closed sidebar when the content has nothing.
            .focusProperties {
                onEnter = {
                    // Only a key pressed with nothing focused; a screen asking for focus goes through.
                    if (requestedFocusDirection != FocusDirection.Enter) {
                        cancelFocusChange()
                        rest()
                    }
                }
            }
            .focusGroup(),
    ) {
    ModalNavigationDrawer(
        drawerState = drawer,
        scrimBrush = SolidColor(Color.Black.copy(alpha = 0.6f)),
        drawerContent = { value ->
            Sidebar(
                selected = section,
                hidden = hidden,
                open = value == DrawerValue.Open,
                focus = sidebarFocus,
                account = account,
                accountPhoto = accountPhoto,
                // With no saved sign-in the picture signs in; with one, it opens the account switcher.
                onProfile = { if (accounts.list.isEmpty()) onSignIn() else accountMenu = true },
                profileFocus = profileFocus,
                // Moving through the sidebar only highlights; pressing picks the section and goes into it.
                onSelect = pick,
                onHold = { sectionMenu = it; lastHeld = it },
                lastHeld = lastHeld,
                held = sectionMenu,
                heldMenu = { held ->
                SectionMenu(held, browse.signedIn, values, onPick = { action ->
                    when (action) {
                        SectionAction.Refresh -> {
                            leaveSectionMenu()
                            browse.refresh(held)
                            pick(held)
                            exitHint = "Refreshing ${held.label}…"
                        }
                        SectionAction.SignIn -> { leaveSectionMenu(); onSignIn() }
                        SectionAction.Search -> { leaveSectionMenu(); pick(TvSection.Search) }
                        SectionAction.Settings -> { leaveSectionMenu(); pick(TvSection.Settings) }
                        // Switches stay open, so several can be flipped; the feed reads again on its own.
                        else -> action.key?.let { key -> settings.set(key, values[key] != true) }
                    }
                }, onClose = leaveSectionMenu, onLeave = { sectionMenu = null })
                },
                heldFocus = heldFocus,
                modifier = Modifier
                    .onFocusChanged { sidebarFocused = it.hasFocus }
                    // Still in the closed sidebar after a pick (the section had nothing to focus
                    // yet): up or down opens it again and stops waiting for the section.
                    .onPreviewKeyEvent { event ->
                        if (sidebarOpen || !sidebarFocused || event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionUp, Key.DirectionDown -> {
                                entry.pending = false
                                drawer.setValue(DrawerValue.Open)
                                true
                            }
                            else -> false
                        }
                    },
            )
        },
    ) {
            // No real blur behind the open sidebar: it is too heavy for a TV's chip; the dimming does the job.
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(start = SIDEBAR_COLLAPSED)
                    .onFocusChanged { if (it.hasFocus) entry.pending = false }
                    .focusRequester(contentFocus)
                    // Coming back into the content lands on the item focused there last.
                    .focusRestorer()
                    .focusGroup(),
            ) {
              key(identity) {
                androidx.compose.runtime.SideEffect { shown = section }
                when (val top = opened.lastOrNull()) {
                    is TvOpen.Playlist -> key(top) {
                        CardGrid(top.title, top.list, onPlay = onPlay, onOpen = open, placeKey = "p-${top.id}", enters = true)
                    }
                    is TvOpen.Channel -> key(top) { ChannelScreen(top.model, onPlay = onPlay, onOpen = open) }
                    null -> when (section) {
                        TvSection.Search -> SearchSection(browse, onPlay, open, typeNow = typeSearch, onTyping = { typeSearch = false })
                        TvSection.Home -> HomeSection(browse, onPlay, open, hideShorts = TvSection.Shorts in hidden,
                            dataSaver = values[com.hhst.youtubelite.extension.PreferenceKeys.DATA_SAVER] == true, onSearch = {
                            typeSearch = true
                            browse.select(TvSection.Search)
                        })
                        TvSection.Downloads -> DownloadsSection(onOpenDownloads)
                        TvSection.Library -> Column(Modifier.fillMaxSize()) {
                            SectionTitle(section.label)
                            ChipRow(LIBRARY_TABS, libraryTab, { it.label }, { libraryTab = it },
                                Modifier.padding(start = 40.dp, bottom = 4.dp).focusRestorer())
                            val tab = libraryTab
                            when {
                                tab == TvSection.Downloads -> DownloadsSection(onOpenDownloads)
                                !browse.signedIn -> NeedsAccount(tab, onSignIn)
                                else -> key(tab) {
                                    CardGrid(null, browse.list(tab), onPlay = onPlay, onOpen = open, placeKey = tab.name)
                                }
                            }
                        }
                        TvSection.Phone -> PhoneSection(link)
                        TvSection.Settings -> SettingsSection(link, account, settings, version, onForgetPhones, onSignOut, onSignIn)
                        else -> {
                            val list = browse.list(section)
                            if (section.needsAccount && !browse.signedIn) {
                                NeedsAccount(section, onSignIn)
                            } else if (section == TvSection.Subscriptions || section == TvSection.Channels) {
                                SubscriptionsSection(browse, list, subscriptionsFilter, onPlay, open)
                            } else if (section == TvSection.Shorts) {
                                ShortsSection(browse, onPlay, open)
                            } else {
                                key(list) {
                                    CardGrid(section.label, list, onPlay = onPlay, onOpen = open,
                                        placeKey = section.name, enters = true)
                                }
                            }
                        }
                    }
                }
              }
            }
    }
        BrowseNotice(notice ?: exitHint, onDone = { browse.clearNotice(); exitHint = null }, Modifier.align(Alignment.TopCenter))
        if (accountMenu) {
            val closeAccounts: () -> Unit = {
                // Back on the picture before the menu leaves, so focus never drops to nothing.
                runCatching { profileFocus.requestFocus() }
                accountMenu = false
            }
            AccountMenu(accounts, onPick = { choice ->
                accountMenu = false
                when (choice) {
                    TvAccountPick.AnotherGoogleAccount -> onSignIn()
                    else -> {
                        // The lists start over for the new account: the screen takes focus
                        // again once they're in, as after picking a section.
                        drawer.setValue(DrawerValue.Closed)
                        entry.pending = true
                        onAccount(choice)
                    }
                }
            }, onClose = closeAccounts)
        }
        menuCard?.let { card ->
            LaunchedEffect(card.key) { browse.lookUpSubscription(card) }
            val subscribed by browse.menuSubscribed.collectAsStateWithLifecycle()
            TileMenu(card, tileActions(card, browse.signedIn), subscribed, onPick = { action ->
                closeTileMenu()
                when (action) {
                    TileAction.Play -> if (card.videoId != null) onPlay(card, emptyList()) else browse.open(card)
                    TileAction.StartOver -> onPlay(card.copy(progress = null), emptyList())
                    TileAction.Subscribe -> browse.toggleSubscription(card)
                    TileAction.Dislike -> browse.dislike(card)
                    TileAction.Download -> card.videoId?.let { onDownload(it, card.title, card.author, card.artwork) }
                    TileAction.PlayNext -> { onPlayNext(card); exitHint = "Plays next" }
                    TileAction.WatchLater -> browse.saveToWatchLater(card)
                    TileAction.Channel -> browse.openChannelOf(card)
                    TileAction.BlockChannel -> scope.launch {
                        repeat(2) { withFrameNanos { } }
                        browse.hideShort(card, card.ownerId, wholeChannel = true)
                        // Its neighbours may be from the same channel, so focus starts over.
                        rest()
                    }
                    TileAction.NotInterested -> scope.launch {
                        // The tile is about to leave Home: once the menu is off the screen, step
                        // to the tile's neighbour, so focus doesn't leave with it.
                        repeat(2) { withFrameNanos { } }
                        if (!focusManager.moveFocus(FocusDirection.Right)) focusManager.moveFocus(FocusDirection.Left)
                        if (card.short) browse.hideShort(card, card.ownerId, wholeChannel = false) else browse.notInterested(card)
                    }
                }
            }, onClose = closeTileMenu)
        }
    }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Sidebar(
    selected: TvSection,
    hidden: Set<TvSection>,
    open: Boolean,
    focus: FocusRequester,
    account: String?,
    accountPhoto: String?,
    onProfile: () -> Unit,
    profileFocus: FocusRequester,
    onSelect: (TvSection) -> Unit,
    onHold: (TvSection) -> Unit,
    /** The section whose hold menu is open; it opens right under that section. */
    held: TvSection? = null,
    heldMenu: @Composable (TvSection) -> Unit = {},
    /** The section held last, which takes focus back when its menu closes. */
    lastHeld: TvSection? = null,
    heldFocus: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    // The drawer animates its own width between closed and open.
    val width = if (open) SIDEBAR_OPEN else SIDEBAR_COLLAPSED
    val accent = com.hhst.youtubelite.ui.design.DesignTokens.Accent
    val row: @Composable (TvSection) -> Unit = { section ->
        val isSelected = section == selected
        Surface(
            onClick = { onSelect(section) },
            modifier = Modifier
                .fillMaxWidth()
                .height(SIDEBAR_ROW)
                .then(if (isSelected) Modifier.focusRequester(focus) else Modifier)
                .then(if (section == lastHeld && heldFocus != null) Modifier.focusRequester(heldFocus) else Modifier)
                // Holding OK on a section opens its menu under it; a section with nothing
                // to refresh has no menu, and a hold there is a plain press.
                .okPress(section, onHold = if (section in REFRESHABLE) ({ onHold(section) }) else null)
                // The section on screen: a bar of the accent on its edge, open or closed.
                .pickedMark(isSelected, accent),
            shape = ClickableSurfaceDefaults.shape(com.hhst.youtubelite.tv.TvSharp.Control),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = if (isSelected && open) com.hhst.youtubelite.tv.TvSharp.Picked else Color.Transparent,
                contentColor = TvColors.Text,
                focusedContainerColor = TvColors.Focused,
                focusedContentColor = TvColors.OnFocused,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        ) {
            Row(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                com.hhst.youtubelite.ui.design.TabMoveIcon(
                    section.icon,
                    isSelected,
                    color = if (isSelected && !open) accent else androidx.tv.material3.LocalContentColor.current,
                    modifier = Modifier.size(24.dp),
                )
                if (open) {
                    Spacer(Modifier.width(16.dp))
                    Text(section.label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                }
            }
        }
        if (section == held) heldMenu(section)
    }
    Column(
        modifier = modifier
            .width(width)
            .fillMaxHeight()
            // Solid when open, so nothing behind it (the Home hero, the search bar) shows through.
            .then(if (open) Modifier.background(SIDEBAR_BACKGROUND).drawWithContent {
                drawContent()
                // A hairline down its open edge, like every other slab.
                drawRect(com.hhst.youtubelite.tv.TvSharp.Edge, androidx.compose.ui.geometry.Offset(size.width - 1.dp.toPx(), 0f),
                    androidx.compose.ui.geometry.Size(1.dp.toPx(), size.height))
            } else Modifier)
            // Coming in from anywhere lands on the section on screen, not on the hold menu
            // inside or whatever row is nearest.
            .focusProperties { onEnter = { focus.requestFocus() } }
            .focusGroup()
            .padding(vertical = 10.dp, horizontal = 12.dp),
    ) {
        // Three groups, as on YouTube TV: you, Search and the main feeds; your own lists; the
        // topics. They scroll if a small screen can't hold them; Settings stays at the bottom.
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.height(SIDEBAR_ROW + 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ProfileButton(account, accountPhoto, onProfile, Modifier.focusRequester(profileFocus))
                if (open && account != null) {
                    Text(account, style = MaterialTheme.typography.titleMedium, color = TvColors.Text, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 12.dp))
                }
            }
            SIDEBAR_GROUPS.forEachIndexed { index, group ->
                if (index > 0) {
                    Box(Modifier.padding(vertical = 6.dp).fillMaxWidth().height(1.dp).background(com.hhst.youtubelite.tv.TvSharp.Edge))
                }
                group.filter { it !in hidden }.forEach { section -> row(section) }
            }
        }
        row(TvSection.Settings)
    }
}

/** The top of the sidebar: your picture, or a silhouette when signed out. It opens the account switcher, or signs in. */
@Composable
private fun ProfileButton(account: String?, photo: String?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    RoundSidebarButton(onClick, modifier, size = SIDEBAR_ROW + 2.dp) {
        if (account != null && !photo.isNullOrBlank()) {
            Artwork(photo, Modifier.fillMaxSize().clip(CircleShape))
        } else {
            AppIcon(AppIcon.You, Modifier.size(24.dp), color = androidx.tv.material3.LocalContentColor.current)
        }
    }
}

/** A round button at the top of the sidebar, ringed in white when focused. */
@Composable
private fun RoundSidebarButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    size: androidx.compose.ui.unit.Dp = 48.dp,
    content: @Composable () -> Unit,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(size),
        shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (highlighted) TvColors.Red else TvColors.Frost,
            contentColor = TvColors.Text,
            focusedContainerColor = TvColors.Focused,
            focusedContentColor = TvColors.OnFocused,
        ),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(3.dp, TvColors.Focused), inset = 3.dp, shape = CircleShape),
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun CardGrid(
    title: String?,
    model: TvListModel,
    onPlay: (TvCard, List<TvCard>) -> Unit,
    onOpen: (TvCard) -> Unit,
    /** Shorts: six tall tiles a row instead of four wide ones. */
    tall: Boolean = false,
    /** Where this grid's scroll spot and focused tile are kept, to come back to after a video. */
    placeKey: String? = null,
    /** A screen's main grid: entering the screen from the sidebar lands on its first tile. */
    enters: Boolean = false,
    /** Tiles a row when the grid shares the screen (Subscriptions' channel list); null keeps the usual. */
    columnCount: Int? = null,
    startPadding: androidx.compose.ui.unit.Dp = 40.dp,
    /** What an empty list says. */
    empty: String = "Nothing here yet.",
) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.loadFirst() }
    val columns = columnCount ?: if (tall) TALL_COLUMNS else COLUMNS
    val places = LocalTvPlaces.current
    val saved = remember(placeKey) { placeKey?.let { places[it] } }
    val grid = rememberLazyGridState(saved?.index ?: 0, saved?.offset ?: 0)
    var focusedKey by remember { mutableStateOf(saved?.focusedKey) }
    androidx.compose.runtime.DisposableEffect(placeKey) {
        onDispose { placeKey?.let { places[it] = TvPlace(grid.firstVisibleItemIndex, grid.firstVisibleItemScrollOffset, focusedKey) } }
    }
    val restore = remember { FocusRequester() }
    val firstTile = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val entry = LocalTvEntry.current.takeIf { enters }
    val showsTiles = !state.loading && !state.failed && state.cards.isNotEmpty()
    SideEffect {
        entry?.loading = state.loading
        entry?.tiles = showsTiles
    }
    DisposableEffect(entry) {
        onDispose {
            entry?.loading = false
            entry?.tiles = false
        }
    }
    // Back on a grid you came back to: the tile you left from gets focus again. Once: a list
    // read again later (Refresh, Try again) doesn't pull focus back to it.
    var restored by remember { mutableStateOf(false) }
    LaunchedEffect(state.cards.isNotEmpty()) {
        val key = saved?.focusedKey ?: return@LaunchedEffect
        if (restored || state.cards.none { it.key == key }) return@LaunchedEffect
        restored = true
        withFrameNanos { }
        requestFocusSoon(restore)
    }
    // Picked in the sidebar, or just opened: focus goes in once the tiles are on screen, to the
    // tile you left from if there is one, else the first.
    LaunchedEffect(entry?.pending, showsTiles) {
        if (entry?.pending != true || !showsTiles) return@LaunchedEffect
        withFrameNanos { }
        val back = saved?.focusedKey?.let { key -> state.cards.any { it.key == key } } == true &&
            runCatching { restore.requestFocus() }.getOrDefault(false)
        if (back || runCatching { firstTile.requestFocus() }.getOrDefault(false)) {
            entry.pending = false
        } else {
            grid.scrollToItem(0)
            withFrameNanos { }
            if (runCatching { firstTile.requestFocus() }.getOrDefault(false)) entry.pending = false
        }
    }
    // Back deep in a grid goes to the top first, as on YouTube TV; Back at the top leaves.
    BackHandler(enabled = grid.firstVisibleItemIndex > 0) {
        scope.launch {
            grid.scrollToItem(0)
            requestFocusSoon(firstTile)
        }
    }
    Column(Modifier.fillMaxSize()) {
        if (title != null) SectionTitle(title)
        when {
            state.loading -> Message("Loading…")
            state.failed && state.needsAccount -> Message("Sign in from Settings to see this here.")
            state.failed -> RetryMessage("Couldn't load this.", model::reload)
            state.cards.isEmpty() -> Message(empty)
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = grid,
                contentPadding = PaddingValues(start = startPadding, end = 48.dp, top = 12.dp, bottom = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp),
                modifier = Modifier.fillMaxSize().focusRestorer().pageKeys(),
            ) {
                itemsIndexed(state.cards, key = { _, card -> card.key }) { index, card ->
                    val focused = {
                        focusedKey = card.key
                        if (index >= state.cards.size - PREFETCH_ROWS * columns) model.loadMore()
                    }
                    val click = { if (card.videoId != null) onPlay(card, state.cards) else onOpen(card) }
                    // The first tile always answers to "go to the top" and to entering the
                    // screen, even when it is also the tile to come back to.
                    var target: Modifier = Modifier
                    if (card.key == saved?.focusedKey) target = target.focusRequester(restore)
                    if (index == 0) target = target.focusRequester(firstTile)
                    if (card.channelId != null && card.videoId == null) ChannelTile(card, click, focused, target)
                    else VideoTile(card, onClick = click, onFocused = focused, modifier = target, tall = tall)
                }
                listFooter(state, model::loadMore)
            }
        }
    }
}

/** A screen's name, top left over its tiles. */
@Composable
internal fun SectionTitle(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.headlineSmall,
        fontWeight = FontWeight.Bold,
        color = TvColors.Text,
        modifier = Modifier.padding(start = 40.dp, top = 28.dp, bottom = 8.dp),
    )
}

/** The end of a paged grid: "Loading more…", or what failed with Try again. */
internal fun androidx.compose.foundation.lazy.grid.LazyGridScope.listFooter(state: TvListState, onRetry: () -> Unit) {
    if (!state.appending && !state.appendFailed) return
    item(key = "footer", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
        if (state.appendFailed) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Couldn't load more.", color = TvColors.Muted, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.width(14.dp))
                FrostPill("Try again", onRetry)
            }
        } else {
            Text("Loading more…", color = TvColors.Muted, style = MaterialTheme.typography.titleSmall)
        }
    }
}

/** A video or playlist tile: thumbnail, duration, watched bar, then title and channel. */
@Composable
internal fun VideoTile(card: TvCard, onClick: () -> Unit, onFocused: () -> Unit = {}, modifier: Modifier = Modifier, tall: Boolean = false) {
    val menu = LocalTileMenu.current
    val self = remember { FocusRequester() }
    // DeArrow's crowd-sourced title and thumbnail, when those settings are on.
    val title = rememberDeArrowTitle(card.videoId, card.title)
    val artwork = rememberDeArrowArtwork(card.videoId, card.artwork)
    val previews = com.hhst.youtubelite.preview.LocalPreviewSlots.current
    Column(modifier) {
        Surface(
            onClick = {
                previews?.focus(null)
                onClick()
            },
            modifier = Modifier.fillMaxWidth().aspectRatio(if (tall) 9f / 16f else 16f / 9f)
                // Still pictures only: the tile drawn as focused, ring and lift, by its key.
                .then(if (com.hhst.youtubelite.tv.LocalShownFocus.current == card.key) Modifier.shownFocus() else Modifier)
                .focusRequester(self)
                // Holding OK opens the tile's menu (Play next, Watch later, Open channel, Not
                // interested); the menu gets this tile's focus handle to give focus back.
                .okPress(card.key, onHold = menu?.let { open -> { open(card, self) } })
                // Play on the remote plays the highlighted video, as in other TV apps.
                .onPreviewKeyEvent { event ->
                    if (event.key != Key.MediaPlayPause && event.key != Key.MediaPlay) return@onPreviewKeyEvent false
                    if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) onClick()
                    true
                }
                .onFocusChanged {
                if (it.isFocused) {
                    onFocused()
                    com.hhst.youtubelite.tv.TvWarmup.rest(card.videoId)
                    previews?.focus(card.videoId)
                } else {
                    previews?.blur(card.videoId)
                }
            },
            shape = ClickableSurfaceDefaults.shape(com.hhst.youtubelite.tv.TvSharp.Tile),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF272727), focusedContainerColor = Color(0xFF272727)),
            border = ClickableSurfaceDefaults.border(
                // A clean white ring just outside the thumbnail, never over the picture.
                focusedBorder = Border(BorderStroke(3.dp, TvColors.Focused), inset = 3.dp, shape = com.hhst.youtubelite.tv.TvSharp.TileRing),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        ) {
            Box(Modifier.fillMaxSize()) {
                // A TV tile is about 500 px wide; a fixed size skips measuring each one first.
                Artwork(artwork, Modifier.fillMaxSize(), decodePx = TV_TILE_DECODE_PX)
                PreviewLayer(card.videoId, previews, showSound = false)
                val badge = if (card.live) "LIVE" else card.duration.takeIf(String::isNotBlank)
                    ?: if (card.playlistId != null && card.videoId == null) "Playlist" else null
                badge?.let {
                    Text(
                        it,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .background(if (card.live) TvColors.Red else Color.Black.copy(alpha = 0.8f), RoundedCornerShape(3.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
                // YouTube's "Members only" first, then SponsorBlock's whole-video label under it.
                val sponsor = com.hhst.youtubelite.player.sponsor.rememberSponsorLabel(card.videoId)
                if (card.membersOnly || sponsor != null) Column(Modifier.align(Alignment.TopStart)) {
                    if (card.membersOnly) com.hhst.youtubelite.ui.design.MembersBadge(tv = true)
                    sponsor?.let { com.hhst.youtubelite.player.sponsor.SponsorLabelBadge(it, tv = true) }
                }
                // How far you got on this device wins: YouTube reports it for only some videos.
                val local = com.hhst.youtubelite.ui.design.LocalWatchProgress.current
                (card.videoId?.let(local::get) ?: card.progress)?.takeIf { it > 0f }?.let { progress ->
                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(Color.White.copy(alpha = 0.35f))) {
                        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(TvColors.Red))
                    }
                }
            }
        }
        // Every tile is the same height whatever its text: an unseen two-line title and one line under
        // it hold the room, so a row never grows or shrinks as tiles scroll through it. The real text
        // sits on top, so a one-line title has its views line right under it and the spare room below.
        Box {
            Column(Modifier.alpha(0f).clearAndSetSemantics {}) {
                Text(" ", style = MaterialTheme.typography.titleSmall, minLines = 2, maxLines = 2, modifier = Modifier.padding(top = 10.dp))
                Text(" ", style = MaterialTheme.typography.bodySmall, minLines = 1, maxLines = 1, modifier = Modifier.padding(top = 2.dp))
            }
            Column {
                Text(title, color = TvColors.Text, style = MaterialTheme.typography.titleSmall, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 10.dp))
                Text(card.subtitle, color = TvColors.Muted, style = MaterialTheme.typography.bodySmall, minLines = 1, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/** The focused tile's white ring and lift, for still pictures, where nothing has real focus. */
private fun Modifier.shownFocus(): Modifier = graphicsLayer { scaleX = 1.05f; scaleY = 1.05f }.drawWithContent {
    drawContent()
    val gap = 4.5.dp.toPx()
    drawRoundRect(TvColors.Focused, androidx.compose.ui.geometry.Offset(-gap, -gap),
        androidx.compose.ui.geometry.Size(size.width + 2 * gap, size.height + 2 * gap),
        androidx.compose.ui.geometry.CornerRadius(11.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(3.dp.toPx()))
}

/** A channel: its round picture, with the name and subscriber count under it. */
@Composable
private fun ChannelTile(card: TvCard, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier = Modifier) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(0.62f).aspectRatio(1f).onFocusChanged { if (it.isFocused) onFocused() },
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color(0xFF272727), focusedContainerColor = Color(0xFF272727)),
            border = ClickableSurfaceDefaults.border(
                focusedBorder = Border(BorderStroke(3.dp, TvColors.Focused), inset = 3.dp, shape = CircleShape),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
        ) {
            Artwork(card.artwork, Modifier.fillMaxSize().clip(CircleShape))
        }
        // The name and the line under it always take the same room, with or without a
        // subscriber count, so every channel in a row is the same height. A small blue dot
        // before the name marks a channel with new videos, as on YouTube.
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (card.fresh) Box(Modifier.padding(end = 6.dp).size(8.dp).background(androidx.compose.ui.graphics.Color(0xFF3EA6FF), CircleShape))
            Text(card.title, color = TvColors.Text, style = MaterialTheme.typography.titleSmall, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        Text(card.subtitle.ifBlank { " " }, color = TvColors.Muted, style = MaterialTheme.typography.bodySmall, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}

/** The recommended row under the player, reached by pressing down. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun RelatedRow(model: TvListModel, onPlay: (TvCard, List<TvCard>) -> Unit, modifier: Modifier = Modifier) {
    val state by model.state.collectAsStateWithLifecycle()
    LaunchedEffect(model) { model.loadFirst() }
    if (state.cards.isEmpty()) return
    LazyRow(
        modifier = modifier.fillMaxWidth().focusRestorer(),
        contentPadding = PaddingValues(horizontal = 48.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        itemsIndexed(state.cards, key = { _, card -> card.key }) { _, card ->
            VideoTile(card, onClick = { onPlay(card, emptyList()) }, modifier = Modifier.width(300.dp))
        }
    }
}

/** Shorts picked for you, or only the ones from your subscriptions. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun ShortsSection(browse: TvBrowseModels, onPlay: (TvCard, List<TvCard>) -> Unit, onOpen: (TvCard) -> Unit) {
    val feed by browse.shortsFeed.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        SectionTitle(TvSection.Shorts.label)
        ChipRow(com.hhst.youtubelite.shorts.domain.ShortsFeed.entries, feed, { it.tvLabel() }, browse::pickShortsFeed,
            Modifier.padding(start = 40.dp, bottom = 4.dp).focusRestorer())
        key(feed, browse.shorts(feed)) {
            CardGrid(null, browse.shorts(feed), onPlay = onPlay, onOpen = onOpen, tall = true,
                placeKey = TvBrowseModels.shortsPlace(feed), enters = true,
                empty = "You're all caught up. New Shorts show up here as they come out.")
        }
    }
}

private fun com.hhst.youtubelite.shorts.domain.ShortsFeed.tvLabel(): String = when (this) {
    com.hhst.youtubelite.shorts.domain.ShortsFeed.ForYou -> "For you"
    com.hhst.youtubelite.shorts.domain.ShortsFeed.Subscriptions -> "Subscriptions"
}

@Composable
private fun SearchSection(browse: TvBrowseModels, onPlay: (TvCard, List<TvCard>) -> Unit, onOpen: (TvCard) -> Unit, typeNow: Boolean = false, onTyping: () -> Unit = {}) {
    val query by browse.query.collectAsStateWithLifecycle()
    var typed by remember { mutableStateOf(query) }
    val field = remember { FocusRequester() }
    val bar = remember { FocusRequester() }
    val filterPills = remember { FocusRequester() }
    val firstKey = remember { FocusRequester() }
    // The on-screen keyboard is up until a search runs; pressing the search bar brings it back.
    var keyboard by remember { mutableStateOf(query.isBlank()) }
    // From Home's search bar or the sidebar: straight onto the keyboard's first letter. Back
    // from a video to the results, focus goes to the tile played instead (the keyboard is down).
    LaunchedEffect(typeNow) {
        if (typeNow) keyboard = true
        if (keyboard) requestFocusSoon(firstKey)
        if (typeNow) onTyping()
    }
    val filters by browse.searchFilters.collectAsStateWithLifecycle()
    var rows by remember { mutableStateOf(com.hhst.youtubelite.data.media.SearchRowSet(emptyList(), emptyList())) }
    /** Bumped when a recent search is removed, so the list reads again. */
    var historyEdits by remember { mutableIntStateOf(0) }
    // Recent searches and YouTube's suggestions for what's typed, a moment after typing stops.
    LaunchedEffect(typed, historyEdits) {
        kotlinx.coroutines.delay(if (typed.isBlank()) 0L else SUGGEST_DELAY_MS)
        rows = runCatching { browse.searchRows(typed) }.getOrNull() ?: rows
    }
    val runSearch: (String) -> Unit = { text ->
        if (text.isNotBlank()) {
            typed = text
            keyboard = false
            // The key or suggestion just pressed is about to leave the screen: focus moves to
            // the filters, which are always there, one step above the results.
            runCatching { filterPills.requestFocus() }
            browse.search(text)
        }
    }
    val openKeyboard: () -> Unit = {
        keyboard = true
        runCatching { firstKey.requestFocus() }
    }
    Column(Modifier.fillMaxSize()) {
      Row(Modifier.padding(start = 40.dp, top = 28.dp, end = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(
            // The remote's keyboard first, as on YouTube TV; its keyboard key opens the TV's own.
            onClick = openKeyboard,
            modifier = Modifier.widthIn(max = 720.dp).weight(1f, fill = false).focusRequester(bar),
            shape = ClickableSurfaceDefaults.shape(com.hhst.youtubelite.tv.TvSharp.Control),
            colors = ClickableSurfaceDefaults.colors(containerColor = com.hhst.youtubelite.tv.TvSharp.SlabFill,
                focusedContainerColor = com.hhst.youtubelite.tv.TvSharp.SlabFill),
            border = ClickableSurfaceDefaults.border(border = Border(com.hhst.youtubelite.tv.TvSharp.EdgeStroke),
                focusedBorder = Border(BorderStroke(2.dp, TvColors.Focused), shape = com.hhst.youtubelite.tv.TvSharp.Control)),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.01f),
        ) {
            OutlinedTextField(
                value = typed,
                onValueChange = { typed = it },
                placeholder = { androidx.compose.material3.Text("Search YouTube", color = TvColors.Muted) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch(typed) }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TvColors.Text, unfocusedTextColor = TvColors.Text,
                    focusedBorderColor = Color.Transparent, unfocusedBorderColor = Color.Transparent,
                    cursorColor = com.hhst.youtubelite.ui.design.DesignTokens.Accent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(field)
                    .onPreviewKeyEvent { event ->
                        // Back leaves the field for the bar around it, instead of leaving the screen.
                        if (event.type == KeyEventType.KeyUp && (event.key == Key.Back || event.key == Key.Escape)) {
                            runCatching { bar.requestFocus() }
                            true
                        } else false
                    },
            )
        }
        Spacer(Modifier.width(12.dp))
        VoiceButton(size = com.hhst.youtubelite.tv.PILL_HEIGHT + 12.dp, onHeard = runSearch)
      }
        SearchFilterPills(filters, browse::filterSearch, Modifier.padding(start = 40.dp, top = 14.dp), first = filterPills)
        if (keyboard || typed.trim() != query) {
            Row(Modifier.fillMaxSize().padding(start = 40.dp, top = 18.dp, end = 48.dp)) {
                SearchKeyboard(onKey = { key ->
                    when (key) {
                        TvKey.Search -> runSearch(typed.trim())
                        TvKey.System -> runCatching { field.requestFocus() }
                        else -> typed = typeKey(typed, key)
                    }
                }, first = firstKey)
                Spacer(Modifier.width(32.dp))
                if (rows.history.isEmpty() && rows.suggestions.isEmpty()) {
                    Text(if (typed.isBlank()) "Type with the remote, press the mic, or use your phone's keyboard from the Google TV app."
                        else "No suggestions for \"${typed.trim()}\" yet. Press Search to look it up.",
                        style = MaterialTheme.typography.bodyLarge, color = TvColors.Muted, modifier = Modifier.padding(top = 8.dp))
                } else {
                    SearchSuggestionList(rows.history.take(MAX_SEARCH_ROWS), rows.suggestions.take((MAX_SEARCH_ROWS - rows.history.size).coerceAtLeast(3)),
                        onPick = runSearch,
                        onRemove = { entry ->
                            browse.removeSearch(entry)
                            historyEdits++
                        },
                        modifier = Modifier.weight(1f))
                }
            }
        } else if (query.isNotBlank()) {
            key(browse.searchResults) {
                CardGrid("Results for \"$query\"", browse.searchResults, onPlay = onPlay, onOpen = onOpen,
                    tall = filters.type == com.hhst.youtubelite.search.domain.SearchResultType.Shorts,
                    placeKey = searchPlace(query, filters))
            }
        }
    }
}

@Composable
private fun PhoneSection(link: TvLinkUiState) {
  Column(Modifier.fillMaxSize()) {
    SectionTitle("Phone")
    Column(Modifier.padding(start = 40.dp, top = 8.dp, end = 48.dp)) {
        link.connectedPhone?.let {
            Text("Connected to $it.", style = MaterialTheme.typography.titleLarge, color = TvColors.Text)
            Spacer(Modifier.height(20.dp))
        }
        // A focusable card, so the remote can step into this section and back out of it.
        Surface(
            onClick = {},
            modifier = Modifier.widthIn(max = 640.dp),
            shape = ClickableSurfaceDefaults.shape(com.hhst.youtubelite.tv.TvSharp.Slab),
            colors = ClickableSurfaceDefaults.colors(containerColor = com.hhst.youtubelite.tv.TvSharp.SlabFill,
                focusedContainerColor = com.hhst.youtubelite.tv.TvSharp.SlabFill,
                contentColor = TvColors.Text, focusedContentColor = TvColors.Text),
            border = ClickableSurfaceDefaults.border(
                border = Border(com.hhst.youtubelite.tv.TvSharp.EdgeStroke),
                focusedBorder = Border(BorderStroke(2.dp, TvColors.Focused), shape = com.hhst.youtubelite.tv.TvSharp.Slab),
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        ) {
        Column(Modifier.padding(horizontal = 32.dp, vertical = 24.dp)) {
            Text("Pair a phone", style = MaterialTheme.typography.titleLarge, color = TvColors.Text)
            Spacer(Modifier.height(8.dp))
            Text(
                "On your phone, open a video in Puretube and tap Cast. Pick ${link.tvName} with the red Puretube tag, " +
                    "not the plain one (that's the TV's Chromecast). Then type this code:",
                style = MaterialTheme.typography.bodyLarge,
                color = TvColors.Muted,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                if (link.listening) link.code.chunked(3).joinToString(" ") else "Starting…",
                fontSize = 56.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = TvColors.Text,
            )
            if (link.address.isNotBlank()) {
                Spacer(Modifier.height(16.dp))
                Text(
                    "Not in the list? Tap \"Puretube TV not listed?\" under the devices and type ${link.address}",
                    style = MaterialTheme.typography.bodyLarge,
                    color = TvColors.Muted,
                )
            }
        }
        }
    }
  }
}

/** Downloads keep to the phone's download manager, which works with the remote too. */
@Composable
private fun DownloadsSection(onOpen: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        SectionTitle("Downloads")
        Message("Save videos to this TV from the player's Settings, then watch them here.")
        Spacer(Modifier.height(16.dp))
        FrostPill("Open downloads", onOpen, modifier = Modifier.padding(start = 40.dp))
    }
}

@Composable
private fun NeedsAccount(section: TvSection, onSignIn: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        SectionTitle(section.label)
        Message("Sign in to see your ${section.label.lowercase()} here.")
        Spacer(Modifier.height(16.dp))
        FrostPill("Sign in", onSignIn, modifier = Modifier.padding(start = 40.dp))
    }
}

@Composable
internal fun Message(text: String) {
    Text(text, color = TvColors.Muted, style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(start = 40.dp, top = 24.dp, end = 48.dp).widthIn(max = 720.dp))
}

@Composable
internal fun RetryMessage(text: String, onRetry: () -> Unit) {
    Column(Modifier.padding(start = 40.dp, top = 24.dp)) {
        Text(text, color = TvColors.Muted, style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        FrostPill("Try again", onRetry)
    }
}

/** Where a search's results keep their place: one per search, so a new search starts at the top. */
internal fun searchPlace(query: String, filters: com.hhst.youtubelite.search.domain.SearchFilters): String =
    "q-$query|${filters.type}|${filters.uploaded}|${filters.sort}"

/** Where a channel page keeps its place: one per tab. */
internal fun channelPlace(channelId: String, tab: TvChannelTab): String = "c-$channelId|${tab.name}"

private const val EXIT_WINDOW_MS = 2_500L
/** Sections with a list to read again; the rest have nothing to refresh. */
private val REFRESHABLE by lazy { SIDEBAR_GROUPS.flatten().toSet() - setOf(TvSection.Search, TvSection.Phone) }
private const val SUGGEST_DELAY_MS = 300L
/** Rows beside the search keyboard: as many as fit next to it on a 540 dp screen. */
private const val MAX_SEARCH_ROWS = 7
/**
 * The sidebar's groups, top to bottom, with a line between them; Settings sits under them at the
 * bottom. Your channels are the left side of Subscriptions, and History, Playlists, Watch later
 * and Downloads are tabs of Library, as on YouTube TV, so none has an entry of its own.
 */
internal val SIDEBAR_GROUPS = listOf(
    listOf(TvSection.Search, TvSection.Home, TvSection.Shorts),
    listOf(TvSection.Subscriptions, TvSection.Library),
    listOf(TvSection.Music, TvSection.Gaming, TvSection.News, TvSection.Sports, TvSection.Phone),
)
private val SIDEBAR_ROW = 38.dp
private val SIDEBAR_COLLAPSED = 72.dp
private val SIDEBAR_OPEN = 300.dp
private val SIDEBAR_BACKGROUND = com.hhst.youtubelite.tv.TvSharp.SlabFill
private const val PREFETCH_ROWS = 2
private const val COLUMNS = 4
private const val TALL_COLUMNS = 6

private const val TV_TILE_DECODE_PX = 640
