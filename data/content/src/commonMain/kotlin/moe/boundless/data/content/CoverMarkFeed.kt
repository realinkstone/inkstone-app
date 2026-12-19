package moe.boundless.data.content

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import moe.boundless.core.model.InstalledSource
import moe.boundless.core.model.library.CoverMarks
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.core.preferences.LibraryPreferences
import moe.boundless.data.library.LibraryRepository

/**
 * What the Library cards settings say about the covers of Browse and Search, now and after every change: the grid size and the In
 * Library mark, over the titles saved now, judged by the rules of the Library surface. A screen gives the installed sources, which
 * carry the floors and ratings those rules read.
 */
public class CoverMarkFeed(
    private val preferences: LibraryPreferences,
    private val libraryContent: LibraryContentPreferences,
    private val access: ContentAccess,
    private val library: LibraryRepository,
) {
    /** The marks now and after every change. [sources] is the installed list as the screen sees it. */
    public fun marks(sources: Flow<List<InstalledSource>>): Flow<CoverMarks> =
        combine(
            preferences.settings,
            library.observeSavedKeys(),
            access.rules,
            libraryContent.actions,
            sources,
        ) { settings, saved, rules, actions, installed ->
            CoverMarks.of(settings, saved).judging(rules, actions, installed)
        }
}
