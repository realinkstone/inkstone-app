package moe.boundless.data.local

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.coroutines.mapToOne
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.database.sql.BoundlessDatabase

/** [LocalLibrary] over `importedSeriesEntity` and `importedChapterEntity`. */
internal class SqlLocalLibrary(
    database: BoundlessDatabase,
    private val dispatchers: DispatcherProvider,
) : LocalLibrary {
    private val seriesRows = database.importedSeriesEntityQueries
    private val chapterRows = database.importedChapterEntityQueries
    private val db = database

    override fun observeSeries(): Flow<List<ImportedSeries>> = seriesRows.selectAll(::series).asFlow().mapToList(dispatchers.io)

    override fun observeChapterCounts(): Flow<Map<String, Int>> =
        chapterRows
            .countsBySeries {
                seriesId,
                chapters,
                ->
                seriesId to chapters.toInt()
            }.asFlow()
            .mapToList(dispatchers.io)
            .map { it.toMap() }

    override suspend fun chapterCounts(): Map<String, Int> =
        io {
            chapterRows
                .countsBySeries { seriesId, chapters ->
                    seriesId to
                        chapters.toInt()
                }.executeAsList()
                .toMap()
        }

    override suspend fun series(id: String): ImportedSeries? = io { seriesRows.selectOne(id, ::series).executeAsOneOrNull() }

    override suspend fun allSeries(): List<ImportedSeries> = io { seriesRows.selectAll(::series).executeAsList() }

    override suspend fun chapters(seriesId: String): List<ImportedChapter> =
        io {
            chapterRows.selectForSeries(seriesId, ::chapter).executeAsList()
        }

    override suspend fun chapter(
        seriesId: String,
        chapterId: String,
    ): ImportedChapter? = io { chapterRows.selectOne(seriesId, chapterId, ::chapter).executeAsOneOrNull() }

    override suspend fun maxNumber(seriesId: String): Double = io { chapterRows.maxNumber(seriesId).executeAsOne().MAX ?: 0.0 }

    override fun observeHasTitles(): Flow<Boolean> =
        seriesRows
            .countAll()
            .asFlow()
            .mapToOne(dispatchers.io)
            .map { it > 0L }

    override suspend fun totalBytes(): Long = io { chapterRows.totalBytes().executeAsOne() }

    override suspend fun addSeries(series: ImportedSeries) =
        write {
            seriesRows.insertSeries(
                series.id,
                series.title,
                series.author,
                series.summary,
                series.coverFile,
                series.medium.stored,
                series.coverCheckVersion?.toLong(),
                series.sourceFolderId,
                series.sourceDirKey,
                series.createdAtEpochMillis,
            )
        }

    override suspend fun addChapter(chapter: ImportedChapter) =
        write {
            chapterRows.insertChapter(
                chapter.id,
                chapter.seriesId,
                chapter.title,
                chapter.number,
                chapter.format.stored,
                chapter.pageCount?.toLong(),
                if (chapter.isProse) 1L else 0L,
                chapter.byteSize,
                chapter.sourceFileName,
                chapter.sourceFolderId,
                chapter.sourceKey,
                chapter.sourceFingerprint,
                if (chapter.sourceMissing) 1L else 0L,
                chapter.createdAtEpochMillis,
            )
        }

    override suspend fun updateDetails(
        id: String,
        title: String,
        author: String?,
        summary: String?,
    ) = write { seriesRows.updateDetails(title, author, summary, id) }

    override suspend fun updateCover(
        id: String,
        coverFile: String?,
        checkVersion: Int?,
    ) = write { seriesRows.updateCover(coverFile, checkVersion?.toLong(), id) }

    override suspend fun renameChapter(
        seriesId: String,
        chapterId: String,
        title: String,
    ) = write { chapterRows.updateTitle(title, seriesId, chapterId) }

    override suspend fun setPageCount(
        seriesId: String,
        chapterId: String,
        pageCount: Int,
    ) = write { chapterRows.updatePageCount(pageCount.toLong(), seriesId, chapterId) }

    override suspend fun seriesForFolder(folderId: String): List<ImportedSeries> =
        io {
            seriesRows.selectForFolder(folderId, ::series).executeAsList()
        }

    override suspend fun chaptersForFolder(folderId: String): List<ImportedChapter> =
        io {
            chapterRows.selectForFolder(folderId, ::chapter).executeAsList()
        }

    override fun observeFolderSummaries(): Flow<Map<String, FolderSummary>> =
        combine(
            seriesRows.folderSeriesCounts { folderId, titles -> folderId.orEmpty() to titles.toInt() }.asFlow().mapToList(dispatchers.io),
            chapterRows
                .folderChapterCounts {
                    folderId,
                    chapters,
                    missing,
                    ->
                    Triple(folderId.orEmpty(), chapters.toInt(), missing.toInt())
                }.asFlow()
                .mapToList(dispatchers.io),
        ) { titles, chapters ->
            val titleCounts = titles.toMap()
            val chapterCounts = chapters.associateBy { it.first }
            (titleCounts.keys + chapterCounts.keys).associateWith { folderId ->
                FolderSummary(titleCounts[folderId] ?: 0, chapterCounts[folderId]?.second ?: 0, chapterCounts[folderId]?.third ?: 0)
            }
        }

    override suspend fun setSourceMissing(
        seriesId: String,
        chapterId: String,
        missing: Boolean,
    ) = write { chapterRows.updateSourceMissing(if (missing) 1L else 0L, seriesId, chapterId) }

    override suspend fun moveChapterSource(
        seriesId: String,
        chapterId: String,
        sourceKey: String,
        fingerprint: String,
        fileName: String?,
    ) = write { chapterRows.updateSource(sourceKey, fingerprint, fileName, seriesId, chapterId) }

    override suspend fun replaceChapter(chapter: ImportedChapter) =
        write {
            chapterRows.updateReplaced(
                chapter.title,
                chapter.format.stored,
                chapter.pageCount?.toLong(),
                if (chapter.isProse) 1L else 0L,
                chapter.byteSize,
                chapter.sourceFileName,
                chapter.sourceFingerprint,
                chapter.seriesId,
                chapter.id,
            )
        }

    override suspend fun setSeriesFolder(
        seriesId: String,
        folderId: String,
        dirKey: String,
    ) = write { seriesRows.updateFolder(folderId, dirKey, seriesId) }

    override suspend fun detachFolder(folderId: String) =
        write {
            db.transaction {
                chapterRows.detachFolder(folderId)
                seriesRows.detachFolder(folderId)
            }
        }

    override suspend fun adoptFolderOrphans(folderId: String) =
        write {
            val prefix = "lf-$folderId-"
            db.transaction {
                seriesRows.adoptOrphans(folderId, prefix)
                chapterRows.adoptOrphans(folderId, prefix)
            }
        }

    override suspend fun removeSeries(id: String) =
        write {
            db.transaction {
                chapterRows.deleteForSeries(id)
                seriesRows.deleteSeries(id)
            }
        }

    override suspend fun removeChapter(
        seriesId: String,
        chapterId: String,
    ) = write { chapterRows.deleteChapter(seriesId, chapterId) }

    private suspend fun <T> io(block: () -> T): T = withContext(dispatchers.io) { block() }

    // A write returns nothing; the query's own result is dropped.
    private suspend fun write(block: () -> Unit) = withContext(dispatchers.io) { block() }

    private fun series(
        id: String,
        title: String,
        author: String?,
        summary: String?,
        coverFile: String?,
        medium: String,
        coverCheckVersion: Long?,
        sourceFolderId: String?,
        sourceDirKey: String?,
        createdAt: Long,
    ) = ImportedSeries(
        id,
        title,
        author,
        summary,
        coverFile,
        LocalMedium.ofStored(medium),
        coverCheckVersion?.toInt(),
        sourceFolderId,
        sourceDirKey,
        createdAt,
    )

    private fun chapter(
        id: String,
        seriesId: String,
        title: String,
        number: Double,
        format: String,
        pageCount: Long?,
        isProse: Long,
        byteSize: Long,
        sourceFileName: String?,
        sourceFolderId: String?,
        sourceKey: String?,
        sourceFingerprint: String?,
        sourceMissing: Long,
        createdAt: Long,
    ) = ImportedChapter(
        id,
        seriesId,
        title,
        number,
        ImportedFormat.ofStored(format),
        pageCount?.toInt(),
        isProse != 0L,
        byteSize,
        sourceFileName,
        sourceFolderId,
        sourceKey,
        sourceFingerprint,
        sourceMissing != 0L,
        createdAt,
    )
}
