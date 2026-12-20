package com.hhst.youtubelite.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.hhst.youtubelite.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The app's small moving icons (Matt, 2026-12-20): play/pause morph, the thumb pop, the
 * subscribe bell, the Puretube loader, download arrow to check, and the tab hop. Phone,
 * tablet and TV draw them through these, so they move the same everywhere.
 *
 * A "kick" plays once when its value changes after the first frame, never when a screen
 * first appears, and never with animations turned off in the system settings.
 */
object MicroMotion {
    const val MorphMs = 180
    const val PopMs = 420
    const val RingMs = 700
    const val HopMs = 320
    const val LoaderMs = 1100

    /** Still pictures (screenshot tests) pin every kick and loop to this point, 0 to 1. */
    val LocalFrozenAt = staticCompositionLocalOf<Float?> { null }
}

/**
 * 0 to 1 while a kick plays, and 1 at rest. [fire] says whether this change should play
 * (a like that turns on pops, one that turns off doesn't).
 */
@Composable
fun rememberKick(trigger: Any?, fire: Boolean = true, durationMs: Int = MicroMotion.PopMs): State<Float> {
    val scale = LocalMotionScale.current
    val progress = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(trigger) {
        if (first[0]) { first[0] = false; return@LaunchedEffect }
        if (!fire || scale <= 0f) return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMs, easing = LinearEasing))
    }
    val frozen = MicroMotion.LocalFrozenAt.current
    return if (frozen != null) remember(frozen) { androidx.compose.runtime.mutableFloatStateOf(frozen) } else progress.asState()
}

/** Piecewise ease-out between keys at [times] (0..1, rising). */
internal fun keyframes(t: Float, times: FloatArray, values: FloatArray): Float {
    if (t <= times.first()) return values.first()
    for (i in 1 until times.size) {
        if (t <= times[i]) {
            val f = (t - times[i - 1]) / (times[i] - times[i - 1])
            val eased = 1f - (1f - f) * (1f - f)
            return values[i - 1] + (values[i] - values[i - 1]) * eased
        }
    }
    return values.last()
}

// ---------------------------------------------------------------------------------------------
// Play / pause: the two bars fold into the two halves of the triangle.

private val PauseLeft = floatArrayOf(6f, 5f, 10f, 5f, 10f, 19f, 6f, 19f)
private val PauseRight = floatArrayOf(14f, 5f, 18f, 5f, 18f, 19f, 14f, 19f)
private val PlayLeft = floatArrayOf(7.5f, 5.2f, 13.2f, 8.6f, 13.2f, 15.4f, 7.5f, 18.8f)
private val PlayRight = floatArrayOf(13.2f, 8.6f, 18.9f, 12f, 18.9f, 12f, 13.2f, 15.4f)

/**
 * The transport glyph: two bars while [showPause], a triangle otherwise, morphing between
 * them in [MicroMotion.MorphMs]. Drawn in a 24-unit box like the other icons.
 */
@Composable
fun PlayPauseGlyph(showPause: Boolean, color: Color, modifier: Modifier = Modifier, contentDescription: String? = null) {
    val scale = LocalMotionScale.current
    val target = if (showPause) 1f else 0f
    val animated by animateFloatAsState(target,
        if (scale <= 0f) tween(0) else tween(MicroMotion.MorphMs, easing = AppMotion.Spatial), label = "play-pause")
    val frozen = MicroMotion.LocalFrozenAt.current
    val p = if (frozen != null) (if (showPause) frozen else 1f - frozen) else animated
    Canvas(modifier.size(24.dp).testTag(if (showPause) "glyph-pause" else "glyph-play")
        .then(if (contentDescription != null) Modifier.semantics { this.contentDescription = contentDescription } else Modifier)) {
        val u = size.minDimension / 24f
        val dx = (size.width - 24f * u) / 2f
        val dy = (size.height - 24f * u) / 2f
        val path = Path()
        fun quad(a: FloatArray, b: FloatArray) {
            for (i in 0 until 4) {
                val x = dx + (a[i * 2] + (b[i * 2] - a[i * 2]) * p) * u
                val y = dy + (a[i * 2 + 1] + (b[i * 2 + 1] - a[i * 2 + 1]) * p) * u
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            path.close()
        }
        quad(PlayLeft, PauseLeft)
        quad(PlayRight, PauseRight)
        // A quarter turn of play-to-pause reads as one motion rather than a swap.
        val turn = sin(p * PI.toFloat()) * 8f
        drawContext.transform.rotate(turn, Offset(size.width / 2f, size.height / 2f))
        drawPath(path, color)
        // Round the corners: the outline's round joins soften every point by a unit.
        drawPath(path, color, style = Stroke(1.6f * u, join = StrokeJoin.Round, cap = StrokeCap.Round))
    }
}

// ---------------------------------------------------------------------------------------------
// Like / dislike: a squash, a pop past full size and a ring of sparks.

/**
 * An icon that pops when [active] turns on: shrinks, swells past full size, settles, with a
 * ring and six sparks thrown out in [accent]. Turning off just swaps the icon.
 */
@Composable
fun PopIcon(icon: AppIcon, active: Boolean, color: Color, modifier: Modifier = Modifier,
            accent: Color = color, tilt: Float = -14f) {
    val kick by rememberKick(active, fire = active)
    val t = kick
    val s = keyframes(t, floatArrayOf(0f, 0.14f, 0.42f, 0.7f, 1f), floatArrayOf(1f, 0.78f, 1.24f, 0.96f, 1f))
    val r = keyframes(t, floatArrayOf(0f, 0.14f, 0.42f, 1f), floatArrayOf(0f, 0f, tilt, 0f))
    Box(modifier.size(24.dp), contentAlignment = Alignment.Center) {
        if (t < 1f && active) Canvas(Modifier.matchParentSize()) { sparks(t, accent) }
        AppIcon(icon, Modifier.fillMaxSize().graphicsLayer {
            scaleX = s; scaleY = s; rotationZ = r
            transformOrigin = TransformOrigin(0.5f, 0.7f)
        }, color = color)
    }
}

private fun DrawScope.sparks(t: Float, color: Color) {
    if (t < 0.12f) return
    val f = ((t - 0.12f) / 0.88f).coerceIn(0f, 1f)
    val c = Offset(size.width / 2f, size.height / 2f)
    val base = size.minDimension / 2f
    val alpha = (1f - f) * (1f - f)
    drawCircle(color.copy(alpha = 0.5f * alpha), radius = base * (0.7f + 0.75f * f), center = c,
        style = Stroke(base * 0.12f * (1f - f) + 0.5f))
    val reach = base * (0.95f + 0.6f * f)
    for (i in 0 until 6) {
        val a = (i * 60f - 90f) * PI.toFloat() / 180f
        drawCircle(color.copy(alpha = alpha), radius = base * 0.11f * (1f - f * 0.6f),
            center = Offset(c.x + cos(a) * reach, c.y + sin(a) * reach))
    }
}

// ---------------------------------------------------------------------------------------------
// Subscribe: the bell swings when you subscribe.

/** The bell, swinging from its top for [MicroMotion.RingMs] each time [ringKey] changes to ringing. */
@Composable
fun RingingBell(ringKey: Any?, ring: Boolean, color: Color, modifier: Modifier = Modifier) {
    val kick by rememberKick(ringKey, fire = ring, durationMs = MicroMotion.RingMs)
    val swing = if (kick >= 1f) 0f else sin(kick * 4f * PI.toFloat()) * 22f * (1f - kick)
    AppIcon(AppIcon.Bell, modifier.graphicsLayer {
        rotationZ = swing
        transformOrigin = TransformOrigin(0.5f, 0.12f)
    }, color = color)
}

// ---------------------------------------------------------------------------------------------
// Loading: the Puretube play mark with light running round its edge.

private fun triangle(u: Float, dx: Float, dy: Float): Path = Path().apply {
    // The mark's play triangle, centred optically (a little right of the box's middle).
    moveTo(dx + 6.5f * u, dy + 3.8f * u)
    lineTo(dx + 20.5f * u, dy + 12f * u)
    lineTo(dx + 6.5f * u, dy + 20.2f * u)
    close()
}

/**
 * Puretube's loading mark: the play triangle's outline faint, a bright stretch running round
 * it, and the triangle breathing a little. Replaces the round spinner everywhere.
 */
@Composable
fun PuretubeLoader(modifier: Modifier = Modifier, color: Color = DesignTokens.Ink, size: Dp = 32.dp,
                   strokeWidth: Dp = 2.dp, testTag: String? = null, describe: Boolean = true) {
    val description = stringResource(R.string.a11y_loading)
    val frozen = MicroMotion.LocalFrozenAt.current
    val running by rememberInfiniteTransition(label = "loader").animateFloat(0f, 1f,
        infiniteRepeatable(tween(MicroMotion.LoaderMs, easing = LinearEasing)), label = "loader-run")
    val phase = frozen ?: running
    Canvas(modifier.size(size).then(if (testTag != null) Modifier.testTag(testTag) else Modifier)
        .then(if (describe) Modifier.semantics { contentDescription = description } else Modifier)) {
        val stroke = strokeWidth.toPx()
        val u = (this.size.minDimension - stroke * 2f) / 24f
        val dx = (this.size.width - 24f * u) / 2f
        val dy = (this.size.height - 24f * u) / 2f
        val breath = 1f + 0.06f * sin(phase * 2f * PI.toFloat())
        drawContext.transform.scale(breath, breath, Offset(this.size.width / 2f, this.size.height / 2f))
        val path = triangle(u, dx, dy)
        val style = Stroke(stroke, join = StrokeJoin.Round, cap = StrokeCap.Round)
        drawPath(path, color.copy(alpha = 0.22f), style = style)
        val measure = PathMeasure().apply { setPath(path, true) }
        val length = measure.length
        val start = phase * length
        val run = length * 0.38f
        val segment = Path()
        if (start + run <= length) measure.getSegment(start, start + run, segment, true)
        else {
            measure.getSegment(start, length, segment, true)
            measure.getSegment(0f, start + run - length, segment, true)
        }
        drawPath(segment, color, style = style)
    }
}

// ---------------------------------------------------------------------------------------------
// Download / update: the arrow fills as bytes arrive, then turns into a check.

/**
 * A download arrow over a tray. While [working] it fills from the bottom with [progress]
 * (0 to 1; null = size unknown, the arrow bobs instead), and it turns into a check, with a
 * pop, when [done]. Neither: a plain solid arrow.
 */
@Composable
fun DownloadGlyph(progress: Float?, done: Boolean, color: Color, modifier: Modifier = Modifier,
                  track: Color = color.copy(alpha = 0.3f), working: Boolean = progress != null) {
    val scale = LocalMotionScale.current
    val shownProgress by animateFloatAsState((progress ?: 0f).coerceIn(0f, 1f),
        if (scale <= 0f) tween(0) else tween(240), label = "download-fill")
    val morph by animateFloatAsState(if (done) 1f else 0f,
        if (scale <= 0f) tween(0) else tween(MicroMotion.PopMs, easing = AppMotion.Spatial), label = "download-done")
    val frozen = MicroMotion.LocalFrozenAt.current
    val m = if (frozen != null && done) frozen else morph
    val unknown = working && progress == null && !done
    val bob by rememberInfiniteTransition(label = "download-bob").animateFloat(0f, 1f,
        infiniteRepeatable(tween(900, easing = LinearEasing)), label = "bob")
    Canvas(modifier.size(24.dp).testTag(if (done) "download-glyph-done" else "download-glyph")) {
        val u = size.minDimension / 24f
        val stroke = Stroke(2f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Tray.
        val tray = Path().apply {
            moveTo(4f * u, 15f * u); lineTo(4f * u, 19f * u); lineTo(20f * u, 19f * u); lineTo(20f * u, 15f * u)
        }
        drawPath(tray, color, style = stroke)
        if (m < 1f) {
            val drop = if (unknown && frozen == null) sin(bob * 2f * PI.toFloat()) * 1.2f * u else 0f
            val fade = 1f - m
            val arrowScale = 1f - 0.4f * m
            drawContext.transform.scale(arrowScale, arrowScale, Offset(12f * u, 10f * u))
            drawContext.transform.translate(0f, drop)
            val arrow = Path().apply {
                moveTo(12f * u, 3f * u); lineTo(12f * u, 14f * u)
                moveTo(7.5f * u, 9.5f * u); lineTo(12f * u, 14f * u); lineTo(16.5f * u, 9.5f * u)
            }
            drawPath(arrow, track.copy(alpha = track.alpha * fade), style = stroke)
            // Fill from the bottom of the arrow (y 14) up to its tip (y 3).
            val filled = if (done || !working) 1f else if (progress == null) 0.5f else shownProgress
            val level = 14f * u + u - (11f * u + 2f * u) * filled
            clipRect(top = level) { drawPath(arrow, color.copy(alpha = fade), style = stroke) }
            drawContext.transform.translate(0f, -drop)
            drawContext.transform.scale(1f / arrowScale, 1f / arrowScale, Offset(12f * u, 10f * u))
        }
        if (m > 0f) {
            val check = Path().apply { moveTo(7f * u, 10f * u); lineTo(10.5f * u, 13.5f * u); lineTo(17f * u, 7f * u) }
            val measure = PathMeasure().apply { setPath(check, false) }
            val drawn = Path()
            measure.getSegment(0f, measure.length * m, drawn, true)
            val pop = keyframes(m, floatArrayOf(0f, 0.6f, 0.8f, 1f), floatArrayOf(0.8f, 1.18f, 0.97f, 1f))
            drawContext.transform.scale(pop, pop, Offset(12f * u, 10f * u))
            drawPath(drawn, color, style = stroke)
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Tabs: each one makes a short move of its own when you pick it.

/**
 * Wraps a tab or sidebar icon. When [selected] turns on the icon makes its move: Home and
 * the feeds hop, Shorts tilts, You nods, Explore and Settings turn, Search leans.
 */
@Composable
fun TabMoveIcon(icon: AppIcon, selected: Boolean, color: Color, modifier: Modifier = Modifier) {
    val kick by rememberKick(selected, fire = selected, durationMs = MicroMotion.HopMs)
    val t = kick
    val squash = keyframes(t, floatArrayOf(0f, 0.18f, 0.5f, 0.78f, 1f), floatArrayOf(1f, 0.82f, 1.14f, 0.97f, 1f))
    val wave = if (t >= 1f) 0f else sin(t * PI.toFloat())
    val move = tabMove(icon)
    AppIcon(icon, modifier.graphicsLayer {
        scaleX = squash; scaleY = squash
        when (move) {
            TabMove.Hop -> translationY = -wave * 4.dp.toPx()
            TabMove.Tilt -> rotationZ = sin(t * 2f * PI.toFloat()) * 14f * (1f - t)
            TabMove.Nod -> { translationY = wave * 2.dp.toPx(); rotationX = wave * 18f }
            TabMove.Turn -> rotationZ = keyframes(t, floatArrayOf(0f, 0.4f, 0.75f, 1f), floatArrayOf(0f, 34f, -8f, 0f))
            TabMove.Lean -> rotationZ = -wave * 12f
        }
        transformOrigin = TransformOrigin(0.5f, if (move == TabMove.Hop) 1f else 0.5f)
    }, color = color)
}

internal enum class TabMove { Hop, Tilt, Nod, Turn, Lean }

internal fun tabMove(icon: AppIcon): TabMove = when (icon) {
    AppIcon.Shorts, AppIcon.ShortsMark -> TabMove.Tilt
    AppIcon.You -> TabMove.Nod
    AppIcon.Explore, AppIcon.Settings -> TabMove.Turn
    AppIcon.Search -> TabMove.Lean
    else -> TabMove.Hop
}
