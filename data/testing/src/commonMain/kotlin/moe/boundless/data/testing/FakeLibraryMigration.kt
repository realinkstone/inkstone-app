package moe.boundless.data.testing

import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceChapter
import moe.boundless.core.model.migration.MigrationOptions
import moe.boundless.core.model.migration.OldTitleData
import moe.boundless.core.model.migration.TitleCarryResult
import moe.boundless.core.model.migration.TitleMove
import moe.boundless.data.library.LibraryMigration

/** A [LibraryMigration] that remembers what it was asked, for a screen test. What it carries is what a test sets. */
public class FakeLibraryMigration : LibraryMigration {
    /** What [gather] answers, by title. A title not listed holds nothing. */
    public val data: MutableMap<SeriesRef, OldTitleData> = mutableMapOf()

    /** The moves, in order. */
    public val moves: MutableList<TitleMove> = mutableListOf()

    /** The chapter lists each [carry] was given, in order. */
    public val carriedChapters: MutableList<List<SourceChapter>?> = mutableListOf()

    /** The options each [carry] ran with, in order. */
    public val carriedOptions: MutableList<MigrationOptions> = mutableListOf()

    /** The old chapter lists [gather] was given, in order. */
    public val oldChapterLists: MutableList<List<SourceChapter>> = mutableListOf()

    /** What every [carry] reports. */
    public var carryResult: TitleCarryResult = TitleCarryResult(chaptersMarkedRead = 2, historyCarried = true)

    /** Titles that are not saved, so [move] reports nothing moved. */
    public val unsaved: MutableSet<SeriesRef> = mutableSetOf()

    override suspend fun gather(
        series: SeriesRef,
        oldChapters: List<SourceChapter>,
    ): Outcome<OldTitleData> {
        oldChapterLists += oldChapters
        return Outcome.Success(data[series] ?: OldTitleData(emptySet(), 0, null, null, null, emptyList()))
    }

    override suspend fun move(move: TitleMove): Outcome<Boolean> {
        if (move.old in unsaved) return Outcome.Success(false)
        moves += move
        return Outcome.Success(true)
    }

    override suspend fun carry(
        move: TitleMove,
        data: OldTitleData,
        newChapters: List<SourceChapter>?,
        options: MigrationOptions,
    ): Outcome<TitleCarryResult> {
        carriedChapters += newChapters
        carriedOptions += options
        return Outcome.Success(carryResult)
    }
}
