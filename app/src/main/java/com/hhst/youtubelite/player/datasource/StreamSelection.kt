package com.hhst.youtubelite.player.datasource

import com.hhst.youtubelite.extractor.Format

object StreamSelection {

    /** Nearest lower height to [preferredQuality], then smallest step up; null/invalid selects the highest. */
    fun selectVideo(formats: List<Format>, preferredQuality: String?): Format? {
        val best = filterBest(formats)
        return selectVideoQuality(best, preferredQuality, { it.height }, { it.fps })
            ?: best.firstOrNull() // Missing dimensions alone do not make a stream unplayable.
    }

    internal fun <T> selectVideoQuality(
        candidates: List<T>, preferredQuality: String?, height: (T) -> Int, fps: (T) -> Int,
    ): T? {
        val sorted = candidates.filter { height(it) > 0 }
            .sortedWith(compareByDescending<T>(height).thenByDescending(fps))
        val target = preferredQuality?.let(::parseHeight) ?: 0
        if (target <= 0) return sorted.firstOrNull()
        val chosenHeight = sorted.firstOrNull { height(it) <= target }?.let(height)
            ?: sorted.lastOrNull()?.let(height) ?: return null
        val atHeight = sorted.filter { height(it) == chosenHeight }
        val targetFps = preferredQuality?.let(::parseFps) ?: 0
        return atHeight.firstOrNull { targetFps > 0 && fps(it) == targetFps } ?: atHeight.firstOrNull()
    }

    fun audioCandidates(formats: List<Format>, preferredKey: String? = null): List<Format> {
        val matching = if (preferredKey.isNullOrBlank()) formats
        else AudioTrackIdentity.matchingFormats(formats, preferredKey)
        return matching.filter(AudioTrackIdentity::isOriginal).ifEmpty {
            matching.filter { it.audioTrackType.equals("default", ignoreCase = true) }.ifEmpty { matching }
        }
    }

    fun selectAudio(formats: List<Format>, preferredKey: String? = null): Format? =
        bestAudio(audioCandidates(formats, preferredKey))

    /**
     * Highest-bitrate audio among the codecs every Android device decodes (Opus, AAC).
     * TV clients can also offer AC-3, E-AC-3 or IAMF at a higher bitrate; a box that can
     * neither decode nor pass those through fails the whole video, so they are used only
     * when nothing else is offered.
     */
    fun bestAudio(formats: List<Format>): Format? =
        formats.filter(::isCommonAudio).ifEmpty { formats }.maxByOrNull { it.bitrate }

    fun isCommonAudio(format: Format): Boolean {
        val codec = format.codec?.lowercase() ?: return format.mimeType.contains("mp4") || format.mimeType.contains("webm")
        return codec.startsWith("opus") || codec.startsWith("mp4a") || codec.startsWith("aac") || codec.startsWith("vorbis")
    }

    /**
     * The Auto-quality ladder for one adaptive manifest. [filterBest] picks the best codec
     * per height, which on most 1440p/4K videos gives H.264 (mp4) up to 1080p and VP9 (webm)
     * above it. The manifest puts each container in its own set and the player only adapts
     * within one set, so a 4K screen that picked the VP9 set could only switch between
     * 1440p and 2160p and stalled whenever Wi-Fi dipped. When the top rung's codec also
     * covers the low heights, the ladder is that codec's alone, from top to bottom.
     */
    fun adaptiveLadder(formats: List<Format>): List<Format> {
        val best = filterBest(formats)
        val top = best.firstOrNull() ?: return best
        val family = codecPriority(top.codec)
        if (best.all { codecPriority(it.codec) == family }) return best
        val ladder = filterBest(formats.filter { codecPriority(it.codec) == family })
        val lowest = ladder.lastOrNull()?.height ?: return best
        return if (lowest in 1..LADDER_FLOOR_HEIGHT) ladder else best
    }

    /** A single-codec ladder must reach at least this low to replace a mixed one. */
    private const val LADDER_FLOOR_HEIGHT = 480

    /**
     * Codec family a decoder failure names, as matched by [codecPriority]: "video/x-vnd.on2.vp9"
     * and "vp09.00.40.08" both give the VP9 family. Null for anything unrecognised.
     */
    fun failedFamily(sampleMime: String?, codecs: String?): Int? {
        codecs?.let(::codecPriority)?.takeIf { it > 0 }?.let { return it }
        val mime = sampleMime?.lowercase() ?: return null
        return when {
            mime.contains("avc") -> 4
            mime.contains("vp9") || mime.contains("vp8") -> 3
            mime.contains("hevc") -> 2
            mime.contains("av01") -> 1
            else -> null
        }
    }

    /**
     * Set where the screen shows HDR (a TV with an HDR picture): HDR streams then win
     * over SDR at every height. Elsewhere HDR streams are left out, because an SDR screen
     * shows them washed out, unless a video has nothing else.
     */
    @Volatile var preferHdr: Boolean = false

    /**
     * YouTube labels HDR streams "2160p60 HDR"; their codecs are VP9 profile 2
     * ("vp09.02...") or 10-bit AV1 ("av01.0.13M.10...").
     */
    fun isHdr(format: Format): Boolean {
        if (format.audioOnly) return false
        if (format.qualityLabel?.contains("HDR", ignoreCase = true) == true) return true
        val codec = format.codec?.lowercase() ?: return false
        if (codec.startsWith("vp09.02")) return true
        if (codec.startsWith("av01")) return codec.split('.').getOrNull(3)?.toIntOrNull()?.let { it >= 10 } == true
        return false
    }

    /** [hardwareAv1] false keeps AV1 last, for downloads that may be played on another device. */
    fun filterBest(formats: List<Format>, hardwareAv1: Boolean = preferHardwareAv1): List<Format> {
        if (formats.isEmpty()) return emptyList()
        val pool = if (preferHdr) formats else formats.filterNot(::isHdr).ifEmpty { formats }
        val best = LinkedHashMap<String, Format>()
        for (f in pool) {
            val key = "${f.height}#${f.fps}"
            val prev = best[key]
            if (prev == null || isBetter(f, prev, hardwareAv1)) best[key] = f
        }
        return best.values.sortedWith(
            compareByDescending<Format> { it.height }.thenByDescending { it.fps },
        )
    }

    internal fun isBetter(a: Format, b: Format, hardwareAv1: Boolean = preferHardwareAv1): Boolean {
        if (a.requestPlan == null && b.requestPlan == null) {
            val potA = hasPoToken(a)
            val potB = hasPoToken(b)
            if (potA != potB) return potA
        }
        if (preferHdr) {
            val hdrA = isHdr(a)
            if (hdrA != isHdr(b)) return hdrA
        }
        val pa = codecRank(a, hardwareAv1)
        val pb = codecRank(b, hardwareAv1)
        if (pa != pb) return pa > pb
        if (a.fps != b.fps) return a.fps > b.fps
        return a.bitrate > b.bitrate
    }

    /**
     * Playback-stable pool: decodable first, poToken first, then anything except
     * ANDROID_VR (pot-less ANDROID_VR 403s mid-stream — last resort only). Empty
     * when nothing is hardware-decodable so the caller fails fast into re-extract /
     * client exclusion instead of handing ExoPlayer an undecodable rep.
     */
    fun preferPlayable(formats: List<Format>, allowAndroidVr: Boolean = false): List<Format> {
        val decodable = formats.filter(CodecCapabilities::isDecodable)
        if (decodable.any { it.requestPlan != null }) return decodable.filter { it.requestPlan != null }
        val withPot = decodable.filter(::hasPoToken)
        if (withPot.isNotEmpty()) return withPot
        val stable = decodable.filter { !isAndroidVr(it) }
        if (stable.isNotEmpty()) return stable
        if (allowAndroidVr && decodable.isNotEmpty()) return decodable
        return emptyList()
    }

    fun hasPoToken(format: Format): Boolean {
        val url = format.url
        return "?pot=" in url || "&pot=" in url
    }

    fun isAndroidVr(format: Format): Boolean = streamingClient(format.url) == "ANDROID_VR"

    fun isMuxed(format: Format): Boolean = !format.videoOnly && !format.audioOnly

    /**
     * True when the format's minting client serves adaptive URLs without the ~64 s
     * read window pot-less IOS/ANDROID/WEB URLs are throttled by. As of 2026-08
     * VISIONOS is the only such client; ANDROID carries only the window-exempt
     * muxed itag 18.
     */
    fun isWindowExempt(format: Format): Boolean =
        streamingClient(format.url) == "VISIONOS" || hasPoToken(format)

    fun streamingClient(url: String): String? {
        val amp = url.indexOf("&c=")
        val q = url.indexOf("?c=")
        val start = when {
            amp >= 0 && (q < 0 || amp < q) -> amp + 3
            q >= 0 -> q + 3
            else -> return null
        }
        val end = url.indexOf('&', start).let { if (it < 0) url.length else it }
        return url.substring(start, end).ifEmpty { null }
    }

    /**
     * [codecPriority] for picking between formats of one height, except that AV1 comes
     * first when this device decodes it in hardware: it looks the same as VP9 or H.264
     * for roughly a fifth to a third less data. A software AV1 decoder never counts (see
     * [CodecCapabilities.isDecodable]), and a decoder failure still drops the AV1 family.
     */
    internal fun codecRank(format: Format, hardwareAv1: Boolean = preferHardwareAv1): Int {
        val priority = codecPriority(format.codec)
        if (priority != AV1_PRIORITY || !hardwareAv1) return priority
        return if (CodecCapabilities.isDecodable(format)) AV1_HARDWARE_RANK else priority
    }

    /** Off only in tests that pin the old codec order. */
    @Volatile var preferHardwareAv1: Boolean = true

    private const val AV1_PRIORITY = 1
    private const val AV1_HARDWARE_RANK = 5

    fun codecPriority(codec: String?): Int {
        val lower = codec?.lowercase() ?: return 0
        return when {
            lower.startsWith("avc") || lower.startsWith("h264") -> 4
            // VP9 arrives as "vp9" or RFC 6381 ("vp09.00.10.08" — no "vp9" substring).
            lower.startsWith("vp9") || lower.startsWith("vp09") || lower.contains("vp8") -> 3
            // HEVC arrives as h265/hevc or RFC 6381 ("hev1.1.6.L93").
            lower.contains("h265") || lower.contains("hevc") ||
                lower.startsWith("hvc1") || lower.startsWith("hev1") -> 2
            lower.contains("av01") || lower.contains("av1") -> 1
            else -> 0
        }
    }

    fun parseHeight(quality: String): Int {
        if (quality.equals("4K", ignoreCase = true)) return 2160
        val pIndex = quality.indexOf('p')
        if (pIndex > 0) {
            return quality.substring(0, pIndex).toIntOrNull() ?: 0
        }
        return quality.filter { it.isDigit() }.toIntOrNull() ?: 0
    }

    fun parseFps(quality: String): Int {
        val pIndex = quality.indexOf('p')
        if (pIndex < 0 || pIndex + 1 >= quality.length) return 0
        return quality.substring(pIndex + 1).toIntOrNull() ?: 0
    }
}
