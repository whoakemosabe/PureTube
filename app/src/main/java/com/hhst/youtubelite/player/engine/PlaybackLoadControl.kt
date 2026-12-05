package com.hhst.youtubelite.player.engine

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl

/** Bound compressed samples too: a 50 s high-bitrate buffer can exhaust a 256 MB heap. */
internal fun mediaBufferBudgetBytes(maxHeapBytes: Long): Int =
    (maxHeapBytes / 8).coerceIn(16L * 1024 * 1024, 64L * 1024 * 1024).toInt()

/** Keep the time windows, but let the byte budget stop high-bitrate read-ahead. */
@UnstableApi
internal fun defaultLoadControl(television: Boolean = false): DefaultLoadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMs(50_000, 60_000,
        // A TV on Wi-Fi: a little more before starting avoids a stall right after it, and
        // catching up after one waits less.
        if (television) TV_START_BUFFER_MS else 500,
        if (television) TV_REBUFFER_MS else 4_000)
    .setTargetBufferBytes(mediaBufferBudgetBytes(Runtime.getRuntime().maxMemory()))
    .setPrioritizeTimeOverSizeThresholds(false)
    // On a TV, the last 15 s stay in memory, so a 10 s rewind plays without fetching again.
    .apply { if (television) setBackBuffer(TV_BACK_BUFFER_MS, true) }
    .build()

private const val TV_START_BUFFER_MS = 1_500
private const val TV_REBUFFER_MS = 2_500
private const val TV_BACK_BUFFER_MS = 15_000
