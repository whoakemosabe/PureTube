package com.hhst.youtubelite

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.settings.domain.SettingsPage
import com.hhst.youtubelite.settings.presentation.RadioDialog
import com.hhst.youtubelite.settings.presentation.SettingsScreen

/** Settings with a mix of on and off switches, so the toggle look is pinned. */
@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 844)
@Composable
fun SettingsScreenshot() = ScreenshotHost {
    var flip = false
    SettingsScreen(
        page = SettingsPage.Home,
        preferences = object : AbstractMap<String, Boolean>() {
            override val entries: Set<Map.Entry<String, Boolean>> = emptySet()
            override fun get(key: String): Boolean { flip = !flip; return flip }
            override fun containsKey(key: String) = true
        },
        notificationsEnabled = true,
        onNavigate = {}, onToggle = { _, _ -> }, onAbout = {}, onOpenNotificationSettings = {}, onBack = {},
    )
}

@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 500)
@Composable
fun SettingsChoiceScreenshot() = ScreenshotHost {
    RadioDialog("Theme", listOf("System" to false, "Dark" to true, "Light" to false, "Black" to false), "theme", {}, {})
}
