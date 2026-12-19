package moe.boundless.core.model.security

/** What a fresh Parental Controls setup starts with. */
public object ParentalDefaults {
    /** The reading window of a fresh setup: 8:00 to 22:00. */
    public const val START_MINUTE: Int = 480
    public const val END_MINUTE: Int = 1320

    /** The blocklist a first setup seeds itself with, from the RN app: without it Parental Controls would look set up and block nothing. */
    public val BLOCKED_KEYWORDS: List<String> =
        listOf(
            "porn",
            "hentai",
            "adult",
            "mature",
            "smut",
            "ecchi",
            "r-18",
            "r18",
            "nsfw",
            "erotic",
            "sexual",
            "harem",
            "loli",
            "shota",
            "lolicon",
            "shotacon",
            "netorare",
            "netori",
            "ntr",
            "incest",
            "rape",
            "non-con",
            "uncensored",
            "explicit",
            "doujinshi",
        )
}

/**
 * The Parental Controls settings: a reading-hours window and a blocklist of genre keywords. The PIN that guards changing them is a
 * secret and lives in the `PinVault`. [needsNewPin] marks a lock that came over from another install without a PIN this one can
 * check.
 */
public data class ParentalSettings(
    val readingHoursEnabled: Boolean = false,
    val startMinute: Int = ParentalDefaults.START_MINUTE,
    val endMinute: Int = ParentalDefaults.END_MINUTE,
    val blockedKeywords: List<String> = emptyList(),
    val needsNewPin: Boolean = false,
) {
    /**
     * Whether [minuteOfDay] (0 to 1439) is inside the reading window. True outright when the hours are off. A window whose end is
     * before its start spans midnight, such as 22:00 to 06:00. A window that starts and ends at the same minute is empty.
     */
    public fun isWithinReadingHours(minuteOfDay: Int): Boolean {
        if (!readingHoursEnabled) return true
        return if (startMinute <= endMinute) {
            minuteOfDay >= startMinute && minuteOfDay < endMinute
        } else {
            minuteOfDay >= startMinute || minuteOfDay < endMinute
        }
    }

    /** Minutes from [minuteOfDay] until the answer of [isWithinReadingHours] next changes, or null when it never does. */
    public fun minutesToNextChange(minuteOfDay: Int): Int? {
        if (!readingHoursEnabled || startMinute == endMinute) return null
        return minOf(until(startMinute, minuteOfDay), until(endMinute, minuteOfDay))
    }

    private fun until(
        boundary: Int,
        now: Int,
    ): Int {
        val gap = (boundary - now + MINUTES_PER_DAY) % MINUTES_PER_DAY
        return if (gap == 0) MINUTES_PER_DAY else gap
    }

    /**
     * Whether any of [genres] contains a blocked keyword, ignoring case and matching as a substring: blocking "romance" also
     * catches "Romance/Comedy". A source that declares itself adult is blocked outright, genres or not.
     */
    public fun blocks(
        genres: List<String>,
        sourceIsAdult: Boolean = false,
    ): Boolean {
        if (sourceIsAdult) return true
        if (blockedKeywords.isEmpty() || genres.isEmpty()) return false
        val lowered = genres.map { it.lowercase() }
        return blockedKeywords.any { keyword -> lowered.any { it.contains(keyword) } }
    }

    /** These settings with [raw] added to the blocklist: trimmed, lowercased, and ignored when empty or already there. */
    public fun withKeyword(raw: String): ParentalSettings {
        val keyword = raw.trim().lowercase()
        return if (keyword.isEmpty() || keyword in blockedKeywords) this else copy(blockedKeywords = blockedKeywords + keyword)
    }

    /** These settings without [keyword] in the blocklist. */
    public fun withoutKeyword(keyword: String): ParentalSettings = copy(blockedKeywords = blockedKeywords - keyword)

    /** A fresh setup: the default blocklist when there is none yet. */
    public fun seededForSetup(): ParentalSettings =
        if (blockedKeywords.isEmpty()) copy(blockedKeywords = ParentalDefaults.BLOCKED_KEYWORDS) else this

    /** The window and keywords as stored, with the minutes pulled into a day. */
    public fun bounded(): ParentalSettings =
        copy(
            startMinute = startMinute.coerceIn(0, MINUTES_PER_DAY - 1),
            endMinute =
                endMinute.coerceIn(
                    0,
                    MINUTES_PER_DAY - 1,
                ),
        )

    private companion object {
        const val MINUTES_PER_DAY = 1440
    }
}
