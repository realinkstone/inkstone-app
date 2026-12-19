package moe.boundless.data.library.backup.library

import kotlinx.coroutines.flow.toList
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.library.Category
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibraryEntry
import kotlin.test.assertIs

/** A title as a backup file holds it, with defaults a test overrides one at a time. */
internal fun entry(
    manga: String,
    source: String = "ext",
    shelves: Set<String> = emptySet(),
    title: String = "Title $manga",
    added: Long = 100L,
    updated: Long = 200L,
    pinned: Boolean = false,
    medium: SourceMedium? = null,
    rating: ContentRating? = null,
    known: Int? = null,
    score: Double? = null,
    latest: Long? = null,
    fresh: Int = 0,
    checked: Long? = null,
): LibraryEntry =
    LibraryEntry(
        series = SeriesRef(source, manga),
        sourceLabel = "Source $source",
        title = title,
        subtitle = "Ongoing",
        coverUrl = "https://img.example/$manga.jpg",
        imageHeaders = mapOf("Referer" to "https://example.org"),
        genres = listOf("Action", "Drama"),
        contentRating = rating,
        status = "ongoing",
        medium = medium,
        knownChapterCount = known,
        newChapterCount = fresh,
        pinned = pinned,
        trackerScore = score,
        latestChapterAtEpochMillis = latest,
        addedAtEpochMillis = added,
        updatedAtEpochMillis = updated,
        categoryIds = shelves,
        lastCheckedAtEpochMillis = checked,
    )

/** A shelf as a backup file holds it. */
internal fun shelf(
    id: String,
    name: String,
    sortOrder: Int = 0,
    manualOrder: List<String> = emptyList(),
    trackUpdates: Boolean = true,
    sortMode: CategorySortMode = CategorySortMode.LibraryDefault,
    sortDescending: Boolean = false,
    showInLibrary: Boolean = true,
    deleted: Boolean = false,
): BackupCategory =
    BackupCategory(
        category =
            Category(
                id = id,
                name = name,
                sortOrder = sortOrder,
                updatedAtEpochMillis = 50L,
                trackUpdates = trackUpdates,
                sortMode = sortMode,
                sortDescending = sortDescending,
                showInLibrary = showInLibrary,
            ),
        manualOrder = manualOrder,
        deleted = deleted,
    )

/** A uuid shaped id a test can write by hand. */
internal fun uuid(n: Int): String = "00000000-0000-4000-8000-" + n.toString().padStart(12, '0')

/** Every page of an export, flattened, with each page's size. A failure fails the test. */
internal suspend fun LibraryBackup.exportedPages(): List<List<LibraryEntry>> =
    export().toList().map {
        assertIs<Outcome.Success<BackupLibraryPage>>(it).value.entries
    }

internal suspend fun LibraryBackup.exported(): List<LibraryEntry> = exportedPages().flatten()

internal suspend fun LibraryBackup.shelvesNow(): List<BackupCategory> = assertIs<Outcome.Success<List<BackupCategory>>>(categories()).value

internal fun <T> Outcome<T>.ok(): T = assertIs<Outcome.Success<T>>(this).value
