package moe.boundless.core.model.downloads

/** What downloads do on mobile data. [storedName] is the Flutter name. */
public enum class MeteredPolicy(
    public val storedName: String,
) {
    Allow("allow"),
    Ask("ask"),
    Never("never"),
    ;

    public companion object {
        /** The policy stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: MeteredPolicy,
        ): MeteredPolicy = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}

/** Which library titles Auto-Download New Chapters reaches. */
public enum class AutoDownloadScope(
    public val storedName: String,
) {
    AllLibrary("allLibrary"),
    OnlyTitlesWithDownloads("onlyTitlesWithDownloads"),
    ;

    public companion object {
        /** The scope stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: AutoDownloadScope,
        ): AutoDownloadScope = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}

/** The format of a comic artifact (an export of saved pages): the one the sheet opens with. */
public enum class ComicExportFormat(
    public val storedName: String,
) {
    CbzSingle("cbzSingle"),
    CbzPerChapter("cbzPerChapter"),
    Epub("epub"),
    Pdf("pdf"),
    ImageZip("imageZip"),
    ;

    public companion object {
        /** The format stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: ComicExportFormat,
        ): ComicExportFormat = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}

/**
 * Which way an artifact is read. [Auto] follows the title: a comic opened right to left in the reader, a novel in a language that is
 * written right to left. The other two decide for themselves.
 */
public enum class ExportDirection(
    public val storedName: String,
) {
    Auto("auto"),
    LeftToRight("ltr"),
    RightToLeft("rtl"),
    ;

    public companion object {
        /** The direction stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: ExportDirection,
        ): ExportDirection = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}

/** The order an artifact's chapters are put in. [ChapterNumber] is reading order and the default. */
public enum class ExportOrder(
    public val storedName: String,
) {
    ChapterNumber("chapterNumber"),
    ReleaseDate("releaseDate"),
    SourceOrder("sourceOrder"),
    ;

    public companion object {
        /** The order stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: ExportOrder,
        ): ExportOrder = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}

/** The format of a novel artifact (an export of its text): the one the sheet opens with. */
public enum class NovelExportFormat(
    public val storedName: String,
) {
    Epub("epub"),
    Pdf("pdf"),
    Html("html"),
    Text("text"),
    ;

    public companion object {
        /** The format stored as [name], or [fallback]. */
        public fun of(
            name: String?,
            fallback: NovelExportFormat,
        ): NovelExportFormat = entries.firstOrNull { it.storedName == name } ?: fallback
    }
}

/**
 * Settings, Downloads (the Flutter `DownloadPreferencesStore`, same names, bounds and defaults). A value outside its bounds is
 * pulled in by [bounded], so a hand edited backup cannot start the engine with nonsense.
 */
public data class DownloadSettings(
    /** Chapters fetched ahead of the one being read, 0 (off) to 5. */
    val downloadAhead: Int = 0,
    val autoDownloadNewChapters: Boolean = false,
    val wifiOnlyForAutoDownloads: Boolean = false,
    val exportFormat: ComicExportFormat = ComicExportFormat.CbzSingle,
    val novelExportFormat: NovelExportFormat = NovelExportFormat.Epub,
    /** Which way the artifact is read, for every format that can say so. */
    val exportDirection: ExportDirection = ExportDirection.Auto,
    val exportOrder: ExportOrder = ExportOrder.ChapterNumber,
    val exportIncludeMetadata: Boolean = true,
    /** Pages of one chapter fetched at once, 1 to 10. */
    val pageThreads: Int = DEFAULT_PAGE_THREADS,
    /** The least gap between page requests to one source, 0 to 5000 ms in steps of 100. */
    val requestDelayMs: Int = 0,
    /** Extra attempts for a page that failed on the network, 0 to 10. */
    val retryCount: Int = DEFAULT_RETRY_COUNT,
    /** The wait before the first retry, 500 to 10000 ms in steps of 500. Later retries double it. */
    val retryDelayMs: Int = DEFAULT_RETRY_DELAY_MS,
    /** The pause between one chapter finishing and the next of that title starting, 0 to 10 s. */
    val chapterDelaySeconds: Int = 0,
    val meteredPolicy: MeteredPolicy = MeteredPolicy.Allow,
    /** Titles downloading at once, one chapter each, 1 to 6. */
    val maxActiveSeries: Int = 1,
    val autoDownloadScope: AutoDownloadScope = AutoDownloadScope.AllLibrary,
    /** A chapter that failed on the network is tried again by itself, later. Boundless only: a backup does not carry it. */
    val autoRetryFailed: Boolean = true,
    /** How many times a failed chapter is tried again by itself, 1 to 10. Boundless only. */
    val autoRetryAttempts: Int = DEFAULT_AUTO_RETRY_ATTEMPTS,
) {
    /** These settings with every number inside its bounds and on its step. */
    public fun bounded(): DownloadSettings =
        copy(
            downloadAhead = downloadAhead.coerceIn(0, MAX_AHEAD),
            pageThreads = pageThreads.coerceIn(1, MAX_THREADS),
            requestDelayMs = stepped(requestDelayMs, 0, MAX_REQUEST_DELAY_MS, REQUEST_DELAY_STEP),
            retryCount = retryCount.coerceIn(0, MAX_RETRIES),
            retryDelayMs = stepped(retryDelayMs, MIN_RETRY_DELAY_MS, MAX_RETRY_DELAY_MS, RETRY_DELAY_STEP),
            chapterDelaySeconds = chapterDelaySeconds.coerceIn(0, MAX_CHAPTER_DELAY_SECONDS),
            maxActiveSeries = maxActiveSeries.coerceIn(1, MAX_ACTIVE_SERIES),
            autoRetryAttempts = autoRetryAttempts.coerceIn(MIN_AUTO_RETRY_ATTEMPTS, MAX_AUTO_RETRY_ATTEMPTS),
        )

    /** The bounds and defaults a settings page offers. */
    public companion object {
        public const val DEFAULT_PAGE_THREADS: Int = 3
        public const val DEFAULT_RETRY_COUNT: Int = 2
        public const val DEFAULT_RETRY_DELAY_MS: Int = 2000
        public const val MAX_AHEAD: Int = 5
        public const val MAX_THREADS: Int = 10
        public const val MAX_REQUEST_DELAY_MS: Int = 5000
        public const val REQUEST_DELAY_STEP: Int = 100
        public const val MAX_RETRIES: Int = 10
        public const val MIN_RETRY_DELAY_MS: Int = 500
        public const val MAX_RETRY_DELAY_MS: Int = 10_000
        public const val RETRY_DELAY_STEP: Int = 500
        public const val MAX_CHAPTER_DELAY_SECONDS: Int = 10
        public const val MAX_ACTIVE_SERIES: Int = 6
        public const val DEFAULT_AUTO_RETRY_ATTEMPTS: Int = 3
        public const val MIN_AUTO_RETRY_ATTEMPTS: Int = 1
        public const val MAX_AUTO_RETRY_ATTEMPTS: Int = 10

        private fun stepped(
            value: Int,
            min: Int,
            max: Int,
            step: Int,
        ): Int = ((value.coerceIn(min, max) + step / 2) / step * step).coerceIn(min, max)
    }
}
