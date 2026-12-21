package com.hhst.youtubelite.ui.about

import com.hhst.youtubelite.ui.showMessage

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.core.content.FileProvider
import com.hhst.youtubelite.R
import com.hhst.youtubelite.diagnostics.AppLog
import com.hhst.youtubelite.diagnostics.DiagnosticOutcome
import com.hhst.youtubelite.diagnostics.Documents
import com.hhst.youtubelite.extractor.Extractor
import com.hhst.youtubelite.extractor.MemCache
import com.hhst.youtubelite.ui.design.AppTheme
import com.hhst.youtubelite.update.UpdateUi
import com.hhst.youtubelite.update.UpdateWatch
import com.hhst.youtubelite.update.Updater
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.java.KoinJavaComponent.get

class AboutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState); enableEdgeToEdge(androidx.activity.SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        if (savedInstanceState == null) openUpdateFrom(intent)
        setContent { AppTheme { Box(Modifier.fillMaxSize()) {
            val scope = rememberCoroutineScope()
            var status by rememberSaveable { mutableStateOf("") }
            var pendingArchive by rememberSaveable { mutableStateOf<String?>(null) }
            var busy by remember { mutableStateOf(pendingArchive != null) }
            val saveLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.CreateDocument("application/zip"),
            ) { uri ->
                val archive = pendingArchive?.let(::File)
                pendingArchive = null
                val operation = AppLog.operation(AppLog.Category.STORAGE, "diagnostics_save")
                if (uri == null) {
                    operation.finish(DiagnosticOutcome.CANCELLED, "file_picker_cancelled")
                    busy = false
                    status = getString(R.string.about_save_cancelled)
                } else {
                    scope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                checkNotNull(archive) { "Missing diagnostic archive" }
                                Documents.save(archive) { contentResolver.openOutputStream(uri, "w") }
                            }
                        }
                        operation.finish(if (result.isSuccess) DiagnosticOutcome.SUCCESS else DiagnosticOutcome.FAILURE,
                            if (result.isSuccess) "diagnostics_saved" else "file_write_failed", result.exceptionOrNull())
                        status = getString(if (result.isSuccess) R.string.about_save_done else R.string.about_save_failed)
                        busy = false
                    }
                }
            }
            val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
            fun action(name: String, work: suspend () -> String) {
                if (busy) return
                busy = true; status = getString(R.string.about_working)
                scope.launch {
                    val operation = AppLog.operation(AppLog.Category.APP, name)
                    status = runCatching { work().also { operation.finish(DiagnosticOutcome.SUCCESS) } }.getOrElse {
                        operation.finish(if (it is CancellationException) DiagnosticOutcome.CANCELLED else DiagnosticOutcome.FAILURE, "operation_failed", it)
                        getString(R.string.about_operation_failed)
                    }
                    busy = false
                }
            }
            // Update progress shows in the same status line as the other About actions.
            val update = UpdateWatch.ui
            val updateStatus = when (update) {
                UpdateUi.Checking -> "Checking for updates…"
                is UpdateUi.UpToDate -> "PureTube is up to date (${update.version})"
                is UpdateUi.Downloading -> null // shown with its bar under Check for updates
                is UpdateUi.Ready -> "Update downloaded. Tap Install."
                is UpdateUi.Error -> update.message
                else -> null
            }
            UpdateDialog(update, UpdateWatch.progress,
                onMain = { UpdateWatch.tap(this@AboutActivity) },
                onDismiss = { UpdateWatch.notNow() })
            AboutScreen(applicationInfo.loadLabel(packageManager).toString(), version, { finish() },
                busy || update is UpdateUi.Checking || update is UpdateUi.Downloading, updateStatus ?: status,
                onSource = { openUrl(SOURCE) },
                onUpdate = { UpdateWatch.checkOnly(this@AboutActivity) },
                onRelease = { openUrl(Updater.RELEASES_URL) },
                updateProgress = UpdateWatch.progress.takeIf { update is UpdateUi.Downloading },
                onClear = { action("clear_cache") {
                    // clearCache removes HTTP cache only; cookies and WebStorage keep the account.
                    WebView(this@AboutActivity).let { it.clearCache(true); it.destroy() }
                    withContext(Dispatchers.IO) {
                        val repositories = get<com.hhst.youtubelite.data.media.ContentRepositories>(
                            com.hhst.youtubelite.data.media.ContentRepositories::class.java)
                        // Cache owners cleared individually; playback SimpleCache, downloads,
                        // local library, account and queue data are deliberately not
                        // touched: SimpleCache may be in use and the rest is user data.
                        com.hhst.youtubelite.core.YoutubeThumbnail.clearMemory()
                        get<com.hhst.youtubelite.dearrow.DeArrowService>(com.hhst.youtubelite.dearrow.DeArrowService::class.java).clear()
                        get<com.hhst.youtubelite.player.sponsor.SponsorLabels>(com.hhst.youtubelite.player.sponsor.SponsorLabels::class.java).clear()
                        repositories.avatars.clear()
                        repositories.watch.clearMemory()
                        repositories.snapshots?.clear()
                        get<MemCache>(MemCache::class.java).clear()
                        val kv = get<com.hhst.youtubelite.core.PreferenceStore>(com.hhst.youtubelite.core.PreferenceStore::class.java)
                        kv.keys().filter { it.startsWith("extractor:metadata:") || it.startsWith("extractor:stream:") || it.startsWith("extractor:segment:") }.forEach(kv::remove)
                        // Thumbnails through their live OkHttp cache; an update APK stays (it may be
                        // downloading now, and the next start removes it once installed).
                        com.hhst.youtubelite.core.YoutubeThumbnail.clearDisk()
                        listOf("gallery", "diagnostic-exports").forEach { File(cacheDir, it).deleteRecursively() }
                        // Stream and page data the player keeps per video, and the played video.
                        (get<com.hhst.youtubelite.core.JsonCache>(com.hhst.youtubelite.core.JsonCache::class.java)
                            as? com.hhst.youtubelite.core.PreferenceJsonCache)?.let { cache ->
                            cache.removeWhere(listOf("extractor:metadata:", "extractor:stream:", "extractor:segment:"))
                            cache.sweepExpired()
                        }
                        runCatching { com.hhst.youtubelite.player.datasource.PlayerDataSource.clearCache(this@AboutActivity) }
                        AppLog.event(AppLog.Category.STORAGE, "cache_cleared", mapOf(
                            "owners" to "image_memory,display_decoration,avatar_directory,page_snapshots,mem_cache,watch_cache,gallery_files"))
                    }
                    getString(R.string.about_cache_cleared)
                } },
                onExport = { action("export_share") {
                    val archive = withContext(Dispatchers.IO) {
                        AppLog.export(this@AboutActivity)
                    }
                    val uri = FileProvider.getUriForFile(this@AboutActivity, "$packageName.download.fileprovider", archive)
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"; putExtra(Intent.EXTRA_STREAM, uri)
                        clipData = ClipData.newRawUri("diagnostics", uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }, getString(R.string.about_export_logs)))
                    getString(R.string.about_export_ready)
                } },
                onSave = {
                    if (!busy) {
                        busy = true
                        status = getString(R.string.about_working)
                        scope.launch {
                            val result = runCatching {
                                withContext(Dispatchers.IO) { AppLog.export(this@AboutActivity) }
                            }
                            result.onSuccess { archive ->
                                pendingArchive = archive.absolutePath
                                runCatching { saveLauncher.launch(archive.name) }.onFailure { failure ->
                                    AppLog.event(AppLog.Category.STORAGE, "diagnostics_picker_failed", failure = failure)
                                    pendingArchive = null
                                    busy = false
                                    status = getString(R.string.about_save_failed)
                                }
                            }.onFailure { failure ->
                                AppLog.event(AppLog.Category.STORAGE, "diagnostics_export_failed", failure = failure)
                                busy = false
                                status = getString(R.string.about_save_failed)
                            }
                        }
                    }
                })
            com.hhst.youtubelite.ui.design.StatusBarScrim()
        } } }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openUpdateFrom(intent)
    }

    /** From the "new version" notification: check right away so the What's new window opens. */
    private fun openUpdateFrom(intent: Intent?) {
        if (intent?.getBooleanExtra(UpdateWatch.EXTRA_OPEN, false) != true) return
        intent.removeExtra(UpdateWatch.EXTRA_OPEN)
        UpdateWatch.checkOnly(this@AboutActivity)
    }

    private fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { this.showMessage(R.string.application_not_found) }
    }
    companion object { private const val SOURCE = Updater.REPO_URL }
}
