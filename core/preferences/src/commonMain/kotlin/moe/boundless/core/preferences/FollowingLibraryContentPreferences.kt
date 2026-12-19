package moe.boundless.core.preferences

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.library.LibraryContentSettings

/**
 * The Library surface's actions as the Library reads them: the choices of the Content settings page. That page has one set of rows
 * and none for the Library, so a Library with a set of its own stayed on the defaults (mature blurred, restricted hidden) behind
 * choices no screen shows, and a reader who set every rating to Show still found mature covers blurred and restricted titles gone
 * from the Library. Until the page has a row for the Library, the Library follows the page. The two floors (a restricted title waits
 * for the unlock, a mature one for the sign in) are not part of this and still hold.
 *
 * [stored] still keeps the `library_*_action` keys, because a backup carries both sets and restores both, but nothing reads them.
 */
internal class FollowingLibraryContentPreferences(
    private val stored: LibraryContentPreferences,
    content: ContentPreferences,
) : LibraryContentPreferences {
    // The content settings also hold the unlock and the adult sources switch, so without this a write of either would wake every screen
    // that watches the Library rules.
    override val actions: Flow<LibraryContentSettings> =
        content.settings
            .map { LibraryContentSettings(it.unknownAction, it.matureAction, it.restrictedAction) }
            .distinctUntilChanged()

    override suspend fun setAction(
        rating: ContentRating,
        action: ContentAction,
    ) {
        stored.setAction(rating, action)
    }
}
