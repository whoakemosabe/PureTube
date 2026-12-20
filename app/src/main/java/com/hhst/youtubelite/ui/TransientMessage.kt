package com.hhst.youtubelite.ui

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.Gravity
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

private const val MESSAGE_TAG = "transient-message"
private const val SLAB_FILL = 0xF217191B.toInt()
private const val SLAB_EDGE = 0x1FFFFFFF
private const val SLIDE_IN_MS = 180L
private const val SLIDE_OUT_MS = 120L

fun Activity.showMessage(text: CharSequence) {
    runOnUiThread {
        if (isFinishing || isDestroyed) return@runOnUiThread
        val root = window.decorView as? ViewGroup ?: return@runOnUiThread
        dismissMessage()
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        val tv = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_TYPE_MASK) ==
            android.content.res.Configuration.UI_MODE_TYPE_TELEVISION
        // A slab like the player's dock: near-black, squared 12 dp corners, a hairline edge.
        val message = TextView(this).apply {
            tag = MESSAGE_TAG
            this.text = text
            textSize = if (tv) 18f else 15f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            setTextColor(Color.WHITE)
            maxLines = 3
            maxWidth = minOf(dp(if (tv) 720 else 560), resources.displayMetrics.widthPixels - dp(32))
            minWidth = minOf(dp(if (tv) 320 else 200), resources.displayMetrics.widthPixels - dp(32))
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(if (tv) 24 else 18), dp(if (tv) 16 else 13), dp(if (tv) 24 else 18), dp(if (tv) 16 else 13))
            background = GradientDrawable().apply {
                setColor(SLAB_FILL)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1).coerceAtLeast(1), SLAB_EDGE)
            }
            elevation = dp(6).toFloat()
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_YES
            accessibilityLiveRegion = android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val insets = ViewCompat.getRootWindowInsets(root)
            ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.ime())
        root.addView(message, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL,
        ).apply { bottomMargin = (insets?.bottom ?: 0) + dp(if (tv) 56 else 76) })
        // Slides up into place, and back down as it goes.
        val animate = android.provider.Settings.Global.getFloat(contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
        if (animate) {
            message.alpha = 0f
            message.translationY = dp(24).toFloat()
            message.animate().alpha(1f).translationY(0f).setDuration(SLIDE_IN_MS)
                .setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
        }
        val accessibility = getSystemService(AccessibilityManager::class.java)
        val timeout = if (Build.VERSION.SDK_INT >= 29) {
            accessibility?.getRecommendedTimeoutMillis(3_000, AccessibilityManager.FLAG_CONTENT_TEXT) ?: 3_000
        } else 3_000
        val drop = Runnable { (message.parent as? ViewGroup)?.removeView(message) }
        val remove = Runnable {
            if (!animate) drop.run()
            else message.animate().alpha(0f).translationY(dp(12).toFloat()).setDuration(SLIDE_OUT_MS)
                .setInterpolator(android.view.animation.AccelerateInterpolator()).withEndAction(drop).start()
        }
        message.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: android.view.View) = Unit
            override fun onViewDetachedFromWindow(view: android.view.View) {
                view.removeCallbacks(remove)
                view.animate().cancel()
            }
        })
        message.postDelayed(remove, timeout.toLong())
    }
}

internal fun Activity.dismissMessage() {
    val root = window.decorView as? ViewGroup ?: return
    root.findViewWithTag<android.view.View>(MESSAGE_TAG)?.let { (it.parent as? ViewGroup)?.removeView(it) }
}

/**
 * The same slab from anywhere that has a [Context]: an activity's window when there is one,
 * a plain toast only where there is none (a service).
 */
fun android.content.Context.showMessage(text: CharSequence) {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is Activity) { c.showMessage(text); return }
        c = c.baseContext
    }
    android.widget.Toast.makeText(this, text, android.widget.Toast.LENGTH_SHORT).show()
}

fun android.content.Context.showMessage(@androidx.annotation.StringRes text: Int) = showMessage(getString(text))
