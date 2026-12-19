package moe.boundless.data.backup.importers.paperback

/**
 * The names a Paperback archive (`.pas4`) uses: its entries, the record fields the converter reads and the few rules it
 * applies to them. Every time in the archive is in seconds since 2001-01-01 UTC.
 */
internal object PaperbackSchema {
    /** The `importSource` of a converted file and the name of the app. */
    const val APP_NAME: String = "Paperback"

    /** The prefix of the source id a title is filed under; no installed source has it. */
    const val SOURCE_PREFIX: String = "paperback-"

    /** The id prefix of the shelves made from the archive's tabs. */
    const val CATEGORY_ID_PREFIX: String = "paperback-tab-"

    /** The subtitle of a history row whose chapter has no name or number. */
    const val UNKNOWN_CHAPTER_LABEL: String = "Chapter"

    // The entries.
    const val ENTRY_LIBRARY: String = "__LIBRARY_MANGA_V4"
    const val ENTRY_SOURCE_MANGA: String = "__SOURCE_MANGA_V4"
    const val ENTRY_MANGA_INFO: String = "__MANGA_INFO_V4"
    const val ENTRY_CHAPTER: String = "__CHAPTER_V4"
    const val ENTRY_PROGRESS_PREFIX: String = "__CHAPTER_PROGRESS_MARKER_V4"

    /**
     * The most one entry may expand to. A real archive's biggest entry (every chapter Paperback ever listed) is around ten
     * megabytes, so this only stops a file built to fill memory.
     */
    const val MAX_ENTRY_BYTES: Long = 256L * 1024 * 1024

    /** Seconds between the Unix epoch and 2001-01-01 UTC. */
    const val APPLE_REFERENCE_OFFSET_SECONDS: Long = 978_307_200L

    /** The latest time a Dart `DateTime`, and so a Flutter file, can hold. A later one is no time at all. */
    const val MAX_TIME_MILLIS: Long = 8_640_000_000_000_000L

    /** The tag groups Paperback files genres under, lower case. The rest (Status, Types, Authors, Artists) are not genres. */
    val genreGroups: Set<String> = setOf("genres", "tags", "content")

    private val unsafeId = Regex("[^a-z0-9._-]")

    /** Where Paperback source [sourceId] (a name such as `AsuraScans`) is filed. */
    fun extensionId(sourceId: String): String = SOURCE_PREFIX + sourceId.lowercase().replace(unsafeId, "_")

    /** [seconds] since Apple's reference date as Unix milliseconds, or null for a missing, zero or out of range time. */
    fun millisFromAppleSeconds(seconds: Double?): Long? {
        if (seconds == null || !seconds.isFinite() || seconds <= 0.0) return null
        val millis = (seconds + APPLE_REFERENCE_OFFSET_SECONDS) * 1000.0
        if (millis >= MAX_TIME_MILLIS.toDouble()) return null
        return kotlin.math
            .round(millis)
            .toLong()
            .takeIf { it in 1..MAX_TIME_MILLIS }
    }
}

/** The sentences a reader sees when a Paperback archive cannot be converted, the Flutter ones where Flutter had them. */
internal object PaperbackMessages {
    const val NOT_A_ZIP: String = "That file is not a ZIP archive."
    const val NOT_AN_ARCHIVE: String = "That ZIP file is not a Paperback archive this app can read."

    fun tooLarge(entry: String): String = "$entry in that archive is too large."

    fun damaged(entry: String): String = "$entry in that archive is damaged."
}
