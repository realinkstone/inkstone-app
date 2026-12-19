package moe.boundless.data.library

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.LibraryMatch
import moe.boundless.core.model.library.LinkedSource
import moe.boundless.core.model.library.SourceBinding

/**
 * The copies other sources hold of a saved title (the Flutter `LibraryItem.linkedSources`). A link belongs to the saved title that
 * owns it and is removed with it. Failures come back as [Outcome.Failure] with an `AppError.Storage`; a read that returns a plain
 * value gives the empty answer when the database refuses, and nothing throws out of the module.
 */
public interface LinkedSources {
    /** The links of [owner] in the order they were made, now and after every change. */
    public fun observe(owner: SeriesRef): Flow<List<LinkedSource>>

    /**
     * What the Sources sheet of the page for [series] shows, now and after every change: null when [series] is neither a saved
     * title nor a copy linked to one. A copy bound to a title is shown with that title's other sources, so the reader can move
     * back and forth between them.
     */
    public fun observeBinding(series: SeriesRef): Flow<SourceBinding?>

    /**
     * Binds [link] to the saved title [owner]. Nothing changes, and success carries false, for an owner that is not saved, for the
     * owner's own source and title, and for a copy that is linked already. Matching is on source and manga id, never on the title,
     * because two sources' titles for one work are exactly the strings that cannot be trusted to line up.
     */
    public suspend fun add(
        owner: SeriesRef,
        link: LinkedSource,
    ): Outcome<Boolean>

    /** Unbinds [link] from [owner], and success carries whether a link was there. Nothing of either source is touched. */
    public suspend fun remove(
        owner: SeriesRef,
        link: SeriesRef,
    ): Outcome<Boolean>

    /**
     * The first saved title with the same title as [title] (see `linkTitleKey`) from a source other than [sourceId], or null.
     * It lets a save warn before it makes a second, unrelated entry for a work the reader already has.
     */
    public suspend fun matchFromOtherSource(
        title: String,
        sourceId: String,
    ): Outcome<LibraryMatch?>

    /** The saved title that owns the link to [copy], or null when none does. */
    public suspend fun ownerOf(copy: SeriesRef): SeriesRef?

    /** Every link, in the order of an export, for the backup. */
    public suspend fun all(): Outcome<Map<SeriesRef, List<LinkedSource>>>
}
