package moe.boundless.data.servers.komga

import kotlinx.serialization.Serializable

/** The parts of Komga's answers this app reads. Every field it may leave out has a default, so an older or newer server still parses. */
@Serializable
internal data class KomgaLibrary(
    val id: String,
    val name: String = "",
)

@Serializable
internal data class KomgaPage<T>(
    val content: List<T> = emptyList(),
    val last: Boolean = true,
    val number: Int = 0,
    val totalPages: Int = 1,
)

@Serializable
internal data class KomgaAuthor(
    val name: String = "",
    val role: String = "",
)

@Serializable
internal data class KomgaSeriesMetadata(
    val status: String = "",
    val title: String = "",
    val summary: String = "",
    val publisher: String = "",
    val ageRating: Int? = null,
    val language: String = "",
    val readingDirection: String = "",
    val genres: List<String> = emptyList(),
    val tags: List<String> = emptyList(),
)

@Serializable
internal data class KomgaBooksMetadata(
    val authors: List<KomgaAuthor> = emptyList(),
    val summary: String = "",
)

@Serializable
internal data class KomgaSeries(
    val id: String,
    val libraryId: String = "",
    val name: String = "",
    val booksCount: Int = 0,
    val metadata: KomgaSeriesMetadata = KomgaSeriesMetadata(),
    val booksMetadata: KomgaBooksMetadata = KomgaBooksMetadata(),
    val deleted: Boolean = false,
)

@Serializable
internal data class KomgaMedia(
    val status: String = "",
    val mediaType: String = "",
    val mediaProfile: String? = null,
    val pagesCount: Int = 0,
)

@Serializable
internal data class KomgaBookMetadata(
    val title: String = "",
    val number: String = "",
    val numberSort: Double = 0.0,
    val releaseDate: String? = null,
    val summary: String = "",
)

@Serializable
internal data class KomgaReadProgress(
    val page: Int = 0,
    val completed: Boolean = false,
    val readDate: String? = null,
    val lastModified: String? = null,
)

@Serializable
internal data class KomgaBook(
    val id: String,
    val seriesId: String = "",
    val seriesTitle: String = "",
    val name: String = "",
    val number: Double = 0.0,
    val created: String? = null,
    val media: KomgaMedia = KomgaMedia(),
    val metadata: KomgaBookMetadata = KomgaBookMetadata(),
    val readProgress: KomgaReadProgress? = null,
    val deleted: Boolean = false,
)

@Serializable
internal data class KomgaPageInfo(
    val number: Int = 0,
    val mediaType: String = "",
)

@Serializable
internal data class KomgaUser(
    val id: String = "",
    val email: String = "",
)

@Serializable
internal data class KomgaProgressBody(
    val page: Int? = null,
    val completed: Boolean? = null,
)
