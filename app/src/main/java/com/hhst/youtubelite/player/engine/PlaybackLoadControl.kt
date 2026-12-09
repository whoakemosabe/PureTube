package com.hhst.youtubelite.player.engine

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl

/**
 * Bound compressed samples too: a 50 s high-bitrate buffer can exhaust a 256 MB heap.
 *
 * A TV gets a larger share (Matt, 2026-12-09: buffering on the TV). It plays 4K and HDR, at
 * 20 to 40 Mbit/s, and an eighth of a TV's small heap held only a few seconds of that, so any
 * dip in the Wi-Fi ran the buffer dry. A quarter of the heap, up to 96 MB, holds 20 s or more.
 */
internal fun mediaBufferBudgetBytes(maxHeapBytes: Long, television: Boolean = false): Int =
    if (television) (maxHeapBytes / 4).coerceIn(32L * MB, 96L * MB).toInt()
    else (maxHeapBytes / 8).coerceIn(16L * MB, 64L * MB).toInt()

/**
 * Keep the time windows, but let the byte budget stop high-bitrate read-ahead.
 *
 * No back buffer anywhere: kept samples count against the same byte budget, and on a TV
 * the 15 s kept for rewinds took most of it from the read-ahead. A rewind now fetches again.
 */
@UnstableApi
internal fun defaultLoadControl(television: Boolean = false): DefaultLoadControl = DefaultLoadControl.Builder()
    .setBufferDurationsMs(50_000, 60_000,
        // A TV on Wi-Fi: a little more before starting avoids a stall right after it, and
        // catching up after one waits less.
        if (television) TV_START_BUFFER_MS else 500,
        if (television) TV_REBUFFER_MS else 4_000)
    .setTargetBufferBytes(mediaBufferBudgetBytes(Runtime.getRuntime().maxMemory(), television))
    .setPrioritizeTimeOverSizeThresholds(false)
    .build()

private const val MB = 1024L * 1024
private const val TV_START_BUFFER_MS = 1_500
private const val TV_REBUFFER_MS = 2_500
