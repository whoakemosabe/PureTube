package com.hhst.youtubelite.tv

import android.content.Intent
import com.hhst.youtubelite.player.FrameRateMatch
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.hhst.youtubelite.App
import com.hhst.youtubelite.data.media.ContentRepositories
import com.hhst.youtubelite.data.media.MediaSession
import com.hhst.youtubelite.data.media.PreferencesAuthStore
import com.hhst.youtubelite.account.data.MediaSignInService
import okhttp3.OkHttpClient
import com.hhst.youtubelite.player.datasource.HdrScreen
import com.hhst.youtubelite.player.datasource.StreamSelection
import com.hhst.youtubelite.player.engine.PlaybackApi
import com.hhst.youtubelite.tv.browse.RepositoryTvBrowseSource
import com.hhst.youtubelite.tv.browse.TvBrowseModels
import com.hhst.youtubelite.tvlink.AndroidTvLinkStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.android.getKoin
import com.hhst.youtubelite.data.media.PlaybackWatchReporting
import org.koin.android.ext.android.inject
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.hhst.youtubelite.downloader.ui.DownloadUi
import com.hhst.youtubelite.extension.ExtensionManager
import com.hhst.youtubelite.home.domain.FeedVisibility
import com.hhst.youtubelite.tv.browse.ExtensionTvSettings
import com.hhst.youtubelite.tv.browse.LIST_KEYS
import com.hhst.youtubelite.update.UpdateWatch
import com.hhst.youtubelite.update.Updater
import com.hhst.youtubelite.watch.chat.ChatWebSessionStore
import com.hhst.youtubelite.watch.chat.LiveChatViewModel
import com.hhst.youtubelite.watch.chat.MediaLiveChatGateway
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.delay
import com.hhst.youtubelite.core.JsonCache

/**
 * Puretube on a TV: the Google TV launcher opens this instead of the phone Home. It browses
 * and plays on its own, and plays what a paired phone sends. It listens
 * only while it is on screen; Android TV won't let an app jump to the front by itself.
 */
class TvActivity : ComponentActivity() {
    private val engine: PlaybackApi by inject()
    private lateinit var receiver: TvReceiver
    private lateinit var browse: TvBrowseModels
    private lateinit var player: TvPlayerSession
    private val account = MutableStateFlow<String?>(null)
    private val accountPhoto = MutableStateFlow<String?>(null)
    private val accounts = MutableStateFlow(com.hhst.youtubelite.tv.browse.TvAccounts())
    private val prefs: ExtensionManager by inject()
    private lateinit var settings: ExtensionTvSettings
    private val shortsExtras by lazy {
        TvShortsExtras(getKoin().getOrNull<com.hhst.youtubelite.shorts.domain.ShortsLimit>(),
            getKoin().getOrNull<com.hhst.youtubelite.shorts.data.ShortsMediaPreloader>())
    }
    private val captions: TvCaptionStyleStore by lazy { CachedCaptionStyle(get<JsonCache>()) }
    private val chat: LiveChatViewModel by lazy {
        ViewModelProvider(this, object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = LiveChatViewModel(
                MediaLiveChatGateway(get<ContentRepositories>().client, ChatWebSessionStore(PreferencesAuthStore(this@TvActivity))),
                signedIn = MediaSession.signedIn(),
            ) as T
        })[LiveChatViewModel::class.java]
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        (application as App).startMediaRuntime()
        com.hhst.youtubelite.player.datasource.CodecCapabilities.preferHardware = true
        StreamSelection.preferHdr = HdrScreen.of(this)
        receiver = TvReceiver(this, engine, AndroidTvLinkStore(this, "tv"))
        player = TvPlayerSession(lifecycleScope, engine, RepositoryTvVideoOps(get<ContentRepositories>()) {
            val prefs = get<ExtensionManager>()
            prefs.isEnabled(com.hhst.youtubelite.extension.PreferenceKeys.ENABLE_SHOW_LIKES) to
                prefs.isEnabled(com.hhst.youtubelite.extension.PreferenceKeys.ENABLE_DISPLAY_DISLIKES)
        }, getKoin().getOrNull<PlaybackWatchReporting>())
        browse = TvBrowseModels(lifecycleScope, RepositoryTvBrowseSource(get<ContentRepositories>()) { FeedVisibility.fromPreferences(prefs) })
        settings = ExtensionTvSettings(prefs)
        // A release that comes out while the TV app is open shows within a couple of minutes.
        lifecycleScope.launch {
            repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
                UpdateWatch.watchWhileShown(this@TvActivity)
            }
        }
        lifecycleScope.launch {
            // Hide Shorts and Hide watched change what the lists hold: read them again.
            settings.values.map { values -> LIST_KEYS.associateWith { values[it] } }.distinctUntilChanged().drop(1)
                .collect { browse.reloadLists() }
        }
        lifecycleScope.launch {
            receiver.snapshot.collect { snapshot ->
                when (val rate = FrameRateMatch.wanted(
                    prefs.isEnabled(com.hhst.youtubelite.extension.PreferenceKeys.MATCH_FRAME_RATE),
                    snapshot.videoId != null, snapshot.prepared, snapshot.videoFormat?.fps ?: 0)) {
                    FrameRateMatch.Wanted.Keep -> Unit
                    FrameRateMatch.Wanted.Normal -> FrameRateMatch.apply(this@TvActivity, null)
                    is FrameRateMatch.Wanted.Rate -> FrameRateMatch.apply(this@TvActivity, rate.fps)
                }
            }
        }
        lifecycleScope.launch {
            // The screen stays on while a video plays, and with the screensaver on, until it
            // has run its course; then the TV's own screensaver and sleep take over again.
            kotlinx.coroutines.flow.combine(
                receiver.snapshot.map { it.isPlaying }.distinctUntilChanged(),
                settings.values.map { it[com.hhst.youtubelite.extension.PreferenceKeys.TV_SCREENSAVER] != false }.distinctUntilChanged(),
                TvIdle.lastInput,
            ) { playing, screensaver, last -> Triple(playing, screensaver, last) }
                .collectLatest { (playing, screensaver, last) ->
                    val now = android.os.SystemClock.elapsedRealtime()
                    if (keepScreenOn(playing, screensaver, last, now)) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        if (playing) return@collectLatest
                        delay(last + SCREENSAVER_IDLE_MS + SCREENSAVER_MAX_MS - now)
                    }
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
        }
        lifecycleScope.launch {
            // Watching is using the TV: when a video stops, the screensaver waits its full time.
            receiver.snapshot.map { it.isPlaying }.distinctUntilChanged().drop(1).collect { playing ->
                if (playing) TvIdle.watching() else TvIdle.active()
            }
        }
        lifecycleScope.launch {
            // Back goes to the back callbacks, never to dispatchKeyEvent, so the screensaver
            // takes Back with a callback of its own, added last so it comes before every screen's.
            TvIdle.showing.collect { showing ->
                screensaverBack.remove()
                if (showing) onBackPressedDispatcher.addCallback(this@TvActivity, screensaverBack)
            }
        }
        lifecycleScope.launch {
            MediaSession.changes.collect { identity ->
                browse.identityChanged(identity.generation)
                chat.updateSession(identity.signedIn, identity.generation)
                account.value = if (identity.signedIn) MediaSession.selectedAccount()?.let { it.name ?: it.email } ?: "your account" else null
                accountPhoto.value = if (identity.signedIn) MediaSession.selectedAccount()?.photo else null
                accounts.value = tvAccounts()
            }
        }
        TvHomeRows.videoOf(intent)?.let { receiver.playLocal(it, "", null) }
        ChannelWatchStats.init(this)
        setContent {
            val signedInAs by account.collectAsStateWithLifecycle()
            val photo by accountPhoto.collectAsStateWithLifecycle()
            val accountList by accounts.collectAsStateWithLifecycle()
            TvTheme {
              val clockDimmed = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
              val clockNote = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
              androidx.compose.runtime.CompositionLocalProvider(LocalClockDimmed provides clockDimmed, LocalClockNote provides clockNote) {
               androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) {
                TvApp(receiver = receiver, engine = engine, browse = browse, player = player, account = signedInAs, accountPhoto = photo,
                    settings = settings, version = Updater.installedVersion(this@TvActivity), chat = chat, captions = captions,
                    accounts = accountList, onAccount = ::pickAccount,
                    onSignOut = MediaSession::signOut,
                    openSignIn = { TvSignInSession(MediaSignInService(get<OkHttpClient>(), PreferencesAuthStore(this@TvActivity))) },
                    onOpenDownloads = { DownloadUi.openManager(this@TvActivity) },
                    onDownload = { id, title, author, artwork -> DownloadUi.showSingleConfirm(this@TvActivity, id, title, author, artwork) },
                    onExit = ::finish,
                    shorts = shortsExtras)
                TvClock(clockDimmed.value, note = clockNote.value, modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.TopEnd)
                    .padding(top = 24.dp, end = 40.dp))
               }
              }
            }
        }
    }

    /** The sign-in's accounts for the switcher; none when nobody signed in on this TV. */
    private fun tvAccounts(): com.hhst.youtubelite.tv.browse.TvAccounts {
        val list = MediaSession.accounts().filterNot { it.disabled }.map {
            com.hhst.youtubelite.tv.browse.TvAccount(it.id, it.name?.takeIf(String::isNotBlank) ?: it.email.orEmpty(),
                it.email?.takeIf { email -> email.isNotBlank() && email != it.name }, it.photo)
        }
        // A sign-in that was revoked or signed out leaves no account to switch to.
        if (MediaSession.signInClient() == null && !MediaSession.signedIn()) return com.hhst.youtubelite.tv.browse.TvAccounts()
        return com.hhst.youtubelite.tv.browse.TvAccounts(list, MediaSession.selectedAccount()?.id, MediaSession.anonymousMode())
    }

    private fun pickAccount(pick: com.hhst.youtubelite.tv.browse.TvAccountPick) {
        when (pick) {
            is com.hhst.youtubelite.tv.browse.TvAccountPick.Use -> MediaSession.selectAccount(pick.id)
            com.hhst.youtubelite.tv.browse.TvAccountPick.OnThisDevice -> MediaSession.setAnonymousMode(true)
            com.hhst.youtubelite.tv.browse.TvAccountPick.SignOut -> MediaSession.signOut()
            // The browse screen opens the sign-in itself.
            com.hhst.youtubelite.tv.browse.TvAccountPick.AnotherGoogleAccount -> Unit
        }
    }

    private val screensaverBack = object : androidx.activity.OnBackPressedCallback(true) {
        override fun handleOnBackPressed() = TvIdle.wokenByBack()
    }

    /** Every key goes past the screensaver first: a key that wakes it, or moves through its pictures, does nothing else. */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        if (TvIdle.onKey(event.keyCode, event.action, event.repeatCount)) return true
        return super.dispatchKeyEvent(event)
    }

    override fun onStart() {
        super.onStart()
        // The TV's picture settings can change while Puretube is in the background.
        StreamSelection.preferHdr = HdrScreen.of(this)
        TvIdle.touch()
        receiver.start()
        player.start()
        // The TV has no Home screen of the phone's, so it asks about updates here.
        UpdateWatch.onHomeShown(this)
        if (stoppedAt != 0L) browse.cameBack(android.os.SystemClock.elapsedRealtime() - stoppedAt)
        stoppedAt = 0L
        refreshHomeRows()
    }

    /** When the TV last left Puretube (standby, another app); elapsedRealtime counts standby too. */
    private var stoppedAt = 0L

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        TvHomeRows.videoOf(intent)?.let { receiver.playLocal(it, "", null) }
    }

    private var homeRowsAt = 0L

    /**
     * Puts fresh Home picks and half-watched videos on the Google TV home screen. It reuses
     * the lists the TV's own Home reads (no second fetch) and runs at most every half hour.
     */
    private fun refreshHomeRows() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (homeRowsAt != 0L && now - homeRowsAt < HOME_ROWS_EVERY_MS) return
        homeRowsAt = now
        lifecycleScope.launch {
            val home = settled(browse.list(com.hhst.youtubelite.tv.browse.TvSection.Home))
            val watching = if (browse.signedIn) settled(browse.list(com.hhst.youtubelite.tv.browse.TvSection.History))
                .filter(TvHomeRows::inProgress) else emptyList()
            if (home.isNotEmpty() || watching.isNotEmpty()) TvHomeRows.publish(this@TvActivity, home, watching)
        }
    }

    /** The list's first page once it is in, or nothing if it fails or takes too long. */
    private suspend fun settled(model: com.hhst.youtubelite.tv.browse.TvListModel): List<com.hhst.youtubelite.tv.browse.TvCard> {
        model.loadFirst()
        return kotlinx.coroutines.withTimeoutOrNull(HOME_ROWS_WAIT_MS) {
            model.state.first { !it.loading && (it.cards.isNotEmpty() || it.failed || it.done) }
        }?.cards.orEmpty()
    }

    override fun onDestroy() {
        settings.close()
        super.onDestroy()
    }

    override fun onStop() {
        // Leaving the app on a TV means someone else wants the screen: pause, and stop listening.
        engine.pause()
        stoppedAt = android.os.SystemClock.elapsedRealtime()
        FrameRateMatch.apply(this, null)
        receiver.stop()
        player.stop()
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        // In the background, give the thumbnails back, so Android keeps the app around and
        // the next open is warm instead of a cold start.
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) com.hhst.youtubelite.core.YoutubeThumbnail.clearMemory()
    }
}

private const val HOME_ROWS_EVERY_MS = 30 * 60_000L
private const val HOME_ROWS_WAIT_MS = 20_000L
