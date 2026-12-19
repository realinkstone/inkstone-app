package moe.boundless.data.backup.format

/** The top level keys of a backup payload (backup 3.2), also the names a [ReadReport] counts skipped records under. */
public object PayloadKeys {
    /** The payload version, the int 1. */
    public const val VERSION: String = "version"

    /** When the file was written. */
    public const val EXPORTED_AT: String = "exportedAt"

    /** The preference store blobs, by store key. */
    public const val STORES: String = "stores"

    /** The saved titles. */
    public const val LIBRARY: String = "library"

    /** The shelves. */
    public const val CATEGORIES: String = "categories"

    /** The reading history rows. */
    public const val HISTORY: String = "history"

    /** The completed downloads, metadata only. */
    public const val DOWNLOADS: String = "downloads"

    /** The read chapters of a foreign import, by `extensionId|mangaId`. */
    public const val READ_CHAPTERS: String = "readChapters"

    /** The read chapter numbers of a foreign import, in thousandths, by `extensionId|mangaId`. */
    public const val READ_NUMBERS: String = "readNumbers"

    /** The ids of the installed sources. */
    public const val EXTENSION_IDS: String = "extensionIds"

    /** The saved source repositories. */
    public const val REPOS: String = "repos"

    /** The links from titles to tracker entries. */
    public const val TRACKING_LINKS: String = "trackingLinks"

    /** The app a foreign import was converted from. */
    public const val IMPORT_SOURCE: String = "importSource"

    /** What a foreign import left out. */
    public const val IMPORT_NOTES: String = "importNotes"

    /** The Kotlin only object: `{ format, historyBankedMs }`. Flutter ignores it. */
    public const val BOUNDLESS_KMP: String = "boundlessKmp"
}
