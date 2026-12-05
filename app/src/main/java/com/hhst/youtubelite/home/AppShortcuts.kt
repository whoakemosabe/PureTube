package com.hhst.youtubelite.home

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.hhst.youtubelite.R

/** Long-press the app icon: Search, Subscriptions and Downloads. All open through Home. */
object AppShortcuts {
    const val ACTION = "com.whoakemosabe.puretube.SHORTCUT"
    const val EXTRA_SCREEN = "shortcut_screen"
    const val SEARCH = "search"
    const val SUBSCRIPTIONS = "subscriptions"
    const val DOWNLOADS = "downloads"

    fun publish(context: Context) = runCatching {
        val shortcuts = listOf(
            Triple(SEARCH, context.getString(R.string.shortcut_search), R.drawable.ic_shortcut_search),
            Triple(SUBSCRIPTIONS, context.getString(R.string.shortcut_subscriptions), R.drawable.ic_shortcut_subscriptions),
            Triple(DOWNLOADS, context.getString(R.string.shortcut_downloads), R.drawable.ic_shortcut_downloads),
        ).mapIndexed { rank, (id, label, icon) ->
            ShortcutInfoCompat.Builder(context, id)
                .setShortLabel(label)
                .setIcon(IconCompat.createWithResource(context, icon))
                .setRank(rank)
                .setIntent(Intent(context, HomeActivity::class.java).setAction(ACTION).putExtra(EXTRA_SCREEN, id)
                    // Home is reused, with whatever was open above it closed: a shortcut tapped
                    // over another screen must not stack a second Home on top.
                    .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                .build()
        }
        ShortcutManagerCompat.setDynamicShortcuts(context, shortcuts)
    }

    /** The screen a shortcut asked for, or null for an ordinary launch. */
    fun screen(intent: Intent?): String? =
        intent?.takeIf { it.action == ACTION }?.getStringExtra(EXTRA_SCREEN)
}
