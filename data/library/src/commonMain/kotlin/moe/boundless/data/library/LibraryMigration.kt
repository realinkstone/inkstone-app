package moe.boundless.data.library

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.core.model.migration.OldTitleData
import moe.boundless.core.model.migration.TitleCarryResult
import moe.boundless.core.model.migration.TitleMove

/**
 * Library Migration's writes (the Flutter `LibraryStore.migrateItem` and `MigrationCarryOver`): a title moves to another source's
 * copy of it and keeps what describes the reader's own relationship to it. Nothing here deletes the old title's read chapters,
 * history rows or tracker links, so a move can be undone by migrating back. Nothing throws: a failure is an
 * `AppError.Storage`, and cancellation is always rethrown.
 */
public interface LibraryMigration {
    /**
     * What the old title holds that a move can carry. [oldChapters] is the old source's chapter list when it could be fetched, empty
     * when not; with it the read chapters map to numbers, without it only the history rows and the numbers an import knew do.
     * Read before the library row moves.
     */
    public suspend fun gather(
        series: SeriesRef,
        oldChapters: List<SourceChapter>,
    ): Outcome<OldTitleData>

    /**
     * Replaces the saved title [TitleMove.old] with [TitleMove.target], in one transaction: the old row is removed (and its removal
     * recorded, so it syncs), and the new row keeps the shelves with their places, the pin, the date it was added, the tracker score,
     * the latest chapter date and the new chapter count. A reader chosen cover stays unless the target has one of its own. If the
     * target is already saved as a title of its own, that entry is left alone and only the old one is dropped. Success carries
     * whether the old title was saved.
     */
    public suspend fun move(move: TitleMove): Outcome<Boolean>

    /**
     * Carries the old title's data to the target as [options] allow, in one transaction: the chapters of [newChapters] whose number
     * the reader finished are marked read, the furthest history row is found again by number, and the tracker links are copied.
     * [newChapters] is null when the new source's list could not be fetched or was not needed.
     */
    public suspend fun carry(
        move: TitleMove,
        data: OldTitleData,
        newChapters: List<SourceChapter>?,
        options: MigrationOptions,
    ): Outcome<TitleCarryResult>
}
