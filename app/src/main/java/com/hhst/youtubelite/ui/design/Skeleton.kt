package com.hhst.youtubelite.ui.design

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp

/**
 * A loading outline: where a picture, a line of text or a button will be, a faint block with a
 * sharp hairline edge, drawn at once instead of a spinner. Every screen's loading state uses it,
 * so loads look the same on phone, tablet and TV.
 */
@Composable
fun Modifier.skeleton(shape: Shape = SkeletonShapes.Text): Modifier {
    val fill = DesignTokens.Ghost.copy(alpha = 0.55f)
    val edge = DesignTokens.Ink.copy(alpha = 0.12f)
    return clip(shape).background(fill).border(1.dp, edge, shape)
}

object SkeletonShapes {
    /** A line of text: squared, as the dock's slabs are. */
    val Text = RoundedCornerShape(2.dp)
    val Control = RoundedCornerShape(8.dp)
    val Card = RoundedCornerShape(12.dp)
}

/**
 * The outlines of [count] video cards, for a list that is loading more at its end: picture,
 * then title and byline, in the shape the real cards take.
 */
@Composable
fun SkeletonCards(count: Int = 2, modifier: Modifier = Modifier, wide: Boolean = false) {
    Column(modifier.fillMaxWidth().clearAndSetSemantics {}.testTag("skeleton-more"), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        repeat(count) {
            if (wide) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Box(Modifier.width(168.dp).aspectRatio(16f / 9).skeleton(SkeletonShapes.Control))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) { SkeletonLines() }
                }
            } else Column {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9).skeleton(SkeletonShapes.Control))
                Row(Modifier.padding(start = 12.dp, top = 10.dp, end = 12.dp)) {
                    Box(Modifier.size(36.dp).skeleton(CircleShape))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) { SkeletonLines() }
                }
            }
        }
    }
}

@Composable
private fun SkeletonLines() {
    Box(Modifier.widthIn(max = 300.dp).fillMaxWidth().height(16.dp).skeleton())
    Spacer(Modifier.height(8.dp))
    Box(Modifier.width(120.dp).height(14.dp).skeleton())
}

/** The outlines of [count] list rows with a round picture (channels, accounts) while they load. */
@Composable
fun SkeletonRows(count: Int = 8, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().clearAndSetSemantics {}.testTag("skeleton-rows").padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(count) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Box(Modifier.size(40.dp).skeleton(CircleShape))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.width(180.dp).height(16.dp).skeleton())
            }
        }
    }
}

/** One short outlined line, for a small panel that is still asking (a menu's extra rows). */
@Composable
fun SkeletonLine(modifier: Modifier = Modifier) {
    Box(modifier.width(160.dp).height(14.dp).skeleton())
}
