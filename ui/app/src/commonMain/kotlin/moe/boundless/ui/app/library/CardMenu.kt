package moe.boundless.ui.app.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import moe.boundless.feature.library.LibraryCard
import moe.boundless.feature.library.LibraryEvent
import moe.boundless.ui.app.CardMenuEntry
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.library_menu_cancel_selection
import moe.boundless.ui.app.resources.library_menu_deselect
import moe.boundless.ui.app.resources.library_menu_edit_details
import moe.boundless.ui.app.resources.library_menu_open
import moe.boundless.ui.app.resources.library_menu_resume
import moe.boundless.ui.app.resources.library_menu_select
import moe.boundless.ui.app.resources.library_menu_select_all
import org.jetbrains.compose.resources.stringResource

/** What the menu of a title needs to know about the screen around it. The Library provides it. */
@Immutable
internal class CardMenuContext(
    val pickedCount: Int,
    val send: (LibraryEvent) -> Unit,
)

internal val LocalCardMenuContext = compositionLocalOf<CardMenuContext?> { null }

/** The words of the menu lines, read once for a cover. */
@Immutable
internal class CardMenuLabels(
    val open: String,
    val resume: String,
    val editDetails: String,
    val select: String,
    val deselect: String,
    val selectAll: String,
    val cancelSelection: String,
)

/** The lines of the menu a right click on a title opens. */
internal object CardMenuRules {
    fun entries(
        card: LibraryCard,
        selecting: Boolean,
        selected: Boolean,
        pickedCount: Int,
        labels: CardMenuLabels,
        send: (LibraryEvent) -> Unit,
    ): List<CardMenuEntry> =
        if (selecting) {
            buildList {
                add(CardMenuEntry(if (selected) labels.deselect else labels.select) { send(LibraryEvent.ToggleSelected(card.key)) })
                // Edit Details is for one title at a time: the one picked, when it is the only one.
                if (selected && pickedCount == 1) add(CardMenuEntry(labels.editDetails) { send(LibraryEvent.EditDetails) })
                add(CardMenuEntry(labels.selectAll) { send(LibraryEvent.SelectAll) })
                add(CardMenuEntry(labels.cancelSelection) { send(LibraryEvent.ClearSelection) })
            }
        } else {
            listOf(
                CardMenuEntry(labels.open) {
                    send(if (card.coverBlurred) LibraryEvent.RevealCover(card.key) else LibraryEvent.OpenTitle(card.key))
                },
                CardMenuEntry(labels.resume, enabled = !card.coverBlurred) { send(LibraryEvent.Resume(card.key)) },
                CardMenuEntry(labels.editDetails) {
                    // The holder edits the one title that is picked, so the right click picks this one first.
                    send(LibraryEvent.StartSelection(card.key))
                    send(LibraryEvent.EditDetails)
                },
                CardMenuEntry(labels.select) { send(LibraryEvent.StartSelection(card.key)) },
                CardMenuEntry(labels.selectAll) { send(LibraryEvent.SelectAll) },
            )
        }
}

/** The lines of the menu of [card], asked for when the platform opens it. Nothing when the screen around gave no context. */
@Composable
internal fun rememberCardMenu(
    card: LibraryCard,
    selecting: Boolean,
    selected: Boolean,
): () -> List<CardMenuEntry> {
    val context = LocalCardMenuContext.current
    val labels =
        CardMenuLabels(
            open = stringResource(Res.string.library_menu_open),
            resume = stringResource(Res.string.library_menu_resume),
            editDetails = stringResource(Res.string.library_menu_edit_details),
            select = stringResource(Res.string.library_menu_select),
            deselect = stringResource(Res.string.library_menu_deselect),
            selectAll = stringResource(Res.string.library_menu_select_all),
            cancelSelection = stringResource(Res.string.library_menu_cancel_selection),
        )
    return remember(card, selecting, selected, context, labels.open) {
        {
            if (context == null) {
                emptyList()
            } else {
                CardMenuRules.entries(card, selecting, selected, context.pickedCount, labels, context.send)
            }
        }
    }
}
