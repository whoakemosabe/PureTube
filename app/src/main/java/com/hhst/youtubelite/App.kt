package com.hhst.youtubelite

import android.app.Application
import android.webkit.WebSettings
import androidx.work.Configuration
import androidx.work.WorkManager
import com.hhst.youtubelite.core.Constants
import com.hhst.youtubelite.di.appModule
import com.hhst.youtubelite.diagnostics.AppLog
import com.hhst.youtubelite.downloader.engine.DownloadNetworkRestore
import com.hhst.youtubelite.downloader.engine.DownloadStartupReconciler
import com.hhst.youtubelite.downloader.engine.KoinDownloadWorkerFactory
import com.hhst.youtubelite.downloader.engine.DownloadNotificationWatcher
import com.hhst.youtubelite.extractor.EjsRuntimeProcess
import com.hhst.youtubelite.extractor.Promise
import com.hhst.youtubelite.player.datasource.PlayerDataSource
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.android.ext.koin.androidLogger
import org.koin.core.context.startKoin
import org.koin.core.logger.Level

/** Lightweight process entry. Playback/download startup is explicitly opt-in. */
class App : Application(), Configuration.Provider {

    @Volatile var mediaRuntimeStarted = false
        private set

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().setWorkerFactory(KoinDownloadWorkerFactory()).build()

    override fun onCreate() {
        super.onCreate()
        AppLog.initialize(this)
        if (EjsRuntimeProcess.initialize(this)) return
        com.hhst.youtubelite.core.YoutubeThumbnail.initialize(this)
        // Restore only for this exact WebView and OS build. Playback need not initialize
        // Chromium on the main thread just to read the same User-Agent on every cold open.
        userAgentStamp()?.let { stamp ->
            getSharedPreferences("webview-runtime", MODE_PRIVATE).let { saved ->
                if (saved.getString("stamp", null) == stamp) {
                    Constants.genuineUserAgent = saved.getString("user-agent", "").orEmpty()
                }
            }
        }
        com.hhst.youtubelite.data.media.MediaSession.initialize(com.hhst.youtubelite.data.media.PreferencesAuthStore(this)) {
            get<com.hhst.youtubelite.extension.ExtensionManager>()
                .isEnabled(com.hhst.youtubelite.extension.PreferenceKeys.PRIVATE_BROWSING)
        }
        startKoin {
            androidLogger(Level.ERROR)
            androidContext(this@App)
            modules(appModule)
        }
        // Home card warm-up still prepares the web fallback while browsing. A direct VOD
        // cold-open must not start an unused JS runtime alongside its first media requests.
        registerActivityLifecycleCallbacks(com.hhst.youtubelite.player.PlaybackLifecycle())
        registerActivityLifecycleCallbacks(com.hhst.youtubelite.ui.ThumbRetry)
        // HTTP/3 for media reads; the engine itself is built on the first video read.
        com.hhst.youtubelite.player.datasource.QuicMedia.install(this) {
            get<com.hhst.youtubelite.extension.ExtensionManager>()
                .isEnabled(com.hhst.youtubelite.extension.PreferenceKeys.FAST_CONNECTION)
        }
        // Publish the persisted appearance before the first activity composes.
        get<com.hhst.youtubelite.extension.ExtensionManager>().let { prefs ->
            com.hhst.youtubelite.ui.theme.AppAppearance.update(prefs.themeMode())
            com.hhst.youtubelite.ui.theme.AppAppearance.updateAccent(prefs.accentColor())
        }
        // Off the main thread: schedules the 6-hourly release check and asks GitHub if due.
        com.hhst.youtubelite.update.UpdateWatch.start(this)
    }

    @Synchronized fun startMediaRuntime() {
        if (mediaRuntimeStarted) return
        if (Constants.genuineUserAgent.isBlank()) {
            Constants.genuineUserAgent = WebSettings.getDefaultUserAgent(this)
            userAgentStamp()?.let { stamp ->
                getSharedPreferences("webview-runtime", MODE_PRIVATE).edit()
                    .putString("stamp", stamp).putString("user-agent", Constants.genuineUserAgent).apply()
            }
        }
        com.hhst.youtubelite.core.PreferenceStore.app(this).let { kv ->
            if (!kv.getBool("youtube-engine-v1-migrated", false)) {
                kv.keys().filter { it.startsWith("extractor:stream:") || it == "extractor:client_order" }
                    .forEach(kv::remove)
                kv.putBool("youtube-engine-v1-migrated", true)
            }
        }
        WorkManager.getInstance(this)
        Promise.DEFAULT_SCOPE.launch {
            PlayerDataSource.precache(this@App)
        }
        // Housekeeping off the main thread: expired stream and metadata entries, and an
        // update APK that is already installed.
        Promise.DEFAULT_SCOPE.launch {
            runCatching {
                (get<com.hhst.youtubelite.core.JsonCache>() as? com.hhst.youtubelite.core.PreferenceJsonCache)?.let { cache ->
                    cache.migrateLegacy()
                    cache.sweepExpired()
                }
            }
            runCatching { com.hhst.youtubelite.update.Updater.cleanup(this@App) }
            runCatching { com.hhst.youtubelite.gallery.GalleryImages.clean(this@App) }
            runCatching { sweepCacheLeftovers() }
        }
        Promise.DEFAULT_SCOPE.launch {
            get<DownloadStartupReconciler>().reconcile()
        }
        get<DownloadNotificationWatcher>().start()
        DownloadNetworkRestore.start(this)
        mediaRuntimeStarted = true
    }

    /**
     * Temp files a killed process never got to delete: script files from a solver run cut
     * short (a few MB each on a TV low on memory) and download-sheet hand-offs.
     */
    private fun sweepCacheLeftovers() {
        val now = System.currentTimeMillis()
        cacheDir.listFiles().orEmpty().forEach { file ->
            val age = now - file.lastModified()
            val stale = when {
                file.name.startsWith("ejs-") && file.name.endsWith(".js") -> age > 60 * 60 * 1000L
                file.name.startsWith("download-snapshot-") -> age > 24 * 60 * 60 * 1000L
                else -> false
            }
            if (stale && file.isFile) file.delete()
        }
    }

    private fun userAgentStamp(): String? = runCatching {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.O) return@runCatching null
        val provider = android.webkit.WebView.getCurrentWebViewPackage() ?: return@runCatching null
        "${provider.packageName}:${androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(provider)}:${android.os.Build.FINGERPRINT}"
    }.getOrNull()
}
