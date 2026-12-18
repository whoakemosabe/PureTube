package com.hhst.youtubelite.ui.design

import androidx.compose.ui.res.stringResource
import com.hhst.youtubelite.R
import com.hhst.youtubelite.ui.design.labelResource
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

enum class BrowseDestination(val label: String) { Home("Home"), Shorts("Shorts"), Subscriptions("Subscriptions"), You("You") }

@Composable
fun BrowseNavigationBar(tag: String, signedIn: Boolean = false, modifier: Modifier = Modifier,
    /** On glass (see navigationGlass): the glass draws its own lit rim, so no divider. */
    glass: Boolean = false,
    /** Down the start edge instead of along the bottom (see [NavigationRail]). */
    rail: Boolean = false, onSelect: (BrowseDestination) -> Unit) {
    val haptic = com.hhst.youtubelite.ui.design.rememberHapticAction(com.hhst.youtubelite.core.HapticsController.Event.TAB)
    // Off glass, a divider parts the tabs from the page: along the top, or down the rail's end edge.
    Row(modifier.testTag("$tag-navigation")) {
        NavigationTabStrip(rail, divider = {
            if (glass) Spacer(Modifier.height(1.dp))
            else Box(Modifier.fillMaxWidth().height(1.dp).background(DesignTokens.NavigationDivider))
        }) { item ->
            com.hhst.youtubelite.ui.components.MainTabs.tabs(signedIn, LocalHideShorts.current).forEach { tab ->
                val destination = BrowseDestination.valueOf(tab.name)
                Column(item
                    .clickable(role = Role.Tab) { haptic(); onSelect(destination) }
                    .testTag("$tag-nav-${destination.name}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center) {
                    // Browse pages sit outside the tabs, so none of them is current.
                    NavigationTabContent(stringResource(destination.labelResource), when (destination) {
                        BrowseDestination.Home -> AppIcon.HomeOutline
                        BrowseDestination.Shorts -> AppIcon.Shorts
                        BrowseDestination.Subscriptions -> AppIcon.Subscriptions
                        BrowseDestination.You -> AppIcon.You
                    }, current = false)
                }
            }
        }
        if (rail && !glass) Box(Modifier.fillMaxHeight().width(1.dp).background(DesignTokens.NavigationDivider))
    }
}
