package moe.boundless.data.local

/** The id the sources know imported titles by: the `sourceId` of every title the reader brought as a file. */
public const val LOCAL_SOURCE_ID: String = "local"

/** What a title is read as, which decides the reader that opens it. */
public enum class LocalMedium(
    /** The name stored in the database, the one the Flutter app used. */
    public val stored: String,
) {
    Comics("comics"),
    Novel("novel"),
    ;

    public companion object {
        public fun ofStored(name: String?): LocalMedium = entries.firstOrNull { it.stored == name } ?: Comics
    }
}

/** What kind of file a chapter was made from. */
public enum class ImportedFormat {
    Cbz,
    Cbr,
    Pdf,
    Text,
    Image,
    Epub,
    Mobi,
    ;

    /** The lower case name stored in the database. */
    public val stored: String get() = name.lowercase()

    public companion object {
        public fun ofStored(name: String?): ImportedFormat = entries.firstOrNull { it.stored == name } ?: Image
    }
}

/** A title imported from files. */
public data class ImportedSeries(
    val id: String,
    val title: String,
    val author: String?,
    val summary: String?,
    /** The cover's file name inside the title's folder, or null when it has none (yet). */
    val coverFile: String?,
    val medium: LocalMedium,
    /** The cover extractor version that last settled this title's cover, or null when it never ran. */
    val coverCheckVersion: Int? = null,
    val sourceFolderId: String? = null,
    val sourceDirKey: String? = null,
    val createdAtEpochMillis: Long,
)

/** One imported chapter: one picked file. */
public data class ImportedChapter(
    val id: String,
    val seriesId: String,
    val title: String,
    /** The reading order number, one more than the last when files are added to a title. */
    val number: Double,
    val format: ImportedFormat,
    /** Null for a prose chapter. A PDF chapter may say 0 until its pages are first rendered. */
    val pageCount: Int?,
    val isProse: Boolean,
    val byteSize: Long,
    val sourceFileName: String?,
    val sourceFolderId: String? = null,
    val sourceKey: String? = null,
    val sourceFingerprint: String? = null,
    val sourceMissing: Boolean = false,
    val createdAtEpochMillis: Long,
)
