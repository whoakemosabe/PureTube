package com.hhst.youtubelite.extension

/** Preference keys and first-launch defaults. Strings keep the historical key layout. */
object PreferenceKeys {
    const val HAPTIC_STRENGTH = "haptic_strength"
    const val THEME_MODE = "theme_mode"
    /** [com.hhst.youtubelite.ui.theme.AccentColor] by position. */
    const val ACCENT_COLOR = "accent_color"
    /** [com.hhst.youtubelite.home.domain.FeedLayout] by position. */
    const val FEED_LAYOUT = "feed_layout"
    /** A soft glow of the video's own colours behind the watch page player. */
    const val PLAYER_GLOW = "player_glow"
    const val APP_LANGUAGE = "app_language"
    const val ENABLE_DISPLAY_DISLIKES = "enable_display_dislikes"
    const val ENABLE_HIDE_SHORTS = "enable_hide_shorts"
    const val ENABLE_HIDE_WATCHED = "enable_hide_watched"
    const val ENABLE_HIDE_RELATED = "enable_hide_related"
    /** The video title across the top of the player controls (LiTube #338: some want it gone). */
    const val SHOW_PLAYER_TITLE = "show_player_title"
    /** Mirrors the Shorts playback order: on = Play next, off = Loop (or Pause at end). */
    const val SHORTS_AUTO_ADVANCE = "shorts_auto_advance"
    const val PRIVATE_BROWSING = "private_browsing"
    /** Shorts you've already seen stay out of the Shorts feeds. */
    const val HIDE_SEEN_SHORTS = "hide_seen_shorts"
    /** Shorts keep their own speed and quality, apart from the ones other videos remember. */
    const val REMEMBER_SHORTS_PLAYBACK = "remember_shorts_playback"
    const val REMEMBER_QUALITY = "remember_quality"
    const val REMEMBER_PLAYBACK_SPEED = "remember_playback_speed"
    const val REMEMBER_LAST_POSITION = "remember_last_position"
    const val REMEMBER_RESIZE_MODE = "remember_resize_mode"
    const val USE_ORIGINAL_TITLE = "use_original_title"

    const val ENABLE_AUTOPLAY = "enable_autoplay"
    const val ENABLE_BACKGROUND_PLAY = "enable_background_play"
    const val STOP_ON_SWIPE_AWAY = "stop_on_swipe_away"
    const val ENABLE_PIP = "enable_pip"
    const val ENABLE_IN_APP_MINI_PLAYER = "enable_in_app_mini_player"
    const val DATA_SAVER = "data_saver"
    /** Media bytes over HTTP/3 (QUIC) on Android 14+, falling back to the usual connection. */
    const val FAST_CONNECTION = "fast_connection"
    /** Lets the audio chip play sound on its own while the picture is off. */
    const val LOW_POWER_AUDIO = "low_power_audio"

    const val SKIP_SPONSORS = "skip_sponsors"
    const val SKIP_SELF_PROMO = "skip_self_promo"
    const val SKIP_INTERACTION = "skip_interaction"
    const val SKIP_INTRO = "skip_intro"
    const val SKIP_OUTRO = "skip_outro"
    const val SKIP_PREVIEW = "skip_preview"
    const val SKIP_MUSIC_OFFTOPIC = "skip_music_offtopic"
    const val SKIP_FILLER = "skip_filler"
    const val SKIP_POI_HIGHLIGHT = "skip_poi_highlight"
    const val SPONSOR_COUNTDOWN = "sponsor_countdown"

    const val DEARROW_TITLES = "dearrow_titles"
    const val DEARROW_THUMBNAILS = "dearrow_thumbnails"

    const val ENABLE_SHOW_LIKES = "enable_show_likes"

    /** Turn captions on when a video starts, in [CAPTION_LANGUAGE] when it has them. */
    const val CAPTIONS_ON = "captions_on"
    /** Speeds through silent parts of a video. */
    const val SKIP_SILENCE = "skip_silence"
    /** Plays every video at about the same loudness, from YouTube's own loudness figure. */
    const val VOLUME_LEVELLING = "volume_levelling"
    /** TV: switch the screen's refresh rate to suit the video's frame rate. */
    const val MATCH_FRAME_RATE = "match_frame_rate"
    /** TV: thumbnails from Home fill the screen when the TV sits idle, instead of the system dimming it. */
    const val TV_SCREENSAVER = "tv_screensaver"
    /** SponsorBlock's whole-video labels (sponsored, self-promotion, exclusive access) on thumbnails. */
    const val SPONSOR_LABELS = "sponsor_labels"
    /** Feed previews play with sound (unless other audio is playing); the card's sound button flips it. */
    const val FEED_PREVIEW_SOUND = "feed_preview_sound"
    /** Searches aren't added to the search history while this is on. */
    const val SEARCH_HISTORY_PAUSED = "search_history_paused"

    /** Legacy master switch; only used to seed [GESTURE_KEYS]. */
    const val ENABLE_PLAYER_GESTURES = "enable_player_gestures"

    const val GESTURE_TAP_WINDOWED = "gesture_tap_windowed"
    const val GESTURE_TAP_FULLSCREEN = "gesture_tap_fullscreen"
    const val GESTURE_DOUBLE_TAP_WINDOWED = "gesture_double_tap_windowed"
    const val GESTURE_DOUBLE_TAP_FULLSCREEN = "gesture_double_tap_fullscreen"
    const val GESTURE_LONG_PRESS_WINDOWED = "gesture_long_press_windowed"
    const val GESTURE_LONG_PRESS_FULLSCREEN = "gesture_long_press_fullscreen"
    const val GESTURE_BRIGHTNESS_WINDOWED = "gesture_brightness_windowed"
    const val GESTURE_BRIGHTNESS_FULLSCREEN = "gesture_brightness_fullscreen"
    const val GESTURE_VOLUME_WINDOWED = "gesture_volume_windowed"
    const val GESTURE_VOLUME_FULLSCREEN = "gesture_volume_fullscreen"
    const val GESTURE_SEEK_WINDOWED = "gesture_seek_windowed"
    const val GESTURE_SEEK_FULLSCREEN = "gesture_seek_fullscreen"
    const val GESTURE_FULLSCREEN_WINDOWED = "gesture_fullscreen_windowed"
    const val GESTURE_FULLSCREEN_FULLSCREEN = "gesture_fullscreen_fullscreen"

    val GESTURE_KEYS: List<String> = listOf(
        GESTURE_TAP_WINDOWED,
        GESTURE_TAP_FULLSCREEN,
        GESTURE_DOUBLE_TAP_WINDOWED,
        GESTURE_DOUBLE_TAP_FULLSCREEN,
        GESTURE_LONG_PRESS_WINDOWED,
        GESTURE_LONG_PRESS_FULLSCREEN,
        GESTURE_BRIGHTNESS_WINDOWED,
        GESTURE_BRIGHTNESS_FULLSCREEN,
        GESTURE_VOLUME_WINDOWED,
        GESTURE_VOLUME_FULLSCREEN,
        GESTURE_SEEK_WINDOWED,
        GESTURE_SEEK_FULLSCREEN,
        GESTURE_FULLSCREEN_WINDOWED,
        GESTURE_FULLSCREEN_FULLSCREEN,
    )

    val DEFAULTS: Map<String, Boolean> = mapOf(
        ENABLE_DISPLAY_DISLIKES to true,
        ENABLE_SHOW_LIKES to true,
        ENABLE_HIDE_SHORTS to false,
        ENABLE_HIDE_WATCHED to false,
        ENABLE_HIDE_RELATED to false,
        SHOW_PLAYER_TITLE to true,
        PLAYER_GLOW to true,
        SHORTS_AUTO_ADVANCE to false,
        HIDE_SEEN_SHORTS to true,
        REMEMBER_SHORTS_PLAYBACK to true,
        PRIVATE_BROWSING to false,
        SKIP_SPONSORS to true,
        SKIP_SELF_PROMO to true,
        SKIP_INTERACTION to true,
        SKIP_INTRO to true,
        SKIP_OUTRO to true,
        SKIP_PREVIEW to true,
        SKIP_MUSIC_OFFTOPIC to true,
        SKIP_FILLER to true,
        SKIP_POI_HIGHLIGHT to true,
        SPONSOR_COUNTDOWN to true,
        DEARROW_TITLES to false,
        DEARROW_THUMBNAILS to false,
        CAPTIONS_ON to false,
        SKIP_SILENCE to false,
        VOLUME_LEVELLING to true,
        MATCH_FRAME_RATE to false,
        TV_SCREENSAVER to true,
        SPONSOR_LABELS to true,
        SEARCH_HISTORY_PAUSED to false,
        FEED_PREVIEW_SOUND to true,
        REMEMBER_LAST_POSITION to true,
        REMEMBER_QUALITY to true,
        ENABLE_BACKGROUND_PLAY to true,
        STOP_ON_SWIPE_AWAY to false,
        ENABLE_AUTOPLAY to true,
        ENABLE_PIP to true,
        ENABLE_IN_APP_MINI_PLAYER to true,
        DATA_SAVER to false,
        FAST_CONNECTION to true,
        LOW_POWER_AUDIO to true,
        REMEMBER_RESIZE_MODE to false,
        REMEMBER_PLAYBACK_SPEED to false,
        USE_ORIGINAL_TITLE to false,
        GESTURE_TAP_WINDOWED to true,
        GESTURE_TAP_FULLSCREEN to true,
        GESTURE_DOUBLE_TAP_WINDOWED to true,
        GESTURE_DOUBLE_TAP_FULLSCREEN to true,
        GESTURE_LONG_PRESS_WINDOWED to true,
        GESTURE_LONG_PRESS_FULLSCREEN to true,
        GESTURE_BRIGHTNESS_WINDOWED to true,
        GESTURE_BRIGHTNESS_FULLSCREEN to true,
        GESTURE_VOLUME_WINDOWED to true,
        GESTURE_VOLUME_FULLSCREEN to true,
        GESTURE_SEEK_WINDOWED to true,
        GESTURE_SEEK_FULLSCREEN to true,
        GESTURE_FULLSCREEN_WINDOWED to true,
        GESTURE_FULLSCREEN_FULLSCREEN to true,
    )
}
