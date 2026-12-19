package moe.boundless.data.library.backup.library

import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SourceMedium
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.library.CategorySortMode
import moe.boundless.core.model.library.LibraryEntry
import kotlin.random.Random

/** One random library half of a backup file: shelves and titles that overlap each other and what an earlier file left behind. */
internal class RandomBackup(
    val shelves: List<BackupCategory>,
    val library: List<LibraryEntry>,
)

/**
 * Builds random files from a seed. The pools are small on purpose, so files collide: names differ by case and spaces, ids repeat,
 * titles repeat inside one file and across files, and some records are damaged (no name, no id, a deleted shelf, an unknown shelf).
 */
internal class RandomBackups(
    seed: Int,
) {
    private val random = Random(seed)

    fun file(): RandomBackup {
        val shelves = List(random.nextInt(0, 6)) { shelf() }
        val ids = shelves.map { it.category.id } + "unknown-shelf"
        val library = List(random.nextInt(0, 26)) { title(ids) }
        return RandomBackup(shelves, library)
    }

    private fun shelf(): BackupCategory {
        val id = if (random.nextInt(3) == 0) "legacy-${random.nextInt(4)}" else uuid(random.nextInt(1, 7))
        val name = NAMES.random(random)
        val order = List(random.nextInt(0, 6)) { "${SOURCES.random(random)}:${MANGA.random(random)}" }
        return shelf(
            id = id,
            name = name,
            sortOrder = random.nextInt(0, 5),
            manualOrder = order,
            trackUpdates = random.nextBoolean(),
            sortMode = CategorySortMode.entries.random(random),
            sortDescending = random.nextBoolean(),
            showInLibrary = random.nextBoolean(),
            deleted = random.nextInt(10) == 0,
        )
    }

    private fun title(shelfIds: List<String>): LibraryEntry {
        val manga = if (random.nextInt(25) == 0) "" else MANGA.random(random)
        return entry(
            manga = manga,
            source = SOURCES.random(random),
            shelves = shelfIds.filter { random.nextInt(3) == 0 }.toSet(),
            title = "Title ${random.nextInt(100)}",
            added = random.nextLong(1L, 1_000L),
            updated = random.nextLong(1L, 1_000L),
            pinned = random.nextBoolean(),
            medium = (SourceMedium.entries + null).random(random),
            rating = (ContentRating.entries + null).random(random),
            known = if (random.nextBoolean()) random.nextInt(0, 300) else null,
            score = if (random.nextBoolean()) random.nextInt(0, 101) / 10.0 else null,
            latest = if (random.nextBoolean()) random.nextLong(1L, 1_000_000L) else null,
            fresh = random.nextInt(0, 4),
            checked = if (random.nextBoolean()) random.nextLong(1L, 1_000_000L) else null,
        )
    }

    private companion object {
        val NAMES = listOf("Action", "action ", "Drama", " DRAMA", "Reading", "Fantasy", "   ", "Sci Fi")
        val SOURCES = listOf("a", "b")
        val MANGA = List(12) { "m$it" } + "series:7"
    }
}
