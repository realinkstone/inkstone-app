package moe.boundless.desktop.ui.tabs

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import moe.boundless.core.model.library.LibraryRow
import moe.boundless.feature.library.tabs.UpdatesDay
import moe.boundless.feature.library.tabs.UpdatesEvent
import moe.boundless.feature.library.tabs.UpdatesGroup
import moe.boundless.feature.library.tabs.UpdatesUiState
import moe.boundless.ui.app.CardMenuEntry
import moe.boundless.ui.app.LocalCopyText
import moe.boundless.ui.app.LocalTitleMenu
import moe.boundless.ui.app.updates.UpdatesScreen
import moe.boundless.ui.mint.MintTheme

/**
 * The Updates screen the way a platform hosts it, with fake covers. [copy] is the host's copy to the clipboard, null where there is
 * none, and [menu] hears the entries the host would put in the menu of a title.
 */
@Composable
internal fun UpdatesUnderTest(
    state: UpdatesUiState,
    onEvent: (UpdatesEvent) -> Unit = {},
    onBack: (() -> Unit)? = null,
    copy: ((String) -> Unit)? = null,
    menu: (List<CardMenuEntry>) -> Unit = {},
) {
    MintTheme {
        FakeCovers {
            CompositionLocalProvider(
                LocalCopyText provides copy,
                LocalTitleMenu provides { entries, row ->
                    menu(entries())
                    row()
                },
            ) {
                UpdatesScreen(state = state, onEvent = onEvent, onBack = onBack, animate = false)
            }
        }
    }
}

internal object MintUpdatesFixtures {
    private fun row(
        id: String,
        title: String,
        new: Int,
        pinned: Boolean = false,
    ): LibraryRow = TabsFixtures.libraryRow(id, new, title, pinned).copy(coverUrl = "https://img.example/$id.jpg")

    /** Ten titles over the four days, one of them pinned and one with a name too long for a line. */
    fun feed(): UpdatesUiState =
        UpdatesUiState(
            isLoaded = true,
            groups =
                listOf(
                    UpdatesGroup(
                        UpdatesDay.Today,
                        listOf(
                            row("a", "The Tower Beyond", 2, pinned = true),
                            row("b", "Quiet Harbor", 1),
                            row("c", "Re:Zero kara Hajimeru Isekai Seikatsu Ex", 7),
                        ),
                    ),
                    UpdatesGroup(
                        UpdatesDay.Yesterday,
                        listOf(row("d", "Frieren: Beyond Journey's End", 3), row("e", "A Silent Voice", 1)),
                    ),
                    UpdatesGroup(UpdatesDay.ThisWeek, listOf(row("f", "Blue Period", 4), row("g", "Kaiju No. 8", 2))),
                    UpdatesGroup(
                        UpdatesDay.Earlier,
                        listOf(row("h", "Last Light", 12), row("i", "Monster", 1), row("j", "Dandadan", 5)),
                    ),
                ),
            total = 10,
        )

    /** The same titles in one list under no day, as when the grouping is off. */
    fun ungrouped(): UpdatesUiState {
        val all = feed()
        return all.copy(groups = listOf(UpdatesGroup(null, all.groups.flatMap { it.rows })), groupByDate = false)
    }

    /** [count] titles of one day, enough to scroll. */
    fun many(count: Int): UpdatesUiState =
        UpdatesUiState(
            isLoaded = true,
            groups =
                listOf(
                    UpdatesGroup(UpdatesDay.Today, List(count) { row("m$it", "Many ${it + 1}", 1) }),
                    UpdatesGroup(UpdatesDay.Earlier, List(3) { row("o$it", "Old ${it + 1}", 2) }),
                ),
            total = count + 3,
        )
}
