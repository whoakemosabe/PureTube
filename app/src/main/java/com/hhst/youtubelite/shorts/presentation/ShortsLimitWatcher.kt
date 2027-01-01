package com.hhst.youtubelite.shorts.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.hhst.youtubelite.R
import com.hhst.youtubelite.shorts.domain.ShortsLimit
import com.hhst.youtubelite.ui.components.AppAlertDialog
import com.hhst.youtubelite.ui.components.AppTextButton
import com.hhst.youtubelite.ui.design.AppText
import kotlinx.coroutines.delay

private const val STEP_MS = 2_000L

/**
 * Counts Shorts playing time while [playing] and turns true once today's limit is used up.
 * [onReached] pauses; the returned pair is whether the reminder shows and how to close it.
 */
@Composable
internal fun rememberShortsLimitReached(limit: ShortsLimit?, playing: Boolean, onReached: () -> Unit): Pair<Boolean, () -> Unit> {
    var reached by remember { mutableStateOf(false) }
    val reach by rememberUpdatedState(onReached)
    LaunchedEffect(limit, playing, reached) {
        if (limit == null || !playing || reached) return@LaunchedEffect
        while (true) {
            if (limit.reached) {
                reached = true
                reach()
                break
            }
            delay(STEP_MS)
            limit.watched(STEP_MS)
        }
    }
    return reached to { limit?.ignoreToday(); reached = false }
}

/** "1 hour", "45 minutes": the limit as Settings words it. */
internal fun limitLabel(minutes: Int): String =
    com.hhst.youtubelite.extension.PreferenceChoices.setting(com.hhst.youtubelite.extension.PreferenceChoices.SHORTS_DAILY_LIMIT)
        ?.options?.firstOrNull { it.value == minutes.toString() }?.label ?: "$minutes minutes"

@Composable
internal fun ShortsLimitDialog(minutes: Int, onKeepWatching: () -> Unit, onLeave: () -> Unit) {
    AppAlertDialog(
        onDismissRequest = onLeave,
        modifier = Modifier.testTag("shorts-limit"),
        title = { AppText(stringResource(R.string.shorts_limit_title), size = 20, line = 26, weight = FontWeight.Bold) },
        text = { AppText(stringResource(R.string.shorts_limit_message, limitLabel(minutes)), size = 15, line = 22) },
        confirmButton = { AppTextButton(onClick = onLeave) { AppText(stringResource(R.string.shorts_limit_leave)) } },
        dismissButton = { AppTextButton(onClick = onKeepWatching) { AppText(stringResource(R.string.shorts_limit_keep)) } },
    )
}
