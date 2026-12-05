package com.hhst.youtubelite.data.media

/**
 * YouTube's TV tiles now show a view count as a play-arrow icon followed by a bare number
 * ("724K"), with the words only in the accessibility label ("724 thousand views").
 * MediaServiceCore only recognises a count by its word, so those cards lost their views.
 * This puts the word back after the number ("724K views") before the reply is parsed.
 * Text that already carries its word, or has no digit, is left alone.
 */
internal object TileViewCounts {
    private val labelFirst = Regex(
        "\"accessibility\":\\{\"accessibilityData\":\\{\"label\":\"[^\"]*?\\b(views?|watching)\"\\}\\},\"simpleText\":\"([^\"]{1,32})\"")
    private val textFirst = Regex(
        "\"simpleText\":\"([^\"]{1,32})\",\"accessibility\":\\{\"accessibilityData\":\\{\"label\":\"[^\"]*?\\b(views?|watching)\"\\}\\}")
    private val hasWord = Regex("(?i)\\b(views?|watching)\\b")

    fun normalize(body: String): String {
        // Cheap guard: only TV tile replies carry this icon next to a bare count.
        if (!body.contains("PLAY_ARROW")) return body
        val fixedLabelFirst = labelFirst.replace(body) { match ->
            val word = match.groupValues[1]
            val text = match.groupValues[2]
            if (bare(text)) match.value.removeSuffix("\"$text\"") + "\"$text $word\"" else match.value
        }
        return textFirst.replace(fixedLabelFirst) { match ->
            val text = match.groupValues[1]
            val word = match.groupValues[2]
            if (bare(text)) match.value.replaceFirst("\"simpleText\":\"$text\"", "\"simpleText\":\"$text $word\"")
            else match.value
        }
    }

    private fun bare(text: String) = text.any(Char::isDigit) && !hasWord.containsMatchIn(text)
}
