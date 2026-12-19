package moe.boundless.desktop.ui.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import moe.boundless.core.common.Outcome
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.SourceMedium
import moe.boundless.data.library.LibraryRepository
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.feature.browse.BrowseSourceItem
import moe.boundless.feature.browse.TitleCard

/**
 * Saves a title to the library, or removes it, from the menu of a cover, without opening its page. The write finishes even if the
 * reader leaves the page meanwhile, and the answer is a notice. The In Library mark on the cover follows the library by itself.
 */
internal class BrowseLibrary(
    private val library: LibraryRepository,
    private val scope: CoroutineScope,
    private val notify: (String) -> Unit,
) {
    /** Saves [card] of [source]. [medium] is the kind the reader is browsing, used for a source that has both. */
    fun add(
        card: TitleCard,
        source: BrowseSourceItem,
        medium: SourceMedium,
        announce: Boolean = true,
    ) {
        scope.launch {
            val outcome = withContext(NonCancellable) { library.add(card.toNewEntry(source, medium)) }
            if (outcome !is Outcome.Success) {
                notify(BrowseText.SAVE_FAILED)
            } else if (announce) {
                notify(BrowseText.saved(card.title))
            }
        }
    }

    /** Takes [card] of [source] out of the library. Its read marks and history stay. */
    fun remove(
        card: TitleCard,
        source: BrowseSourceItem,
        announce: Boolean = true,
    ) {
        scope.launch {
            val outcome = withContext(NonCancellable) { library.remove(listOf(SeriesRef(source.id, card.mangaId))) }
            if (outcome !is Outcome.Success) {
                notify(BrowseText.SAVE_FAILED)
            } else if (announce) {
                notify(BrowseText.removed(card.title))
            }
        }
    }
}

/** The library actions of the window's library, answering through the window's notices. */
@Composable
internal fun rememberBrowseLibrary(): BrowseLibrary {
    val koin = LocalKoin.current
    val scope = rememberCoroutineScope()
    val notices = LocalNotices.current
    return remember(koin, scope, notices) { BrowseLibrary(koin.get<LibraryRepository>(), scope, notices) }
}
