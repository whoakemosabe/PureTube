package com.hhst.youtubelite.extension

/** One allowed value of a [PreferenceChoices] setting and the words shown for it. */
data class ChoiceOption(val value: String, val label: String)

/** A setting with a fixed list of values, stored as text. The first option is the default. */
data class ChoiceSetting(val key: String, val options: List<ChoiceOption>) {
    val default: String get() = options.first().value
    fun label(value: String): String = options.firstOrNull { it.value == value }?.label ?: options.first().label
}

/** Settings with more than on and off. Values are plain text so backups stay readable. */
object PreferenceChoices {
    /** Quality a video starts in on Wi-Fi and wired networks. Empty is Auto. */
    const val DEFAULT_QUALITY_WIFI = "default_quality_wifi"
    /** Quality a video starts in on mobile data and other metered networks. Empty is Auto. */
    const val DEFAULT_QUALITY_MOBILE = "default_quality_mobile"
    /** Caption language as a language code; empty follows the device language. */
    const val CAPTION_LANGUAGE = "caption_language"
    /** Audio track language: empty is the original track, otherwise a language code. */
    const val AUDIO_LANGUAGE = "audio_language"
    /** Seconds a double tap or a remote press skips. */
    const val SEEK_STEP = "seek_step"
    /** TV: milliseconds the picture waits for late sound (Bluetooth speakers and headphones). */
    const val AUDIO_DELAY_MS = "audio_delay_ms"
    /** Video previews in feeds: "wifi" (default), "always" or "off". */
    const val FEED_PREVIEWS = "feed_previews"

    /** Minutes of Shorts a day before a reminder; "0" is no limit. */
    const val SHORTS_DAILY_LIMIT = "shorts_daily_limit"

    private val qualities = listOf(
        ChoiceOption("", "Auto"),
        ChoiceOption("2160p", "4K"),
        ChoiceOption("1440p", "1440p"),
        ChoiceOption("1080p", "1080p"),
        ChoiceOption("720p", "720p"),
        ChoiceOption("480p", "480p"),
        ChoiceOption("360p", "360p"),
    )

    private val languages = listOf(
        "en" to "English", "es" to "Spanish", "fr" to "French", "de" to "German", "pt" to "Portuguese",
        "it" to "Italian", "nl" to "Dutch", "is" to "Icelandic", "da" to "Danish", "sv" to "Swedish",
        "nb" to "Norwegian", "fi" to "Finnish", "pl" to "Polish", "ru" to "Russian", "uk" to "Ukrainian",
        "tr" to "Turkish", "ar" to "Arabic", "hi" to "Hindi", "ja" to "Japanese", "ko" to "Korean",
        "zh" to "Chinese",
    ).map { (code, name) -> ChoiceOption(code, name) }

    val ALL: List<ChoiceSetting> = listOf(
        ChoiceSetting(DEFAULT_QUALITY_WIFI, qualities),
        ChoiceSetting(DEFAULT_QUALITY_MOBILE, listOf(ChoiceOption("", "Auto")) +
            qualities.drop(1).filter { it.value != "2160p" && it.value != "1440p" }),
        ChoiceSetting(CAPTION_LANGUAGE, listOf(ChoiceOption("", "Device language")) + languages),
        ChoiceSetting(AUDIO_LANGUAGE, listOf(ChoiceOption("", "Original")) + languages),
        ChoiceSetting(SEEK_STEP, listOf("10", "5", "15", "30").map { ChoiceOption(it, "$it seconds") }),
        ChoiceSetting(AUDIO_DELAY_MS, (listOf(0) + (50..500 step 50)).map {
            ChoiceOption(it.toString(), if (it == 0) "None" else "$it ms")
        }),
        ChoiceSetting(FEED_PREVIEWS, listOf(ChoiceOption("wifi", "On Wi-Fi only"), ChoiceOption("always", "Always"),
            ChoiceOption("off", "Off"))),
        ChoiceSetting(SHORTS_DAILY_LIMIT, listOf(ChoiceOption("0", "No limit")) + listOf(15, 30, 45, 60, 90, 120).map {
            ChoiceOption(it.toString(), if (it < 60) "$it minutes" else if (it == 60) "1 hour" else if (it == 90) "1 hour 30 minutes" else "2 hours")
        }),
    )

    private val byKey = ALL.associateBy { it.key }

    fun setting(key: String): ChoiceSetting? = byKey[key]

    fun isAllowed(key: String, value: String): Boolean = byKey[key]?.options?.any { it.value == value } == true
}
