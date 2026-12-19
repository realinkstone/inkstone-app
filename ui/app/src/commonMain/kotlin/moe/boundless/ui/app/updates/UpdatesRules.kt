package moe.boundless.ui.app.updates

import moe.boundless.core.model.library.LibraryRow
import moe.boundless.core.model.library.UpdatesFeedSettings
import moe.boundless.feature.library.tabs.UpdatesUiState

/** What the body of the Updates screen shows. */
internal enum class UpdatesBody {
    /** The feed is not read yet. */
    Loading,

    /** The feed is read and holds nothing. */
    Empty,

    /** The feed has titles. */
    List,
}

/** What the line under the name says. */
internal sealed interface UpdatesSubtitle {
    /** No title has new episodes. */
    data object CaughtUp : UpdatesSubtitle

    /** [count] titles have new episodes. */
    data class Titles(
        val count: Int,
    ) : UpdatesSubtitle
}

/** The rules of the Updates screen. */
internal object UpdatesRules {
    fun bodyOf(state: UpdatesUiState): UpdatesBody =
        when {
            !state.isLoaded -> UpdatesBody.Loading
            state.groups.isEmpty() -> UpdatesBody.Empty
            else -> UpdatesBody.List
        }

    /** The line under the name: nothing before the feed is read, then how many titles have new episodes. */
    fun subtitleOf(state: UpdatesUiState): UpdatesSubtitle? =
        when {
            !state.isLoaded -> null
            state.total == 0 -> UpdatesSubtitle.CaughtUp
            else -> UpdatesSubtitle.Titles(state.total)
        }

    /** The key of a row: a title is in the feed once, so its source and id name it. */
    fun rowKey(row: LibraryRow): String = "row:${row.series.sourceId}:${row.series.mangaId}"

    /** The limits the feed offers, in the order they are listed. */
    val limits: List<Int> = UpdatesFeedSettings.LIMITS
}
