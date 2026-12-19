package moe.boundless.core.tracing

/**
 * Every span name the app uses. Source calls are named for the method, not the source, so a trace groups them. Screen
 * spans cover the time from a screen asking for its data to the first state that shows it.
 */
public object TraceNames {
    /** The app's own start work: building the object graph, from the first line of the application's start to its return. */
    public const val APP_START: String = "app.start"

    /** A source's search or browse call. */
    public const val SOURCE_SEARCH: String = "source.search"

    /** A source's details call for one title. */
    public const val SOURCE_DETAILS: String = "source.details"

    /** A source's chapter list call. */
    public const val SOURCE_CHAPTERS: String = "source.chapters"

    /** A source's call for release dates, made after the chapter list. */
    public const val SOURCE_CHAPTER_DATES: String = "source.chapterDates"

    /** A source's call for the genres of its filter. */
    public const val SOURCE_SEARCH_TAGS: String = "source.searchTags"

    /** A source's call for the pages of a chapter. */
    public const val SOURCE_PAGES: String = "source.chapterPages"

    /** Loading a source's engine, before its first call. */
    public const val SOURCE_LOAD: String = "source.load"

    /** The Sources screen, from its start to its first state. */
    public const val SCREEN_SOURCES: String = "screen.sources.load"

    /** A repository catalog, from the manifest request to the first rows. */
    public const val SCREEN_REPO_CATALOG: String = "screen.repoCatalog.load"

    /** A source's settings screen, from its start to its first state. */
    public const val SCREEN_SOURCE_SETTINGS: String = "screen.sourceSettings.load"

    /** The Browse tab, from its start to its first state. */
    public const val SCREEN_BROWSE_HOME: String = "screen.browseHome.load"

    /** The first page of a feed, a search or a refresh. */
    public const val SCREEN_BROWSE_FIRST_PAGE: String = "screen.browse.firstPage"

    /** Each later page of a feed. */
    public const val SCREEN_BROWSE_NEXT_PAGE: String = "screen.browse.nextPage"

    /** A series page, from its start to the details on screen. */
    public const val SCREEN_SERIES: String = "screen.series.load"

    /** The Settings tab, from its start to its first state. */
    public const val SCREEN_SETTINGS: String = "screen.settings.load"

    /** The Library tab, from its start to the first page of titles on screen. */
    public const val SCREEN_LIBRARY: String = "screen.library.load"

    /** Each page of the Library after the first, and a page run again after a change. */
    public const val SCREEN_LIBRARY_PAGE: String = "screen.library.page"

    /** The History tab, from its start to its first state. */
    public const val SCREEN_HISTORY: String = "screen.history.load"

    /** One library update check, from the first title asked to the last result applied. */
    public const val LIBRARY_UPDATE: String = "library.update"

    /** The shell, from its start to the tabs the reader keeps being known. */
    public const val SCREEN_SHELL: String = "screen.shell.load"

    /** One search across the installed sources, from the query to the last source's answer. */
    public const val SCREEN_SEARCH: String = "screen.search.run"

    /** The reader, from the chapter being asked to open to the first page picture on screen. */
    public const val SCREEN_READER: String = "screen.reader.load"

    /** One chapter of the reader, from the request for its pages to the pages known. */
    public const val READER_CHAPTER: String = "reader.chapter.load"

    /** Breaking a novel chapter into pages with the platform's text engine. */
    public const val READER_PAGINATE: String = "reader.novel.paginate"

    /** One backup export, from the request to the finished file. */
    public const val BACKUP_EXPORT: String = "backup.export"

    /** Reading a backup or import file far enough to show what it holds. */
    public const val BACKUP_PREVIEW: String = "backup.preview"

    /** One restore, from the confirmed preview to the last row applied. */
    public const val BACKUP_RESTORE: String = "backup.restore"

    /** One automatic backup run. */
    public const val BACKUP_AUTO: String = "backup.auto"

    /** One import from another app's backup. */
    public const val BACKUP_IMPORT: String = "backup.import"

    /** Putting a scrambled picture back in order. */
    public const val IMAGE_DESCRAMBLE: String = "image.descramble"
}
