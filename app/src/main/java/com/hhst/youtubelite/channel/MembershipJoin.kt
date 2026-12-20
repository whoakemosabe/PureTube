package com.hhst.youtubelite.channel

import com.hhst.youtubelite.ui.showMessage

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.hhst.youtubelite.R
import com.hhst.youtubelite.channel.domain.membershipJoinUrl
import com.hhst.youtubelite.settings.LinkHandling
import com.hhst.youtubelite.ui.components.AppAlertDialog
import com.hhst.youtubelite.ui.components.AppTextButton

/**
 * Channel memberships are bought on YouTube itself: Puretube only opens the channel's join page,
 * in the YouTube app when it is installed (its own checkout), else in the browser. Puretube claims
 * youtube.com links, so a plain VIEW intent would come straight back here.
 */
object MembershipJoin {
    private const val YOUTUBE_APP = "com.google.android.youtube"

    fun open(context: Context, channelId: String) {
        if (channelId.isBlank()) return
        val url = membershipJoinUrl(channelId)
        val app = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).setPackage(YOUTUBE_APP)
        val opened = start(context, app) || start(context, LinkHandling.browserIntent(context, url))
        if (!opened) context.showMessage(R.string.channel_join_failed)
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}

/** What the player's "Join to watch" opens: the channel of the video on screen, or null. */
val LocalMembershipJoin = compositionLocalOf<(() -> Unit)?> { null }

/** Says what Join does before leaving the app: payment happens on YouTube, not here. */
@Composable
fun JoinChannelDialog(channelName: String, onOpen: () -> Unit, onDismiss: () -> Unit) {
    AppAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.channel_join_title, channelName.ifBlank { stringResource(R.string.channel_members) })) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.channel_join_body))
                Text(stringResource(R.string.channel_join_account))
            }
        },
        confirmButton = { AppTextButton(onClick = onOpen) { Text(stringResource(R.string.channel_join_open)) } },
        dismissButton = { AppTextButton(onClick = onDismiss) { Text(stringResource(R.string.channel_join_later)) } },
    )
}
