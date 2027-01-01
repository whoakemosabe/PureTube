package com.hhst.youtubelite.tv

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.ScreenshotHost
import com.hhst.youtubelite.data.media.SearchRowSet
import com.hhst.youtubelite.search.domain.SearchFilters
import com.hhst.youtubelite.tv.browse.TvAccounts
import com.hhst.youtubelite.tv.browse.TvBrowse
import com.hhst.youtubelite.tv.browse.TvBrowseModels
import com.hhst.youtubelite.tv.browse.TvBrowseSource
import com.hhst.youtubelite.tv.browse.TvCard
import com.hhst.youtubelite.tv.browse.TvChannelHeader
import com.hhst.youtubelite.tv.browse.TvChannelReads
import com.hhst.youtubelite.tv.browse.TvChannelTab
import com.hhst.youtubelite.tv.browse.TvPage
import com.hhst.youtubelite.tv.browse.TvSection
import com.hhst.youtubelite.tv.browse.TvSettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

// The TV's browse screens at the Onn 4K's 960 x 540 dp, with sample tiles and no network.

private val Pictures = listOf("bunny", "dream", "sintel")

private val Videos = listOf(
    "The Reason I'll NEVER Go Caving Again..." to "More Magnus · 28K views · 4h ago",
    "Bodycam Released in Councilman's Racism Incident, full uncut footage and what happened after" to "Police Insider · 11mo ago",
    "The YouTuber with a Disturbing Secret" to "Nick Crowley · 56K views · 2h ago",
    "The Campaign for North Africa: 1,500 hour board game" to "Valefisk · 1.1M views · 3w ago",
    "Building a cabin in 30 days" to "Outdoor Boys · 4.2M views · 1mo ago",
    "Why trains in Japan are never late" to "Wendover · 902K views · 5d ago",
    "I tried every fast food burger" to "Mythical Kitchen · 2.3M views · 2w ago",
    "Lofi beats to study to" to "Lofi Girl · 12K watching",
)

private fun video(i: Int, group: String? = null, prefix: String = "v") = TvCard(
    key = "$prefix$i", title = Videos[i % Videos.size].first, subtitle = Videos[i % Videos.size].second,
    artwork = Pictures[i % Pictures.size], videoId = "$prefix$i", author = Videos[i % Videos.size].second.substringBefore(" ·"),
    duration = listOf("17:27", "12:28", "25:50", "1:02:11", "9:41", "14:03")[i % 6],
    progress = if (i % 4 == 1) 0.4f else null, live = i % Videos.size == 7, membersOnly = i == 1, group = group,
)

private val ChannelNames = listOf("More Magnus", "Police Insider", "Nick Crowley", "Valefisk", "Outdoor Boys", "Wendover",
    "Mythical Kitchen", "Lofi Girl", "Kurzgesagt", "Veritasium")

private fun channel(i: Int) = TvCard(key = "c$i", title = ChannelNames[i % ChannelNames.size], subtitle = "1.2M subscribers",
    artwork = Pictures[i % Pictures.size], channelId = "UC$i", fresh = i % 3 == 0)

private class SampleSource(private val homeFirst: Int = 0) : TvBrowseSource {
    override val signedIn = true
    private fun page(prefix: String, count: Int = 12, group: String? = null) = TvPage((0 until count).map { video(it, group, prefix) })
    override suspend fun home(cursor: String?) =
        TvPage((0 until 12).map { video((it + homeFirst) % 12, "Recommended", "h") })
    override suspend fun subscriptions(cursor: String?) = page("s")
    override suspend fun searchRows(query: String) = SearchRowSet(listOf("caving", "board games"), listOf("cave diving", "cave rescue", "caving accidents"))
    override suspend fun shorts(cursor: String?) = TvPage((0 until 12).map { video(it, prefix = "sh").copy(short = true) })
    override suspend fun explore(category: String, cursor: String?) = page("e$category")
    override suspend fun channels(cursor: String?) = TvPage((0 until 10).map(::channel))
    override suspend fun channel(id: String): TvChannelReads = object : TvChannelReads {
        override val header = TvChannelHeader(id, "More Magnus", "@moremagnus", "dream", "", "412K subscribers", "380 videos", subscribed = true)
        override suspend fun tab(tab: TvChannelTab, cursor: String?) = page("ct")
    }
    override suspend fun subscribe(channelId: String, subscribed: Boolean) {}
    override suspend fun search(query: String, cursor: String?) = page("q")
    override suspend fun search(query: String, filters: SearchFilters, cursor: String?) = page("q")
    override suspend fun history(cursor: String?) = page("hi")
    override suspend fun playlists(cursor: String?) = page("pl")
    override suspend fun playlist(id: String, cursor: String?) = page("p")
    override suspend fun related(videoId: String) = page("r")
}

private class SampleSettings : TvSettingsStore {
    override val values: StateFlow<Map<String, Boolean>> = MutableStateFlow(emptyMap())
    override fun set(key: String, enabled: Boolean) {}
}

@Composable
private fun Browse(focus: String? = null, homeFirst: Int = 0, settingsGroup: Int = 0, setup: TvBrowseModels.() -> Unit = {}) = ScreenshotHost {
    // Layoutlib never starts the lifecycle, so lists read before the first frame, not after it.
    val browse = remember {
        TvBrowseModels(CoroutineScope(Dispatchers.Unconfined), SampleSource(homeFirst)).apply {
            TvSection.entries.forEach { list(it).loadFirst() }
            setup()
            searchResults.loadFirst()
            opened.value.forEach { top ->
                if (top is com.hhst.youtubelite.tv.browse.TvOpen.Channel) {
                    top.model.load()
                    TvChannelTab.entries.forEach { top.model.list(it).loadFirst() }
                }
            }
        }
    }
    TvTheme { androidx.compose.runtime.CompositionLocalProvider(LocalShownFocus provides focus,
        com.hhst.youtubelite.tv.browse.LocalSettingsGroup provides settingsGroup) {
        TvBrowse(
            browse = browse, link = TvLinkUiState(tvName = "Living room TV", code = "482913", listening = true, address = "192.168.1.40"),
            account = "Matt", accountPhoto = "sintel", settings = remember { SampleSettings() }, version = "1.1.53",
            accounts = TvAccounts(), onAccount = {}, onPlay = { _, _ -> }, onPlayNext = {}, onForgetPhones = {},
            onSignOut = {}, onSignIn = {}, onOpenDownloads = {}, onDownload = { _, _, _, _ -> }, onExit = {},
        )
    } }
}

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvHomeScreenshot() = Browse(focus = "h0")

/** A two-line title: the channel line sits right under it, as under a one-line title. */
@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvHomeLongTitleScreenshot() = Browse(focus = "h1", homeFirst = 1)

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvSearchKeyboardScreenshot() = Browse { select(TvSection.Search) }

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvSearchResultsScreenshot() = Browse(focus = "q2") { select(TvSection.Search); search("caving") }

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvSubscriptionsScreenshot() = Browse(focus = "s1") { select(TvSection.Subscriptions) }

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvLibraryScreenshot() = Browse { select(TvSection.Library) }

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvShortsScreenshot() = Browse { select(TvSection.Shorts) }

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvSettingsScreenshot() = Browse { select(TvSection.Settings) }

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvSettingsPlaybackScreenshot() = Browse(settingsGroup = 2) { select(TvSection.Settings) }

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvSettingsShortsScreenshot() = Browse(settingsGroup = 3) { select(TvSection.Settings) }

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvSearchShortsScreenshot() = Browse(focus = "q2") {
    select(TvSection.Search)
    filterSearch(SearchFilters(type = com.hhst.youtubelite.search.domain.SearchResultType.Shorts))
    search("caving")
}

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvSettingsSponsorBlockScreenshot() = Browse(settingsGroup = 5) { select(TvSection.Settings) }

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvChannelScreenshot() = Browse { open(channel(0)) }

@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvPhoneScreenshot() = Browse { select(TvSection.Phone) }

/** The pieces every screen shares: chips, buttons, switches in menu rows, a hold menu, keys. */
@PreviewTest
@Preview(name = "TV", widthDp = 960, heightDp = 540)
@Composable
fun TvPartsScreenshot() = ScreenshotHost {
    TvTheme {
        androidx.compose.foundation.layout.Row(
            androidx.compose.ui.Modifier.fillMaxSize().background(TvColors.Background).padding(40.dp),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(32.dp),
        ) {
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.width(300.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                com.hhst.youtubelite.tv.browse.ChipRow(listOf("All", "Today", "Live"), "Today", { it }, {})
                androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                    FrostPill("Subscribe", {})
                    FrostButton(com.hhst.youtubelite.ui.design.AppIcon.Voice, "Voice search", {}, size = 56.dp, focusLabel = false)
                }
                com.hhst.youtubelite.tv.browse.SectionMenu(TvSection.Home, signedIn = true,
                    values = mapOf(com.hhst.youtubelite.extension.PreferenceKeys.ENABLE_HIDE_SHORTS to true), onPick = {}, onClose = {})
            }
            androidx.compose.foundation.layout.Column(androidx.compose.ui.Modifier.width(520.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)) {
                val card = androidx.compose.ui.Modifier.height(84.dp)
                    .background(TvSharp.SlabFill, TvMenu.RowShape).border(TvSharp.EdgeStroke, TvMenu.RowShape)
                TvMenuRow("Hide Shorts", {}, card, summary = "Leave Shorts out of Home and Subscriptions", fill = true) { TvSwitch(true) }
                TvMenuRow("Hide watched", {}, card, summary = "Videos you finished drop out of your feeds", fill = true) { TvSwitch(false) }
                TvMenuRow("Quality", {}, card, summary = "Auto, up to 4K", opens = true, fill = true)
                com.hhst.youtubelite.tv.browse.SearchKeyboard(onKey = {}, first = remember { androidx.compose.ui.focus.FocusRequester() })
            }
        }
    }
}
