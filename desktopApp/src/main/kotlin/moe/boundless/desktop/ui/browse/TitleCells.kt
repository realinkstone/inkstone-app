package moe.boundless.desktop.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CollectionsBookmark
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.ContentRating
import moe.boundless.core.model.MangaStatus
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CoverMarks
import moe.boundless.core.model.library.PosterBadgeKind
import moe.boundless.core.model.library.libraryKey
import moe.boundless.desktop.ui.common.ContextMenuArea
import moe.boundless.desktop.ui.common.CoverTile
import moe.boundless.desktop.ui.common.MenuEntry
import moe.boundless.desktop.ui.common.RatingChip
import moe.boundless.desktop.ui.common.StatusChip
import moe.boundless.feature.browse.TitleCard
import moe.boundless.kmp.ui.panel.CornerBadgeStack
import moe.boundless.kmp.ui.panel.toStack
import moe.boundless.kmp.ui.theme.panel

private const val HIDDEN_MARK_ALPHA = 0.55f
private val CHIP_SHAPE_PADDING = 5.dp

/**
 * What a cover of a source needs from its page, kept in one value so a cell takes one parameter: which source it belongs to, the
 * marks of the Library cards settings (which titles are saved, where the badges sit), and what a click and the menu do.
 */
@Stable
internal class CoverContext(
    val sourceId: String,
    val marks: CoverMarks,
    val onTap: (TitleCard) -> Unit,
    val onSave: (TitleCard) -> Unit,
    val onUnsave: (TitleCard) -> Unit,
    val onCopy: (String) -> Unit,
    /** Saving and removing without a notice of their own, for the add button, whose toast says it with Undo. */
    val onSaveQuietly: (TitleCard) -> Unit = onSave,
    val onUnsaveQuietly: (TitleCard) -> Unit = onUnsave,
    val toast: UndoToast = UndoToast(),
) {
    /** Whether the library holds [card], whatever the In Library mark setting says. */
    fun saved(card: TitleCard): Boolean = libraryKey(SeriesRef(sourceId, card.mangaId)) in marks.saved

    /** Whether [card] wears the In Library mark: the setting is on, and the Library rules would show the title. */
    fun marked(card: TitleCard): Boolean = marks.isInLibrary(sourceId, card.mangaId, card.rating)

    /** The add button and the A key: saves [card] with a toast that can take it back, or removes a saved one. */
    fun quickToggle(card: TitleCard) {
        if (card.coverBlurred) return
        if (saved(card)) {
            onUnsaveQuietly(card)
            toast.show(BrowseText.removed(card.title)) { onSaveQuietly(card) }
        } else {
            onSaveQuietly(card)
            toast.show(BrowseText.addedToLibrary(card.title)) { onUnsaveQuietly(card) }
        }
    }

    /** The lines of the menu of a right click on [card]. A hidden cover offers to be shown first, and nothing that saves it. */
    fun menu(card: TitleCard): List<MenuEntry> =
        buildList {
            add(MenuEntry(if (card.coverBlurred) BrowseText.SHOW_COVER else BrowseText.OPEN_TITLE) { onTap(card) })
            if (!card.coverBlurred) {
                if (saved(card)) {
                    add(MenuEntry(BrowseText.REMOVE_FROM_LIBRARY) { onUnsave(card) })
                } else {
                    add(MenuEntry(BrowseText.ADD_TO_LIBRARY) { onSave(card) })
                }
            }
            add(MenuEntry(BrowseText.COPY_TITLE) { onCopy(card.title) })
        }
}

/**
 * One cover of a grid or a rail: the poster with its badges, the title and the chapter count under it, the lift and wash of the
 * pointer over it, and the menu of a right click. [modifier] sizes it.
 */
@Composable
internal fun TitleCell(
    card: TitleCard,
    context: CoverContext,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val chapters = card.shownChapterCount()
    ContextMenuArea(entries = { context.menu(card) }, modifier = modifier.testTag(BrowseTags.cell(card.mangaId))) {
        CoverTile(
            title = card.title,
            cover = card.cover,
            onClick = { context.onTap(card) },
            modifier = Modifier.fillMaxWidth(),
            meta = chapters?.let { BrowseText.chapters(it) },
            coverBlurred = card.coverBlurred,
            overlay = { CoverBadges(card, context, compact) },
        )
    }
}

/**
 * What a cover wears: its rating and status, each in the corner Card Badges gives it, the In Library mark, and a mark when hidden.
 * A [compact] cover, on a rail of small covers, wears only the marks that matter before opening it.
 */
@Composable
internal fun BoxScope.CoverBadges(
    card: TitleCard,
    context: CoverContext,
    compact: Boolean = false,
) {
    CoverBadges(card.rating, card.status, card.coverBlurred, context.marked(card), context.marks, compact)
}

/** The same badges for any title, from what they read: the rating, the status, whether the cover is hidden and whether it is saved. */
@Composable
internal fun BoxScope.CoverBadges(
    rating: ContentRating?,
    status: MangaStatus,
    blurred: Boolean,
    marked: Boolean,
    marks: CoverMarks,
    compact: Boolean = false,
) {
    CornerBadgeStack(Modifier.matchParentSize()) {
        if (!compact) {
            rating?.let { RatingChip(it, Modifier.corner(marks.cornerOf(PosterBadgeKind.ContentRating).toStack()), onCover = true) }
            StatusChip(status, Modifier.corner(marks.cornerOf(PosterBadgeKind.ReadingStatus).toStack()), onCover = true)
        }
        if (marked) InLibraryChip(Modifier.corner(marks.cornerOf(PosterBadgeKind.InLibrary).toStack()))
    }
    if (blurred) HiddenMark(Modifier.align(Alignment.Center))
}

/** The mark on a title that is already saved: a bookmarked stack in the accent, on a dark chip. */
@Composable
internal fun InLibraryChip(modifier: Modifier = Modifier) {
    val theme = MaterialTheme.panel
    Box(modifier.background(Color.Black.copy(alpha = HIDDEN_MARK_ALPHA), CircleShape).padding(CHIP_SHAPE_PADDING)) {
        Icon(Icons.Outlined.CollectionsBookmark, BrowseText.IN_LIBRARY, Modifier.size(14.dp), tint = theme.accent.tint)
    }
}

/** The mark on a cover the content settings hide: the picture under it is blurred, this says why and that a click shows it. */
@Composable
internal fun HiddenMark(modifier: Modifier) {
    Icon(
        Icons.Outlined.VisibilityOff,
        BrowseText.COVER_HIDDEN,
        modifier.background(Color.Black.copy(alpha = HIDDEN_MARK_ALPHA), CircleShape).padding(8.dp).size(24.dp),
        tint = Color.White,
    )
}

/** The toast at the foot of a catalog that offers to take back what was just done: one at a time, the newest in place of the last. */
@Stable
internal class UndoToast {
    var message by mutableStateOf<String?>(null)
        private set
    var serial by mutableIntStateOf(0)
        private set
    private var takeBack: (() -> Unit)? = null

    fun show(
        text: String,
        undo: () -> Unit,
    ) {
        message = text
        takeBack = undo
        serial++
    }

    fun undo() {
        takeBack?.invoke()
        dismiss()
    }

    fun dismiss() {
        message = null
        takeBack = null
    }
}
