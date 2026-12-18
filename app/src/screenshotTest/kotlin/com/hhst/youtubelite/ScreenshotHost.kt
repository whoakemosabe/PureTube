package com.hhst.youtubelite

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.hhst.youtubelite.core.HapticsController
import com.hhst.youtubelite.extension.ExtensionManager
import com.hhst.youtubelite.extension.PrefStore
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

/** Screens reach a few app services through Koin; screenshots get in-memory stand-ins, no network. */
@Composable
fun ScreenshotHost(content: @Composable () -> Unit) {
    start(LocalContext.current)
    content()
}

private fun start(context: Context): Unit = synchronized(GlobalContext) {
    if (GlobalContext.getOrNull() != null) return
    startKoin {
        modules(module {
            single<PrefStore> { MemoryPrefs() }
            single { ExtensionManager(get()) }
            single { HapticsController(context, get()) }
        })
    }
    Unit
}

private class MemoryPrefs : PrefStore {
    private val values = mutableMapOf<String, Any>()
    override fun contains(key: String) = key in values
    override fun getBool(key: String, default: Boolean) = values[key] as? Boolean ?: default
    override fun putBool(key: String, value: Boolean) { values[key] = value }
    override fun getLong(key: String, default: Long) = values[key] as? Long ?: default
    override fun putLong(key: String, value: Long) { values[key] = value }
    override fun getString(key: String, default: String) = values[key] as? String ?: default
    override fun putString(key: String, value: String) { values[key] = value }
}
