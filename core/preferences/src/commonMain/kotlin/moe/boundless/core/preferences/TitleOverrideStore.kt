package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.TitleOverrides

/**
 * The display titles and content ratings the reader gave their titles, as one document the Library, History, the series page, the
 * content rules and the backup all read, so an edit shows everywhere at once. It keeps the Flutter key `title_override_store_v1` and
 * its shape, so a backup imports as it is. It stays on this device: the iCloud snapshot leaves it out.
 */
public interface TitleOverrideStore {
    /** The overrides now and after every change. Only a real change is published. */
    public val overrides: Flow<TitleOverrides>

    /** Applies [change] to the stored overrides atomically. A change that returns its input writes nothing. */
    public suspend fun update(change: (TitleOverrides) -> TitleOverrides)
}

/** Saves the details of [series]: a blank [title] and a null [rating] remove the override. */
public suspend fun TitleOverrideStore.setDetails(
    series: SeriesRef,
    title: String?,
    rating: ContentRating?,
    now: Long,
) {
    update { it.setDetails(series, title, rating, now) }
}
