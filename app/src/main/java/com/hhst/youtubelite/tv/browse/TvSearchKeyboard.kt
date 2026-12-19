package com.hhst.youtubelite.tv.browse

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.hhst.youtubelite.tv.TvColors
import com.hhst.youtubelite.tv.TvMenuRow
import com.hhst.youtubelite.ui.design.AppIcon

/** One key of the on-screen keyboard. */
internal sealed interface TvKey {
    data class Letter(val char: Char) : TvKey
    data object Space : TvKey
    data object Delete : TvKey
    data object Clear : TvKey
    /** Opens the TV's own keyboard (and the Google TV app's phone keyboard) in the search field. */
    data object System : TvKey
    data object Search : TvKey
}

/** Letters a to z, then the marks and digits a search needs, seven to a row, as on YouTube TV. */
internal val KEYBOARD_ROWS: List<List<TvKey>> = listOf("abcdefg", "hijklmn", "opqrstu", "vwxyz-'", "1234567", "890&.?!")
    .map { row -> row.map { TvKey.Letter(it) } }

internal val KEYBOARD_ACTIONS: List<TvKey> = listOf(TvKey.Space, TvKey.Delete, TvKey.Clear, TvKey.System, TvKey.Search)

/** What the typed text becomes after [key]; [TvKey.System] and [TvKey.Search] leave it as it is. */
internal fun typeKey(text: String, key: TvKey): String = when (key) {
    is TvKey.Letter -> (text + key.char).take(MAX_QUERY)
    // No space at the start or two in a row: neither changes the search.
    TvKey.Space -> if (text.isEmpty() || text.endsWith(' ')) text else (text + ' ').take(MAX_QUERY)
    TvKey.Delete -> text.dropLast(1)
    TvKey.Clear -> ""
    TvKey.System, TvKey.Search -> text
}

/**
 * YouTube TV's search keyboard: letters and digits in a grid the remote walks through, and a
 * row of Space, Delete, Clear, the TV's own keyboard and Search under it. [first] goes on "a".
 */
@Composable
internal fun SearchKeyboard(onKey: (TvKey) -> Unit, first: FocusRequester, modifier: Modifier = Modifier) {
    Column(modifier.focusGroup(), verticalArrangement = Arrangement.spacedBy(KEY_GAP)) {
        KEYBOARD_ROWS.forEachIndexed { rowIndex, row ->
            Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
                row.forEachIndexed { index, key ->
                    val letter = (key as TvKey.Letter).char
                    KeyCap({ onKey(key) }, if (rowIndex == 0 && index == 0) Modifier.focusRequester(first) else Modifier) {
                        Text(letter.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(KEY_GAP)) {
            KEYBOARD_ACTIONS.forEach { key ->
                when (key) {
                    // Space is as wide as two keys, so the row lines up with the grid above.
                    TvKey.Space -> KeyCap({ onKey(key) }, width = KEY * 2 + KEY_GAP) {
                        Text("Space", style = MaterialTheme.typography.labelLarge)
                    }
                    TvKey.Delete -> KeyCap({ onKey(key) }) { com.hhst.youtubelite.ui.design.AppIcon(AppIcon.Back, Modifier.size(20.dp), color = androidx.tv.material3.LocalContentColor.current) }
                    TvKey.Clear -> KeyCap({ onKey(key) }) { com.hhst.youtubelite.ui.design.AppIcon(AppIcon.Close, Modifier.size(20.dp), color = androidx.tv.material3.LocalContentColor.current) }
                    // The TV's own keyboard, which is also where the Google TV app's phone keyboard types.
                    TvKey.System -> KeyCap({ onKey(key) }) { com.hhst.youtubelite.ui.design.AppIcon(AppIcon.Device, Modifier.size(20.dp), color = androidx.tv.material3.LocalContentColor.current) }
                    TvKey.Search -> KeyCap({ onKey(key) }, width = KEY * 2 + KEY_GAP) {
                        com.hhst.youtubelite.ui.design.AppIcon(AppIcon.Search, Modifier.size(20.dp), color = androidx.tv.material3.LocalContentColor.current)
                    }
                    is TvKey.Letter -> Unit
                }
            }
        }
    }
}

@Composable
private fun KeyCap(onClick: () -> Unit, modifier: Modifier = Modifier, width: Dp = KEY, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.width(width).height(KEY),
        // Squared keys, like every control on the phone and in the player's dock.
        shape = ClickableSurfaceDefaults.shape(androidx.compose.foundation.shape.RoundedCornerShape(6.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = com.hhst.youtubelite.tv.TvSharp.Fill,
            contentColor = TvColors.Text,
            focusedContainerColor = TvColors.Focused,
            focusedContentColor = TvColors.OnFocused,
        ),
        border = ClickableSurfaceDefaults.border(border = androidx.tv.material3.Border(com.hhst.youtubelite.tv.TvSharp.EdgeStroke)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}

/**
 * Beside the keyboard: recent searches that match what's typed, then YouTube's suggestions,
 * one to a row so the remote steps down them. Holding OK on a recent search removes it.
 */
@Composable
internal fun SearchSuggestionList(
    history: List<String>,
    suggestions: List<String>,
    onPick: (String) -> Unit,
    onRemove: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.verticalScroll(rememberScrollState()).focusGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (history.isNotEmpty()) {
            Text("Recent searches · hold OK to remove", style = MaterialTheme.typography.labelLarge, color = TvColors.Muted,
                modifier = Modifier.padding(start = 12.dp, bottom = 4.dp))
            history.forEach { entry ->
                TvMenuRow(entry, { onPick(entry) }, Modifier.okPress(entry, onHold = { onRemove(entry) }),
                    icon = AppIcon.Clock, compact = true)
            }
        }
        if (suggestions.isNotEmpty()) {
            Text("Suggestions", style = MaterialTheme.typography.labelLarge, color = TvColors.Muted,
                modifier = Modifier.padding(start = 12.dp, top = if (history.isEmpty()) 0.dp else 10.dp, bottom = 4.dp))
            suggestions.forEach { entry ->
                TvMenuRow(entry, { onPick(entry) }, icon = AppIcon.Search, compact = true)
            }
        }
    }
}

private val KEY = 40.dp
private val KEY_GAP = 6.dp
private const val MAX_QUERY = 120
