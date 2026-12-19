package moe.boundless.feature.library.tabs

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.LibraryVisibility
import moe.boundless.core.model.library.forLibrary
import moe.boundless.core.model.security.SafetySurface
import moe.boundless.core.preferences.LibraryContentPreferences
import moe.boundless.data.content.ContentAccess
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.feature.library.screen.LibraryGate

/** The content rules of the Library as a rule the pages are asked with, so the extra tabs hide what the Library hides. */
internal fun libraryVisibility(
    content: ContentAccess,
    libraryContent: LibraryContentPreferences,
    installed: InstalledSourceRepository,
    surface: SafetySurface? = null,
): Flow<LibraryVisibility> =
    combine(content.rules, libraryContent.actions, installed.installed) { rules, actions, sources ->
        LibraryGate.of(rules.forLibrary(actions), sources)
    }.distinctUntilChanged().map { it.visibilityFor(surface) }

/** [rows] kept to those [visibility] shows. */
internal fun List<LibraryRow>.visibleTo(visibility: LibraryVisibility): List<LibraryRow> = filter(visibility::isVisible)
