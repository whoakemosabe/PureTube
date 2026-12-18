package com.hhst.youtubelite.ui.design

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.LayerBackdrop

/**
 * Where the tabs go (Matt, 2026-12-18). Windows 600 dp wide or more (tablets, open
 * foldables, phones on their side) show the tabs in a glass rail down the start edge, and the
 * page moves over by the rail's width. Narrower windows keep the bottom tab bar.
 */
object NavigationRail {
    val Width = 80.dp
    val ItemHeight = 64.dp
    const val MIN_WINDOW_WIDTH = 600f

    fun shows(windowWidthDp: Float): Boolean = windowWidthDp >= MIN_WINDOW_WIDTH

    /** What the page gives up at its start edge for the rail. */
    fun startSpace(rail: Boolean): Dp = if (rail) Width else 0.dp

    /** What the page keeps clear at its bottom for the tab bar; the rail takes none. */
    fun bottomSpace(rail: Boolean): Dp = if (rail) 0.dp else DesignTokens.BottomBarHeight + 1.dp
}

/** Whether this window shows the tabs in the rail rather than along the bottom. */
@Composable
fun navigationRailShown(): Boolean = NavigationRail.shows(LocalConfiguration.current.screenWidthDp.toFloat())

/** What a tab page keeps clear at its bottom for the tab bar in this window. */
@Composable
fun tabBarBottomSpace(): Dp = NavigationRail.bottomSpace(navigationRailShown())

/**
 * The tabs of a tab bar, laid out for [rail] or for the bottom bar. [tabs] draws every tab
 * with the modifier it is given, which sizes it for the layout in use.
 */
@Composable
fun NavigationTabStrip(rail: Boolean, modifier: Modifier = Modifier, divider: @Composable () -> Unit = { Spacer(Modifier.height(1.dp)) },
    tabs: @Composable (item: Modifier) -> Unit) {
    if (rail) {
        Column(modifier.fillMaxHeight().width(NavigationRail.Width),
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally) {
            androidx.compose.runtime.CompositionLocalProvider(LocalTabGlowFromSide provides true) {
                tabs(Modifier.fillMaxWidth().height(NavigationRail.ItemHeight))
            }
        }
    } else {
        Column(modifier.fillMaxWidth()) {
            divider()
            Row(Modifier.fillMaxWidth().height(DesignTokens.BottomBarHeight)) {
                tabs(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

/** The glass behind a tab bar: [navigationGlass] along the bottom, or [railGlass] down the side. */
@Composable
fun Modifier.tabBarGlass(backdrop: LayerBackdrop, rail: Boolean): Modifier =
    if (rail) railGlass(backdrop) else navigationGlass(backdrop)
