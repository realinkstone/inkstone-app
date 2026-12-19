package moe.boundless.data.library.backup.library

import moe.boundless.core.database.sql.BoundlessDatabase
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.backup.BackupCategory
import moe.boundless.core.model.library.LibraryEntry
import moe.boundless.core.model.library.libraryKey
import moe.boundless.data.library.entries.toCategory
import moe.boundless.data.library.entries.toEntry

/** The reads of an export (backup design 5): a page of titles with their shelves, and the shelves with their own order. */
internal class LibraryExport(
    database: BoundlessDatabase,
) {
    private val backup = database.libraryBackupQueries
    private val categories = database.libraryCategoryEntityQueries

    /**
     * The page of up to [LibraryBackup.PAGE_SIZE] titles after [after] (the first page for null), with the shelves of all of them
     * from one query. Call it inside one transaction so the titles and their shelves agree.
     */
    fun page(after: SeriesRef?): List<LibraryEntry> {
        val rows =
            if (after == null) {
                backup.firstTitlePage(limit = LibraryBackup.PAGE_SIZE.toLong()).executeAsList()
            } else {
                backup
                    .titlePageAfter(
                        afterSourceId = after.sourceId,
                        afterMangaId = after.mangaId,
                        limit = LibraryBackup.PAGE_SIZE.toLong(),
                    ).executeAsList()
            }
        val last = rows.lastOrNull() ?: return emptyList()
        val members =
            if (after == null) {
                backup.firstPageShelves(lastSourceId = last.sourceId, lastMangaId = last.mangaId, mapper = ::member).executeAsList()
            } else {
                backup
                    .pageShelvesAfter(
                        afterSourceId = after.sourceId,
                        lastSourceId = last.sourceId,
                        afterMangaId = after.mangaId,
                        lastMangaId = last.mangaId,
                        mapper = ::member,
                    ).executeAsList()
            }
        val shelves = HashMap<String, MutableSet<String>>()
        for (one in members) shelves.getOrPut(one.key) { HashSet(2) } += one.shelf
        return rows.map { row -> row.toEntry(shelves[libraryKey(SeriesRef(row.sourceId, row.mangaId))].orEmpty()) }
    }

    /** The shelves in rail order, each with the titles the reader placed on it, first to last. Unplaced titles are not listed. */
    fun categories(): List<BackupCategory> {
        val placed = HashMap<String, MutableList<String>>()
        for (row in backup.selectPlacedMembers().executeAsList()) {
            placed.getOrPut(row.categoryId) { ArrayList() } += libraryKey(SeriesRef(row.sourceId, row.mangaId))
        }
        return categories.selectAll().executeAsList().map { row ->
            BackupCategory(row.toCategory(), manualOrder = placed[row.id].orEmpty())
        }
    }

    private class Member(
        val shelf: String,
        val key: String,
    )

    private fun member(
        shelf: String,
        sourceId: String,
        mangaId: String,
    ): Member = Member(shelf, libraryKey(SeriesRef(sourceId, mangaId)))
}
