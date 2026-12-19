package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.ContentSettings

/**
 * The reader's content choices, kept on the device. One source of truth: the Settings screen writes it, the content rules
 * of every screen read it, and the install lock reads [ContentSettings.unrestrictedUnlocked] from it, so the three can
 * never disagree.
 *
 * The three actions are the **browse surface** (Browse, Search and the series page), as `browseRatingActions` in the Flutter
 * store. The library slice keeps its own set beside them, as that store does, so the stored keys are `browse_*` and the
 * library's will be `library_*`. The adult sources switch and the unlock are not per surface.
 */
public interface ContentPreferences {
    /** The settings now and after every change. A fresh install is `ContentSettings()`. */
    public val settings: Flow<ContentSettings>

    /** Saves what to do with titles of [rating] when browsing. */
    public suspend fun setAction(
        rating: ContentRating,
        action: ContentAction,
    )

    /** Saves whether repository listings of restricted sources are offered. */
    public suspend fun setShowAdultSources(enabled: Boolean)

    /**
     * Only the account slice's redemption flow calls this. Nothing in the catalog, browse or series slice does, so
     * restricted content stays locked until that slice ships.
     */
    public suspend fun setUnrestrictedUnlocked(unlocked: Boolean)
}
