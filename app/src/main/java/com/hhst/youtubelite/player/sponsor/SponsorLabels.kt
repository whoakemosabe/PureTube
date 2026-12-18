package com.hhst.youtubelite.player.sponsor

import com.hhst.youtubelite.ui.design.sharedState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hhst.youtubelite.extension.ExtensionManager
import com.hhst.youtubelite.extension.PreferenceKeys
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.OkHttpClient
import okhttp3.Request
import org.koin.java.KoinJavaComponent.get

/**
 * SponsorBlock "whole video" labels: a video that is entirely a sponsor, self promotion or
 * exclusive access gets a badge on its thumbnail. Like the segment fetch, only the first
 * 4 hex chars of the ID's SHA-256 leave the app; one reply covers every video in that bucket,
 * so it is cached by bucket.
 */
class SponsorLabels(
    private val http: OkHttpClient,
    private val prefs: ExtensionManager,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(2)),
    private val url: String = LABELS_URL,
) {
    private val enabledFlow = MutableStateFlow(prefs.isEnabled(PreferenceKeys.SPONSOR_LABELS))
    val enabled: StateFlow<Boolean> = enabledFlow.asStateFlow()

    init {
        prefs.addOnChangedListener { key ->
            if (key == "*" || key == PreferenceKeys.SPONSOR_LABELS) enabledFlow.value = prefs.isEnabled(PreferenceKeys.SPONSOR_LABELS)
        }
    }

    private class Bucket(val labels: Map<String, String>, val at: Long, val ttlMs: Long)

    private val buckets = ConcurrentHashMap<String, Bucket>()
    private val inFlight = ConcurrentHashMap<String, Deferred<Bucket>>()
    private val requests = Semaphore(2)

    /** The label category ("sponsor", "selfpromo", "exclusive_access") or null. Never throws. */
    suspend fun label(videoId: String): String? {
        // Data saver: a label is a nicety, and each one is a request.
        if (videoId.isBlank() || !enabledFlow.value || prefs.isEnabled(PreferenceKeys.DATA_SAVER)) return null
        val prefix = prefix(videoId)
        val now = System.currentTimeMillis()
        buckets[prefix]?.takeIf { now - it.at < it.ttlMs }?.let { return it.labels[videoId] }
        val pending = synchronized(inFlight) {
            inFlight[prefix] ?: scope.async(start = CoroutineStart.LAZY) { requests.withPermit { fetch(prefix) } }.also { job ->
                inFlight[prefix] = job
                job.invokeOnCompletion { synchronized(inFlight) { inFlight.remove(prefix, job) } }
            }
        }
        pending.start()
        val bucket = try {
            pending.await()
        } catch (cancelled: CancellationException) {
            // The card left the screen (or the shared fetch was cancelled): no label, and the caller stops too.
            currentCoroutineContext().ensureActive()
            null
        }
        return bucket?.labels?.get(videoId)?.takeIf { enabledFlow.value }
    }

    private fun fetch(prefix: String): Bucket {
        val bucket = try {
            http.newCall(Request.Builder().url("$url/$prefix").build()).execute().use { response ->
                when (response.code) {
                    200 -> Bucket(parse(response.body?.string().orEmpty()), System.currentTimeMillis(), HIT_TTL_MS)
                    404 -> Bucket(emptyMap(), System.currentTimeMillis(), HIT_TTL_MS)
                    else -> throw IOException("labels HTTP ${response.code}")
                }
            }
        } catch (failure: Exception) {
            Bucket(emptyMap(), System.currentTimeMillis(), FAILURE_TTL_MS)
        }
        if (buckets.size > MAX_BUCKETS) buckets.clear()
        buckets[prefix] = bucket
        return bucket
    }

    fun clear() = buckets.clear()

    companion object {
        const val LABELS_URL = "https://sponsor.ajay.app/api/videoLabels"
        private const val HIT_TTL_MS = 6 * 60 * 60 * 1000L
        private const val FAILURE_TTL_MS = 5 * 60 * 1000L
        private const val MAX_BUCKETS = 2000
        private val KNOWN = setOf("sponsor", "selfpromo", "exclusive_access")
        private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

        /** `[{"videoID":"…","segments":[{"category":"sponsor"}]}]` to video id -> category. */
        fun parse(body: String): Map<String, String> = runCatching {
            json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Entry.serializer()), body)
                .mapNotNull { entry ->
                    val category = entry.segments.map { it.category }.firstOrNull { it in KNOWN }
                    if (entry.videoID.isBlank() || category == null) null else entry.videoID to category
                }.toMap()
        }.getOrDefault(emptyMap())

        fun text(category: String): String = when (category) {
            "sponsor" -> "Sponsored"
            "selfpromo" -> "Self promotion"
            else -> "Exclusive access"
        }

        fun prefix(videoId: String): String =
            MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray())
                .joinToString("") { "%02x".format(it) }.substring(0, 4)
    }

    @kotlinx.serialization.Serializable
    private data class Entry(val videoID: String = "", val segments: List<Segment> = emptyList())

    @kotlinx.serialization.Serializable
    private data class Segment(val category: String = "")
}

/** The whole-video label for [videoId] when the setting is on, else null. */
@Composable
fun rememberSponsorLabel(videoId: String?): String? {
    // Previews and screenshot tests have no app services or network.
    if (videoId.isNullOrBlank() || androidx.compose.ui.platform.LocalInspectionMode.current) return null
    val service = remember { get<SponsorLabels>(SponsorLabels::class.java) }
    val enabled by service.enabled.sharedState()
    if (!enabled) return null
    var label by remember(videoId) { mutableStateOf<String?>(null) }
    LaunchedEffect(videoId) { label = service.label(videoId) }
    return label
}

/** A small yellow-green tag, the colour SponsorBlock uses for sponsors. */
@Composable
fun SponsorLabelBadge(category: String, modifier: Modifier = Modifier, tv: Boolean = false) {
    Text(
        SponsorLabels.text(category),
        fontSize = if (tv) 13.sp else 11.sp,
        fontWeight = FontWeight.Medium,
        color = if (category == "exclusive_access") Color.White else Color.Black,
        modifier = modifier
            .padding(if (tv) 8.dp else 6.dp)
            .background(if (category == "sponsor") Color(0xFF00D400) else if (category == "selfpromo") Color(0xFFFFFF00) else Color(0xFF008A5C), RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
