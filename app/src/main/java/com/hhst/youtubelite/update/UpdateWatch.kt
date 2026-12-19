package com.hhst.youtubelite.update

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.hhst.youtubelite.R
import com.hhst.youtubelite.ui.about.AboutActivity
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Where the one-tap update is, as shown in About → Check for updates. */
sealed class UpdateUi {
    data object Idle : UpdateUi()
    data object Checking : UpdateUi()
    data class UpToDate(val version: String) : UpdateUi()
    /** Found a newer version; waiting for "Download" (the What's new window asks first). */
    data class Available(val release: Updater.Release) : UpdateUi()
    data class Downloading(val release: Updater.Release) : UpdateUi()
    data class Ready(val file: File, val release: Updater.Release, val note: String? = null) : UpdateUi()
    data class Error(val message: String) : UpdateUi()
}

/**
 * Notices new releases on its own, like Dropi: a background check runs every 15 minutes
 * (Android's shortest) and posts one notification per version; Home and the TV ask each time
 * they come to the front and every 2 minutes while they stay there. Each ask first reads
 * which tag github.com's latest-release link points to (a cheap redirect, outside the API's
 * 60-an-hour limit) and only asks the API when the tag changed. The notification opens About,
 * where the What's new window downloads (with progress) and then installs.
 */
object UpdateWatch {
    private const val BACKGROUND_EVERY = 14 * 60_000L
    private const val OPEN_EVERY = 30_000L
    /** How often Home and the TV look again while they stay on screen. */
    const val WHILE_SHOWN_EVERY = 2 * 60_000L
    /** The first channel was silent (low importance), and a channel's importance can't be raised later. */
    private const val CHANNEL = "updates_alert"
    private const val OLD_CHANNEL = "updates"
    private const val NOTIFICATION_ID = 4_0_1
    private const val WORK = "puretube-update-check"
    const val EXTRA_OPEN = "puretube.open_update"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /**
     * Checks and downloads the user starts run here, not in the screen's scope: leaving About
     * or scrolling the Home banner away used to cancel them midway, which left the state
     * stuck on Checking or Downloading with nothing running.
     */
    private val work by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    /** Seams for tests; the real ones talk to GitHub. */
    internal var checker: suspend (Context) -> Updater.Check = { Updater.check(it) }
    /** The latest release's tag from github.com's redirect, or null when it can't be read. */
    internal var latestTag: suspend (Context) -> String? = { Updater.latestTag() }
    internal var downloader: suspend (Context, Updater.Release, (Float) -> Unit) -> File =
        { c, r, p -> Updater.download(c, r, p) }

    var ui by mutableStateOf<UpdateUi>(UpdateUi.Idle)
    var progress by mutableFloatStateOf(0f)
    /** The newer version a check found, for the banner at the top of Home (as in Dropi). */
    var waitingVersion by mutableStateOf<String?>(null)
        private set
    /** The version whose banner the user closed with ×; it comes back for the next one. */
    var bannerHidden by mutableStateOf<String?>(null)
        private set

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("puretube_updates", Context.MODE_PRIVATE)

    /** Called once per app start: schedules the background check and asks GitHub if due. */
    fun start(context: Context) {
        val app = context.applicationContext
        waitingVersion = waiting(app)
        bannerHidden = prefs(app).getString("banner_hidden", null)
        scope.launch {
            runCatching { schedule(app) }
            runCatching { checkAndNotify(app, background = false) }
        }
    }

    /** The newer version waiting, if any. */
    fun waiting(context: Context): String? {
        val v = prefs(context).getString("available", "").orEmpty()
        return v.takeIf { it.isNotBlank() && Updater.isNewer(it, Updater.installedVersion(context)) }
    }

    private fun remember(context: Context, release: Updater.Release?) {
        prefs(context).edit().putString("available", release?.version.orEmpty()).apply()
        waitingVersion = release?.version?.takeIf { Updater.isNewer(it, Updater.installedVersion(context)) }
    }

    fun hideBanner(context: Context, version: String) {
        bannerHidden = version
        prefs(context).edit().putString("banner_hidden", version).apply()
    }

    /** Brings back a banner closed with ×, as when the user asks to check again. */
    fun showBanner(context: Context) {
        bannerHidden = null
        prefs(context).edit().remove("banner_hidden").apply()
    }

    /** Home's What's new window, opened from the banner. */
    var whatsNewOpen by mutableStateOf(false)

    /**
     * A tap on the banner opens the What's new window with the changelog, Download and its
     * progress bar. A background check only knew the version, so it asks GitHub first.
     */
    fun bannerTap(context: Context) {
        val app = context.applicationContext
        whatsNewOpen = true
        if (ui is UpdateUi.Available || ui is UpdateUi.Downloading || ui is UpdateUi.Ready) return
        work.launch {
            runCheck(app)
            // Up to date or offline: nothing to show; the banner carries the error line.
            if (ui !is UpdateUi.Available) whatsNewOpen = false
        }
    }

    /**
     * The bar's Update button: downloads right away, with the progress in the bar itself, then
     * Install. A background check only knew the version, so it asks GitHub for the file first.
     */
    fun updateNow(context: Context) {
        val app = context.applicationContext
        when (ui) {
            is UpdateUi.Available, is UpdateUi.Ready -> tap(app)
            is UpdateUi.Downloading, UpdateUi.Checking -> {}
            else -> work.launch {
                runCheck(app)
                if (ui is UpdateUi.Available) tap(app)
            }
        }
    }

    /** Asks GitHub if it's been long enough (or [force]); returns the release waiting. */
    private suspend fun check(context: Context, background: Boolean, force: Boolean = false): Updater.Release? {
        val p = prefs(context)
        val now = System.currentTimeMillis()
        if (!force && !checkDue(now, p.getLong("last_check", 0L), background)) return null
        val tag = runCatching { latestTag(context) }.getOrNull()
        // Same release as last time: nothing new, and no API request spent finding that out.
        if (!force && unchanged(tag, p.getString("latest_tag", null))) {
            p.edit().putLong("last_check", now).apply()
            return null
        }
        return when (val r = checker(context)) {
            // Only an answer counts as checked: a failed ask (offline, GitHub busy) tries again next time.
            is Updater.Check.Available -> r.release.also { answered(p, now, tag); remember(context, it) }
            Updater.Check.UpToDate -> null.also { answered(p, now, tag); remember(context, null) }
            is Updater.Check.Failed -> null
        }
    }

    private fun answered(p: android.content.SharedPreferences, now: Long, tag: String?) {
        p.edit().putLong("last_check", now).putString("latest_tag", tag).apply()
    }

    /** True when the redirect names the release the API already answered about. */
    internal fun unchanged(tag: String?, answeredTag: String?): Boolean = tag != null && tag == answeredTag

    internal fun checkDue(now: Long, lastAnswered: Long, background: Boolean): Boolean =
        now - lastAnswered >= if (background) BACKGROUND_EVERY else OPEN_EVERY

    /** Home or the TV in front: look again every [WHILE_SHOWN_EVERY] until it leaves. */
    suspend fun watchWhileShown(context: Context) {
        while (true) {
            kotlinx.coroutines.delay(WHILE_SHOWN_EVERY)
            onHomeShown(context)
        }
    }

    private val homeCheckRunning = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Home coming to the front asks GitHub if due. App start alone was not enough: background
     * play keeps the process alive for days, so a release after the last start never showed.
     */
    fun onHomeShown(context: Context) {
        val app = context.applicationContext
        if (!homeCheckRunning.compareAndSet(false, true)) return
        scope.launch {
            try { runCatching { checkAndNotify(app, background = false) } } finally { homeCheckRunning.set(false) }
        }
    }

    /** Checks, and posts one notification per new version. */
    suspend fun checkAndNotify(context: Context, background: Boolean) {
        val release = check(context, background) ?: return
        val p = prefs(context)
        if (p.getString("notified", "") == release.version) return
        p.edit().putString("notified", release.version).apply()
        post(context, release.version)
    }

    /** About → Check for updates: only checks. A newer version opens the What's new window. */
    fun checkOnly(context: Context) {
        val app = context.applicationContext
        work.launch { runCheck(app) }
    }

    private suspend fun runCheck(context: Context) {
        if (ui is UpdateUi.Checking || ui is UpdateUi.Downloading) return
        ui = UpdateUi.Checking
        ui = when (val r = runCatching { checker(context) }.getOrElse { Updater.Check.Failed("Couldn't reach GitHub. Try again.") }) {
            is Updater.Check.Available -> {
                remember(context, r.release)
                UpdateUi.Available(r.release)
            }
            Updater.Check.UpToDate -> {
                remember(context, null)
                UpdateUi.UpToDate(Updater.installedVersion(context))
            }
            is Updater.Check.Failed -> UpdateUi.Error(r.message)
        }
    }

    /** "Not now" in the What's new window: back to idle; the notification still offers it. */
    fun notNow() {
        whatsNewOpen = false
        if (ui is UpdateUi.Available || ui is UpdateUi.Ready || ui is UpdateUi.Error) ui = UpdateUi.Idle
    }

    private suspend fun download(context: Context, release: Updater.Release) {
        ui = UpdateUi.Downloading(release)
        progress = 0f
        ui = try {
            UpdateUi.Ready(downloader(context, release) { progress = it }, release)
        } catch (e: Exception) {
            UpdateUi.Error("Download failed. Tap Check for updates to try again.")
        }
    }

    /** The window's main button: Download when available, Install once downloaded. */
    fun tap(context: Context) {
        val app = context.applicationContext
        when (val st = ui) {
            is UpdateUi.Available -> work.launch { download(app, st.release) }
            is UpdateUi.Ready -> if (!Updater.install(app, st.file)) {
                ui = st.copy(note = "Allow PureTube to install updates, then tap Install again.")
            }
            else -> {}
        }
    }

    private fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(15, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        // UPDATE, not KEEP: phones that already have the old 6-hour check move to 15 minutes.
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    private fun post(context: Context, version: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.deleteNotificationChannel(OLD_CHANNEL)
            if (manager?.getNotificationChannel(CHANNEL) == null) {
                manager?.createNotificationChannel(
                    NotificationChannel(CHANNEL, "App updates", NotificationManager.IMPORTANCE_DEFAULT)
                        .apply { description = "When a new PureTube version is out" })
            }
        }
        val open = PendingIntent.getActivity(context, 0,
            Intent(context, AboutActivity::class.java).putExtra(EXTRA_OPEN, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("PureTube $version is available")
            .setContentText("Tap to see what's new and update.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, n) }
    }
}

class UpdateCheckWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runCatching { UpdateWatch.checkAndNotify(applicationContext, background = true) }
        return Result.success()
    }
}
