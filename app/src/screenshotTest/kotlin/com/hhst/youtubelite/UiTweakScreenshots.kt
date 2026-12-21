package com.hhst.youtubelite

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.hhst.youtubelite.ui.about.UpdatePanel
import com.hhst.youtubelite.ui.about.updateCardState
import com.hhst.youtubelite.ui.design.AppIcon
import com.hhst.youtubelite.ui.design.AppTheme
import com.hhst.youtubelite.ui.design.Backdrop
import com.hhst.youtubelite.ui.design.DesignTokens
import com.hhst.youtubelite.ui.design.HoldMenu
import com.hhst.youtubelite.ui.design.HoldPreview
import com.hhst.youtubelite.ui.design.MenuSheetItem
import com.hhst.youtubelite.ui.design.SkeletonCards
import com.hhst.youtubelite.ui.design.softenFrame
import com.hhst.youtubelite.update.UpdateUi
import com.hhst.youtubelite.update.Updater

/** A blurred screen behind the menu, made from a sample picture the way the app makes it from the window. */
@Composable
internal fun sampleBackdrop(): Backdrop {
    val context = LocalContext.current
    val config = LocalConfiguration.current
    val density = LocalDensity.current.density
    val width = (config.screenWidthDp * density).toInt()
    val height = (config.screenHeightDp * density).toInt()
    val picture = BitmapFactory.decodeResource(context.resources, R.drawable.sample_bunny)
    val small = Bitmap.createScaledBitmap(picture, (width / 12).coerceAtLeast(1), (height / 12).coerceAtLeast(1), true)
        .copy(Bitmap.Config.ARGB_8888, true)
    softenFrame(small, radius = 2, passes = 2)
    return Backdrop(small.asImageBitmap(), width, height)
}

private val HoldItems = listOf(
    MenuSheetItem(AppIcon.ChannelGrid, "Open channel"),
    MenuSheetItem(AppIcon.QueueAdd, "Add to queue"),
    MenuSheetItem(AppIcon.Download, "Download"),
    MenuSheetItem(AppIcon.Clock, "Save to Watch later"),
    MenuSheetItem(AppIcon.Bookmark, "Save to playlist"),
    MenuSheetItem(AppIcon.Share, "Share"),
    MenuSheetItem(AppIcon.Check, "Mark as watched"),
    MenuSheetItem(AppIcon.Block, "Not interested"),
    MenuSheetItem(AppIcon.Close, "Don't recommend channel"),
)

private val SamplePreview = HoldPreview("v1", "Building a cabin in 30 days, from the first log to the roof",
    "Outdoor Boys · 4.2M views · 1mo ago", artwork = "bunny")

@Composable
private fun HoldMenuShot() = ScreenshotHost {
    Box(Modifier.fillMaxSize().background(DesignTokens.Background)) {
        HoldMenu(SamplePreview, HoldItems, {}, {}, presetBackdrop = sampleBackdrop())
    }
}

@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 844)
@Composable
fun HoldMenuPhoneScreenshot() = HoldMenuShot()

@PreviewTest
@Preview(name = "Phone sideways", widthDp = 844, heightDp = 390)
@Composable
fun HoldMenuSidewaysScreenshot() = HoldMenuShot()

@PreviewTest
@Preview(name = "Tablet", widthDp = 1280, heightDp = 800)
@Composable
fun HoldMenuTabletScreenshot() = HoldMenuShot()

private val Release = Updater.Release("1.1.60", "https://example.com/puretube.apk", 5_000_000, behind = 3, notes = listOf(
    "Hold a video for a big playing preview and its actions",
    "TV: the update panel matches the phone",
    "Fix the crash when casting a live stream",
    "Faster loading with card outlines",
    "Downloads keep their full names",
))

/** The panel as the app opens it, in the page's own theme: dark pages need light text. */
@Composable
private fun UpdatePanelShot(ui: UpdateUi, progress: Float = 0f) = ScreenshotHost {
    AppTheme {
        Box(Modifier.fillMaxSize().background(DesignTokens.Background)) {
            UpdatePanel(updateCardState(ui, progress)!!, {}, {})
        }
    }
}

@PreviewTest
@Preview(name = "Light", widthDp = 390, heightDp = 844)
@Preview(name = "Dark", widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Sideways", widthDp = 844, heightDp = 390, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun UpdateCardScreenshot() = UpdatePanelShot(UpdateUi.Available(Release))

@PreviewTest
@Preview(name = "Light", widthDp = 390, heightDp = 844)
@Preview(name = "Dark", widthDp = 390, heightDp = 844, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
fun UpdateCardDownloadingScreenshot() = UpdatePanelShot(UpdateUi.Downloading(Release), 0.42f)

@PreviewTest
@Preview(name = "Phone", widthDp = 390, heightDp = 640)
@Composable
fun LoadingOutlinesScreenshot() = ScreenshotHost {
    Column(Modifier.fillMaxSize().background(DesignTokens.Background).padding(top = 16.dp)) {
        SkeletonCards(2)
        SkeletonCards(2, wide = true, modifier = Modifier.padding(top = 24.dp))
    }
}
