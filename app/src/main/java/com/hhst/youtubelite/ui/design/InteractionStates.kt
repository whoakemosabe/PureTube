package com.hhst.youtubelite.ui.design

import androidx.compose.animation.VectorConverter
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.HoverInteraction
import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Shared press/hover/focus state layer. Pressed responds immediately; released
 * states fade back over ~120ms without scaling/moving content. Keyboard focus
 * gets its own visible layer so focus never lands invisibly.
 *
 * A modifier node, not a composed modifier: every icon button carries one, and a feed has a
 * button on each card. The node costs nothing in composition and runs one collector, where
 * the composed version ran three collectors and a colour animation for each button.
 */
fun Modifier.appStateLayer(
    interactions: MutableInteractionSource,
    cornerRadius: Dp,
    pressedColor: Color? = null,
    hoveredColor: Color? = null,
    focusedColor: Color? = null,
): Modifier = this then StateLayerElement(interactions, cornerRadius, pressedColor, hoveredColor, focusedColor)

private data class StateLayerElement(
    val interactions: MutableInteractionSource,
    val cornerRadius: Dp,
    val pressedColor: Color?,
    val hoveredColor: Color?,
    val focusedColor: Color?,
) : ModifierNodeElement<StateLayerNode>() {
    override fun create() = StateLayerNode(interactions, cornerRadius, pressedColor, hoveredColor, focusedColor)
    override fun update(node: StateLayerNode) = node.update(interactions, cornerRadius, pressedColor, hoveredColor, focusedColor)
    override fun InspectorInfo.inspectableProperties() { name = "appStateLayer" }
}

/** Which layer shows for the interactions in flight: a press wins over hover, hover over focus. */
internal class StateLayerTracker {
    private val presses = ArrayList<PressInteraction.Press>(1)
    private val hovers = ArrayList<HoverInteraction.Enter>(1)
    private val focuses = ArrayList<FocusInteraction.Focus>(1)
    val pressed: Boolean get() = presses.isNotEmpty()
    val hovered: Boolean get() = hovers.isNotEmpty()
    val focused: Boolean get() = focuses.isNotEmpty()

    fun on(interaction: Interaction) {
        when (interaction) {
            is PressInteraction.Press -> presses.add(interaction)
            is PressInteraction.Release -> presses.remove(interaction.press)
            is PressInteraction.Cancel -> presses.remove(interaction.press)
            is HoverInteraction.Enter -> hovers.add(interaction)
            is HoverInteraction.Exit -> hovers.remove(interaction.enter)
            is FocusInteraction.Focus -> focuses.add(interaction)
            is FocusInteraction.Unfocus -> focuses.remove(interaction.focus)
        }
    }

    fun clear() { presses.clear(); hovers.clear(); focuses.clear() }
}

private class StateLayerNode(
    private var interactions: MutableInteractionSource,
    private var cornerRadius: Dp,
    private var pressedColor: Color?,
    private var hoveredColor: Color?,
    private var focusedColor: Color?,
) : Modifier.Node(), DrawModifierNode, CompositionLocalConsumerModifierNode {
    private val tracker = StateLayerTracker()
    private var layer by mutableStateOf(Color.Transparent)
    private var target = Color.Transparent
    private var collector: Job? = null
    private var motion: Job? = null

    override fun onAttach() = collect()

    override fun onDetach() {
        // A recycled list item must not come back with a press still showing.
        tracker.clear()
        layer = Color.Transparent
        target = Color.Transparent
        collector = null
        motion = null
    }

    fun update(interactions: MutableInteractionSource, cornerRadius: Dp, pressedColor: Color?, hoveredColor: Color?, focusedColor: Color?) {
        val rebind = interactions !== this.interactions
        this.interactions = interactions
        this.cornerRadius = cornerRadius
        this.pressedColor = pressedColor
        this.hoveredColor = hoveredColor
        this.focusedColor = focusedColor
        if (!isAttached) return
        if (rebind) { tracker.clear(); collect() }
        retarget()
    }

    private fun collect() {
        collector?.cancel()
        collector = coroutineScope.launch {
            interactions.interactions.collect { interaction ->
                tracker.on(interaction)
                retarget()
            }
        }
    }

    private fun retarget() {
        val palette = currentValueOf(LocalAppColors)
        val pressed = tracker.pressed
        val next = when {
            pressed -> pressedColor ?: palette.stateLayer
            tracker.hovered -> hoveredColor ?: palette.border
            tracker.focused -> focusedColor ?: palette.stateLayer
            else -> Color.Transparent
        }
        if (next == target) return
        target = next
        motion?.cancel()
        val duration = if (pressed) 0 else motionDuration(120, currentValueOf(LocalMotionScale))
        if (duration == 0) { layer = next; return }
        val from = layer
        motion = coroutineScope.launch {
            animate(Color.VectorConverter(next.colorSpace), from, next, animationSpec = tween(duration)) { value, _ -> layer = value }
        }
    }

    override fun ContentDrawScope.draw() {
        // Read here, so a colour change redraws the layer without recomposing the button.
        val shown = layer
        if (shown != Color.Transparent) drawRoundRect(shown, cornerRadius = CornerRadius(cornerRadius.toPx()))
        drawContent()
    }
}

/** Remembers the interaction source shared by the state layer and the click handler. */
@Composable
fun rememberAppInteractions(): MutableInteractionSource = remember { MutableInteractionSource() }
