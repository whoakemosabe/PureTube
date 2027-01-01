package com.hhst.youtubelite.tv

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.hhst.youtubelite.tv.browse.TvCard
import com.hhst.youtubelite.ui.design.Artwork
import com.hhst.youtubelite.ui.design.LocalMotionScale
import com.hhst.youtubelite.ui.design.motionDuration
import com.hhst.youtubelite.ui.warmThumb
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * When the remote was last touched, and whether the screensaver is up. The activity reports
 * every key here before anything else sees it; a key that wakes the screensaver does only
 * that (its press and its release are both used up), so it never also clicks what's behind.
 * Left and Right don't wake it: they move to the previous or next picture.
 */
internal object TvIdle {
    private val _lastInput = MutableStateFlow(SystemClock.elapsedRealtime())
    val lastInput: StateFlow<Long> = _lastInput.asStateFlow()
    private val _showing = MutableStateFlow(false)
    val showing: StateFlow<Boolean> = _showing.asStateFlow()
    /** The key that woke the screensaver; its release is used up too. */
    private var wakeKey: Int? = null
    private val _deck = MutableStateFlow(ScreensaverDeck())
    /** The screensaver's pictures and the one on screen. */
    val deck: StateFlow<ScreensaverDeck> = _deck.asStateFlow()
    /** The Left or Right being held; its repeats and its release never reach what's behind. */
    private var stepKey: Int? = null
    private var lastStep = 0L
    /** The sleep timer ended the watching: nobody is there, so a stopping video isn't use of the TV. */
    private var resting = false
    private val _picked = MutableStateFlow<TvCard?>(null)
    /** The video OK was pressed on, until the player takes it. */
    val picked: StateFlow<TvCard?> = _picked.asStateFlow()
    fun takePicked(): TvCard? = _picked.value.also { _picked.value = null }

    /** The screensaver came up with these pictures, or went away with none. */
    fun deal(cards: List<TvCard>) { _deck.value = ScreensaverDeck(cards) }
    /** The picture had its time on screen: on to the next. */
    fun nextPicture() = _deck.update { it.turned(1, byHand = false) }

    /** Coming back to the app counts as using it: the screensaver waits its full time again. */
    fun touch(now: Long = SystemClock.elapsedRealtime()) {
        resting = false
        _lastInput.value = now
        _showing.value = false
    }

    /**
     * Something that isn't a key counts as use too: a video that just stopped playing. The
     * wait starts again from here, so leaving a long video doesn't bring the screensaver up
     * at once.
     */
    fun active(now: Long = SystemClock.elapsedRealtime()) { if (!resting) _lastInput.value = now }

    /**
     * The sleep timer stopped the video. The app lets go of the screen at once, as if the TV had
     * been idle for the whole wait, so the TV goes to sleep on its own time. The next key, or the
     * next video that plays, ends this.
     */
    fun rest(now: Long = SystemClock.elapsedRealtime()) {
        resting = true
        _lastInput.value = now - SCREENSAVER_IDLE_MS - SCREENSAVER_MAX_MS
    }

    /** A video plays: whoever started it is watching, so the usual waits count again. */
    fun watching() { resting = false }

    /** Back woke it. Back never reaches [onKey] (Android hands it to the back callbacks), so the activity calls this. */
    fun wokenByBack(now: Long = SystemClock.elapsedRealtime()) = touch(now)

    fun show() { _showing.value = true }
    fun hide() { _showing.value = false }

    /** True when the key was used up waking the screensaver. */
    fun onKey(keyCode: Int, action: Int, repeat: Int = 0, now: Long = SystemClock.elapsedRealtime()): Boolean {
        // Volume belongs to the TV: it works with the screensaver up and doesn't wake it.
        if (keyCode in PASS_THROUGH) return false
        resting = false
        _lastInput.value = now
        val step = STEP_KEYS[keyCode]
        // With one picture or none there is nowhere to go, so Left and Right wake it like any key.
        if (step != null && action == KeyEvent.ACTION_DOWN && _showing.value && _deck.value.cards.size > 1) {
            stepKey = keyCode
            // Every press moves one picture; holding moves on at a pace the eye can follow.
            if (repeat == 0 || now - lastStep >= HOLD_STEP_MS) {
                lastStep = now
                _deck.update { it.turned(step, byHand = true) }
            }
            return true
        }
        if (stepKey == keyCode) {
            if (repeat > 0) return true
            stepKey = null
            if (action == KeyEvent.ACTION_UP) return true
        }
        if (action == KeyEvent.ACTION_DOWN && _showing.value) {
            _showing.value = false
            wakeKey = keyCode
            // OK or Play on a picture plays that video; any other key only wakes the screen.
            if (keyCode in OPEN_KEYS) _picked.value = _deck.value.shown
            return true
        }
        if (wakeKey == keyCode) {
            if (action == KeyEvent.ACTION_UP) wakeKey = null
            return true
        }
        return false
    }

    /** How long until the screensaver is due, counted from the last key. */
    fun untilDue(now: Long = SystemClock.elapsedRealtime()): Long = (_lastInput.value + SCREENSAVER_IDLE_MS - now).coerceAtLeast(0L)

    private val OPEN_KEYS = setOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
        KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    private val STEP_KEYS = mapOf(KeyEvent.KEYCODE_DPAD_LEFT to -1, KeyEvent.KEYCODE_DPAD_RIGHT to 1)
    private val PASS_THROUGH = setOf(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE)
}

/** The screensaver's pictures, which one is up, and how it got there: Left (-1), Right (1) or by itself (0). */
internal data class ScreensaverDeck(val cards: List<TvCard> = emptyList(), val index: Int = 0, val slide: Int = 0) {
    /** The video on screen right now, which OK opens. */
    val shown: TvCard? get() = cards.getOrNull(index)
    /** The pictures either side, where Left and Right go next. */
    val neighbours: List<TvCard> get() = if (cards.size < 2) emptyList() else
        listOf(cards[(index + 1).mod(cards.size)], cards[(index - 1).mod(cards.size)]).distinct()
    /** The picture [by] places on, round and round. */
    fun turned(by: Int, byHand: Boolean): ScreensaverDeck =
        if (cards.size < 2) this else copy(index = (index + by).mod(cards.size), slide = if (byHand) by else 0)
}

/**
 * Whether the screen must stay on: while a video plays, and with the screensaver on, from the
 * last key until the screensaver has run [SCREENSAVER_MAX_MS]. After that the TV's own
 * screensaver and sleep take over, so an idle TV still turns itself off.
 */
internal fun keepScreenOn(playing: Boolean, screensaver: Boolean, lastInput: Long, now: Long): Boolean =
    playing || (screensaver && now - lastInput < SCREENSAVER_IDLE_MS + SCREENSAVER_MAX_MS)

/**
 * The screensaver: after [SCREENSAVER_IDLE_MS] without a key while nothing plays, thumbnails
 * from Home fill the screen one after another, slowly drifting, under the clock, with each
 * video's name. Left and Right move through them, OK plays the one on screen, and any other
 * key brings back the screen as it was.
 */
@Composable
internal fun TvScreensaverHost(enabled: Boolean, allowed: Boolean, dataSaver: Boolean, cards: () -> List<TvCard>,
    onPlay: (TvCard) -> Unit) {
    val lastInput by TvIdle.lastInput.collectAsStateWithLifecycle()
    val showing by TvIdle.showing.collectAsStateWithLifecycle()
    val picked by TvIdle.picked.collectAsStateWithLifecycle()
    LaunchedEffect(picked) { TvIdle.takePicked()?.let(onPlay) }
    LaunchedEffect(enabled, allowed, lastInput) {
        if (!enabled || !allowed) {
            TvIdle.hide()
            return@LaunchedEffect
        }
        delay(TvIdle.untilDue())
        TvIdle.show()
        // Long enough: the TV's own screensaver and sleep take it from here.
        delay(SCREENSAVER_MAX_MS)
        TvIdle.hide()
    }
    AnimatedVisibility(showing && enabled && allowed, enter = fadeIn(tween(FADE_MS)), exit = fadeOut(tween(FADE_MS / 2))) {
        Screensaver(remember { screensaverCards(cards()) }, dataSaver)
    }
}

/** The tiles worth showing: wide videos with a picture, each once, shuffled so it isn't always Home's order. */
internal fun screensaverCards(cards: List<TvCard>, seed: Long = SystemClock.elapsedRealtime()): List<TvCard> =
    cards.filter { it.videoId != null && !it.short && it.artwork.isNotBlank() }.distinctBy { it.videoId }
        .shuffled(kotlin.random.Random(seed)).take(MAX_PICTURES)

@Composable
private fun Screensaver(cards: List<TvCard>, dataSaver: Boolean) {
    DisposableEffect(cards) {
        TvIdle.deal(cards)
        onDispose { TvIdle.deal(emptyList()) }
    }
    val deck by TvIdle.deck.collectAsStateWithLifecycle()
    // A picture reached with the remote gets its full time too.
    LaunchedEffect(deck) {
        if (deck.cards.size < 2) return@LaunchedEffect
        delay(PICTURE_MS)
        TvIdle.nextPicture()
    }
    // The pictures either side are ready before Left or Right asks for them.
    val screen = LocalWindowInfo.current.containerSize
    LaunchedEffect(deck, dataSaver, screen) {
        deck.neighbours.forEach { warmThumb(it.picture(dataSaver), it.artwork, maxOf(screen.width, screen.height)) }
    }
    ScreensaverPictures(deck, dataSaver)
}

@Composable
internal fun ScreensaverPictures(deck: ScreensaverDeck, dataSaver: Boolean) {
    val slideMs = motionDuration(SLIDE_MS, LocalMotionScale.current)
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AnimatedContent(deck, transitionSpec = {
            val slide = targetState.slide
            if (slide == 0) fadeIn(tween(CROSSFADE_MS)) togetherWith fadeOut(tween(CROSSFADE_MS))
            else slideInHorizontally(tween(slideMs)) { it * slide } togetherWith slideOutHorizontally(tween(slideMs)) { -it * slide }
        }, contentKey = { it.shown?.videoId }, label = "screensaver") { shown ->
            shown.shown?.let { Picture(it, dataSaver, browsable = shown.cards.size > 1) }
        }
    }
}

/** The full-size picture where there is one, as Home's hero does. */
private fun TvCard.picture(dataSaver: Boolean): String =
    videoId?.takeUnless { dataSaver }?.let { "https://i.ytimg.com/vi/$it/maxresdefault.jpg" } ?: artwork

@Composable
private fun Picture(card: TvCard, dataSaver: Boolean, browsable: Boolean) {
    // A slow push in and across, a little different for each picture.
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { started = true }
    val drift by animateFloatAsState(if (started) 1f else 0f, tween(PICTURE_MS.toInt() + CROSSFADE_MS, easing = LinearEasing), label = "drift")
    val direction = if ((card.videoId?.hashCode() ?: 0) % 2 == 0) 1f else -1f
    // Clipped: the picture is drawn a little larger than the screen and must not cover its neighbour in a slide.
    Box(Modifier.fillMaxSize().clipToBounds()) {
        Artwork(card.picture(dataSaver), fallback = card.artwork, modifier = Modifier.fillMaxSize().graphicsLayer {
            val scale = 1.08f + 0.06f * drift
            scaleX = scale
            scaleY = scale
            translationX = direction * size.width * 0.02f * (drift - 0.5f)
        })
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.75f))))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 56.dp, bottom = 48.dp).widthIn(max = 640.dp)) {
            Text(card.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = TvColors.Text,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            card.author?.takeIf(String::isNotBlank)?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, style = MaterialTheme.typography.titleMedium, color = TvColors.Text.copy(alpha = 0.8f), maxLines = 1)
            }
            Spacer(Modifier.height(10.dp))
            Text(if (browsable) "Press OK to watch  ·  Left or Right for more" else "Press OK to watch", style = MaterialTheme.typography.labelLarge, color = TvColors.Text.copy(alpha = 0.6f))
        }
    }
}

internal const val SCREENSAVER_IDLE_MS = 3 * 60_000L
internal const val SCREENSAVER_MAX_MS = 30 * 60_000L
private const val PICTURE_MS = 12_000L
private const val CROSSFADE_MS = 1_500
/** Holding Left or Right moves one picture per this long. */
internal const val HOLD_STEP_MS = 500L
private const val SLIDE_MS = 350
private const val FADE_MS = 800
private const val MAX_PICTURES = 40
