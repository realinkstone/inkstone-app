package moe.boundless.data.servers.kavita

import kotlinx.serialization.Serializable

/** The parts of Kavita's answers this app reads (checked against the 0.9.1 OpenAPI file). Every field has a default so another version still parses. */
@Serializable
internal data class KavitaUser(
    val token: String = "",
    val refreshToken: String = "",
    val apiKey: String = "",
)

@Serializable
internal data class KavitaTokens(
    val token: String = "",
    val refreshToken: String = "",
)

@Serializable
internal data class KavitaLibrary(
    val id: Int = 0,
    val name: String = "",
)

/** `MangaFormat`: 0 Image, 1 Archive, 2 Unknown, 3 Epub, 4 Pdf. */
internal object KavitaFormat {
    const val EPUB = 3
    const val PDF = 4
    const val UNKNOWN = 2

    fun isBook(format: Int): Boolean = format == EPUB || format == PDF

    fun isPages(format: Int): Boolean = format == 0 || format == 1
}

@Serializable
internal data class KavitaSeries(
    val id: Int = 0,
    val name: String = "",
    val localizedName: String = "",
    val libraryId: Int = 0,
    val pages: Int = 0,
    val format: Int = KavitaFormat.UNKNOWN,
)

/** One row of `recently-updated-series`. */
@Serializable
internal data class KavitaGroupedSeries(
    val seriesId: Int = 0,
    val seriesName: String = "",
    val libraryId: Int = 0,
    val format: Int = KavitaFormat.UNKNOWN,
)

@Serializable
internal data class KavitaSearchResults(
    val series: List<KavitaSearchSeries> = emptyList(),
)

@Serializable
internal data class KavitaSearchSeries(
    val seriesId: Int = 0,
    val name: String = "",
    val libraryId: Int = 0,
    val format: Int = KavitaFormat.UNKNOWN,
)

@Serializable
internal data class KavitaNamed(
    val title: String = "",
    val name: String = "",
) {
    val text: String get() = name.ifBlank { title }
}

@Serializable
internal data class KavitaMetadata(
    val summary: String = "",
    val genres: List<KavitaNamed> = emptyList(),
    val tags: List<KavitaNamed> = emptyList(),
    val writers: List<KavitaNamed> = emptyList(),
    val publishers: List<KavitaNamed> = emptyList(),
    val ageRating: Int = 0,
    /** 0 Ongoing, 1 Hiatus, 2 Completed, 3 Cancelled, 4 Ended. */
    val publicationStatus: Int = 0,
)

@Serializable
internal data class KavitaFile(
    val format: Int = KavitaFormat.UNKNOWN,
    val pages: Int = 0,
)

@Serializable
internal data class KavitaChapter(
    val id: Int = 0,
    val number: String = "",
    val minNumber: Double = 0.0,
    val pages: Int = 0,
    val pagesRead: Int = 0,
    val isSpecial: Boolean = false,
    val title: String = "",
    val titleName: String = "",
    val range: String = "",
    val files: List<KavitaFile> = emptyList(),
    val format: Int = KavitaFormat.UNKNOWN,
    val releaseDate: String? = null,
    val createdUtc: String? = null,
    val lastReadingProgressUtc: String? = null,
    val volumeId: Int = 0,
) {
    /** What this chapter is stored as: its first file's format, else the chapter's own. */
    val kind: Int get() = files.firstOrNull()?.format ?: format

    val finished: Boolean get() = pages > 0 && pagesRead >= pages
}

@Serializable
internal data class KavitaVolume(
    val id: Int = 0,
    val number: Int = 0,
    val minNumber: Double = 0.0,
    val name: String = "",
    val chapters: List<KavitaChapter> = emptyList(),
)

@Serializable
internal data class KavitaChapterInfo(
    val seriesId: Int = 0,
    val volumeId: Int = 0,
    val libraryId: Int = 0,
    val pages: Int = 0,
    val isSpecial: Boolean = false,
    val seriesFormat: Int = KavitaFormat.UNKNOWN,
)

@Serializable
internal data class KavitaProgressBody(
    val volumeId: Int,
    val chapterId: Int,
    val pageNum: Int,
    val seriesId: Int,
    val libraryId: Int,
)

@Serializable
internal data class KavitaMarkReadBody(
    val seriesId: Int,
    val chapterId: Int,
)

@Serializable
internal data class KavitaMarkUnreadBody(
    val seriesId: Int,
    val volumeIds: List<Int>,
    val chapterIds: List<Int>,
)

/** Kavita's `Pagination` response header. */
@Serializable
internal data class KavitaPagination(
    val currentPage: Int = 0,
    val itemsPerPage: Int = 0,
    val totalItems: Int = 0,
    val totalPages: Int = 0,
)
