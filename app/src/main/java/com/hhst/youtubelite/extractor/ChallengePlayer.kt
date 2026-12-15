package com.hhst.youtubelite.extractor

/**
 * The player script the challenge solver runs: the TV build of the same player version.
 *
 * Since late November 2026 the main web build (player_ias.vflset/…/base.js) fails in the
 * solver ("a.addOnDisposeCallback is not a function", yt-dlp issue 18123), so every format
 * whose link needs its n code unscrambled was dropped: members-only videos through the
 * signed-in TV clients never played. yt-dlp switched to the TV build (PR 18124); it carries
 * the same signatureTimestamp and the same sig and n functions. Checked 2026-12-15 on player
 * 6a2b8527: base.js fails, tv-player-ias.js solves.
 */
internal fun challengePlayerUrl(playerUrl: String): String {
    val match = PLAYER_PATH.find(playerUrl) ?: return playerUrl
    return playerUrl.substring(0, match.range.first) + "/s/player/" + match.groupValues[1] + "/tv-player-ias.vflset/tv-player-ias.js"
}

private val PLAYER_PATH = Regex("/s/player/([0-9a-zA-Z_-]+)/[^?#]*$")
