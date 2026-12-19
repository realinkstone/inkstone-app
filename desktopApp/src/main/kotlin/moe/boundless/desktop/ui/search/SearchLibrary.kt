package moe.boundless.desktop.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.search.SearchContentKind
import moe.boundless.data.library.LibraryRepository
import moe.boundless.data.sources.state.InstalledSourceRepository
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.feature.search.SearchResultCard
import moe.boundless.ui.app.search.SearchLibraryActions

/** The notices that answer the menu of a cover. */
internal object SearchLibraryNotices {
    const val FAILED = "Could not change your library. Try again."

    fun saved(title: String): String = "Added $title to your library."

    fun removed(title: String): String = "Removed $title from your library."
}

/**
 * Saves a result to the library, or removes it, from the menu of its cover, without opening its page. The write finishes even if the
 * reader leaves the tab meanwhile, and the answer is a notice. The In Library mark on the cover follows the library by itself.
 */
internal class SearchLibrary(
    private val library: LibraryRepository,
    private val installed: InstalledSourceRepository,
    private val scope: CoroutineScope,
    private val notify: (String) -> Unit,
) : SearchLibraryActions {
    override fun add(
        sourceId: String,
        card: SearchResultCard,
        kind: SearchContentKind,
    ) {
        scope.launch {
            val outcome =
                withContext(NonCancellable) {
                    val source = installed.get(sourceId)
                    if (source == null) null else library.add(SearchEntries.toNewEntry(card, source, kind))
                }
            notify(if (outcome is Outcome.Success) SearchLibraryNotices.saved(card.title) else SearchLibraryNotices.FAILED)
        }
    }

    override fun remove(
        sourceId: String,
        card: SearchResultCard,
    ) {
        scope.launch {
            val outcome = withContext(NonCancellable) { library.remove(listOf(SeriesRef(sourceId, card.mangaId))) }
            notify(if (outcome is Outcome.Success) SearchLibraryNotices.removed(card.title) else SearchLibraryNotices.FAILED)
        }
    }
}

/** The library actions of the window's library, answering through the window's notices. */
@Composable
internal fun rememberSearchLibrary(): SearchLibrary {
    val koin = LocalKoin.current
    val scope = rememberCoroutineScope()
    val notices = LocalNotices.current
    return remember(koin, scope, notices) {
        SearchLibrary(koin.get<LibraryRepository>(), koin.get<InstalledSourceRepository>(), scope, notices)
    }
}
