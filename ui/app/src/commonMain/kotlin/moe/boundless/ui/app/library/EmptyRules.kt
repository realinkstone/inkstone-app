package moe.boundless.ui.app.library

import androidx.compose.runtime.Immutable
import moe.boundless.feature.library.LibraryEmptyReason
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_empty_all_hidden
import moe.boundless.ui.app.resources.library_empty_browse
import moe.boundless.ui.app.resources.library_empty_clear
import moe.boundless.ui.app.resources.library_empty_import
import moe.boundless.ui.app.resources.library_empty_no_matches
import moe.boundless.ui.app.resources.library_empty_no_matches_search
import moe.boundless.ui.app.resources.library_empty_no_titles
import moe.boundless.ui.app.resources.library_empty_no_titles_note
import moe.boundless.ui.app.resources.library_empty_tab
import org.jetbrains.compose.resources.StringResource

/** What an empty state's button does. The view maps it to a callback. */
internal enum class EmptyAction {
    /** Opens the Browse tab. */
    Browse,

    /** Sends `ClearFilters`. */
    ClearFilters,

    /** Opens the Local Files page, where files are imported. */
    ImportFiles,
}

/** The words and the action of one empty state. [text] fills the `%1$s` of [titleRes] when it has one; [noteRes] sits under the title. */
@Immutable
internal data class EmptySpec(
    val titleRes: StringResource,
    val text: String? = null,
    val noteRes: StringResource? = null,
    val action: EmptyAction? = null,
    val actionRes: StringResource? = null,
    val secondary: EmptyAction? = null,
    val secondaryRes: StringResource? = null,
)

/** Which empty state a reason shows. */
internal object EmptyRules {
    /** The state for [reason]. A search that matches nothing is quoted back; any other narrowing says "your filters". */
    fun of(
        reason: LibraryEmptyReason,
        search: String,
    ): EmptySpec =
        when (reason) {
            LibraryEmptyReason.NoTitles -> {
                EmptySpec(
                    Res.string.library_empty_no_titles,
                    noteRes = Res.string.library_empty_no_titles_note,
                    action = EmptyAction.Browse,
                    actionRes = Res.string.library_empty_browse,
                    secondary = EmptyAction.ImportFiles,
                    secondaryRes = Res.string.library_empty_import,
                )
            }

            LibraryEmptyReason.TabEmpty -> {
                EmptySpec(Res.string.library_empty_tab)
            }

            LibraryEmptyReason.NoMatches -> {
                val quoted = search.trim()
                if (quoted.isEmpty()) {
                    EmptySpec(
                        Res.string.library_empty_no_matches,
                        action = EmptyAction.ClearFilters,
                        actionRes = Res.string.library_empty_clear,
                    )
                } else {
                    EmptySpec(
                        Res.string.library_empty_no_matches_search,
                        text = quoted,
                        action = EmptyAction.ClearFilters,
                        actionRes = Res.string.library_empty_clear,
                    )
                }
            }

            LibraryEmptyReason.AllHidden -> {
                EmptySpec(Res.string.library_empty_all_hidden)
            }
        }
}
