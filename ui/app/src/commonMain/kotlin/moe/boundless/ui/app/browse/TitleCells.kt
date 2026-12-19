package moe.boundless.ui.app.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CoverMarks
import moe.boundless.core.model.library.libraryKey
import moe.boundless.feature.browse.TitleCard
import moe.boundless.ui.app.CardMenuEntry
import moe.boundless.ui.app.LocalCopyText
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.LocalTitleMenu
import moe.boundless.ui.app.library.CellCaption
import moe.boundless.ui.app.library.CoverShape
import moe.boundless.ui.app.library.GridRecipes
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_episode_count
import moe.boundless.ui.app.resources.browse_hero_play
import moe.boundless.ui.app.resources.browse_hero_play_first
import moe.boundless.ui.app.resources.browse_open_title
import moe.boundless.ui.app.resources.browse_reveal_cover
import moe.boundless.ui.app.resources.search_add_to_library
import moe.boundless.ui.app.resources.search_copy_title
import moe.boundless.ui.app.resources.search_remove_from_library
import moe.boundless.ui.mint.MintColors
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * Saving a title to the library, or taking it out, from the menu of its cover, without opening its page. The host owns the write and
 * the notice that answers it; the In Library mark on the cover follows the library by itself.
 */
public interface BrowseLibraryActions {
    /** Saves [card] of the source [sourceId]. */
    public fun add(
        sourceId: String,
        card: TitleCard,
    )

    /** Takes [card] of the source [sourceId] out of the library. Its watch marks and history stay. */
    public fun remove(
        sourceId: String,
        card: TitleCard,
    )
}

/**
 * What a source's page asks of its host beyond the events of its state holder: the two ways to play a title, the library, and the
 * browser that finishes a security check ([onVerify] gets the origin of the site and answers whether the check cleared, so the page
 * can ask again; null where the host has none).
 */
@Immutable
public class SourceBrowseActions(
    /** Plays the title from where the viewer stopped, as the Play of the hero does. */
    public val onPlay: (TitleCard) -> Unit = {},
    /** Plays the title from its first episode. */
    public val onPlayFirst: (TitleCard) -> Unit = {},
    public val library: BrowseLibraryActions? = null,
    public val onVerify: (suspend (String) -> Boolean)? = null,
)

/**
 * What a cover of a source's page needs from its page, kept in one value so a cell takes one parameter: the source it belongs to, the
 * marks of the Library cards settings (which titles are saved, where the badges sit), and what a tap and the menu do.
 */
@Immutable
internal class TitleCellContext(
    val sourceId: String,
    val marks: CoverMarks,
    val onTap: (TitleCard) -> Unit,
    val actions: SourceBrowseActions,
)

/** The lines of the menu of a title, in order. */
internal enum class TitleAction { Open, Reveal, Play, PlayFirst, Add, Remove, Copy }

/** What each line of a cover's menu is. Pure, so a test pins it. */
internal object TitleMenuRules {
    /**
     * The lines of the menu of a title. A hidden cover offers to be shown first and nothing that plays or saves it; a saved title offers to
     * leave the library and any other to join it, when the host [canSave]; copying is offered where the host [canCopy].
     */
    fun linesOf(
        hidden: Boolean,
        saved: Boolean,
        canSave: Boolean,
        canCopy: Boolean,
    ): List<TitleAction> =
        buildList {
            add(if (hidden) TitleAction.Reveal else TitleAction.Open)
            if (!hidden) {
                add(TitleAction.Play)
                add(TitleAction.PlayFirst)
                if (canSave) add(if (saved) TitleAction.Remove else TitleAction.Add)
            }
            if (canCopy) add(TitleAction.Copy)
        }
}

/** The line under a title: how many episodes it has, else the year it came out, or nothing when the source said neither. */
@Composable
internal fun titleCaption(card: TitleCard): String? {
    val count = card.shownCount()
    return when {
        count != null -> pluralStringResource(Res.plurals.browse_episode_count, count, count)
        else -> card.year?.takeIf { it.isNotBlank() }
    }
}

/**
 * What makes a title a target: its test tag, a tap that goes to [TitleCellContext.onTap] (which shows a blurred cover and opens a
 * shown one) and, where the platform has a right click, the menu [TitleMenuRules] gives. The whole of [content] is one element to a
 * screen reader. Every shape a title takes (a cover with words under it, a row of the ledger, a landscape card) stands in this.
 */
@Composable
internal fun TitleTarget(
    card: TitleCard,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val hidden = card.coverBlurred
    val wrap = LocalTitleMenu.current
    val copy = LocalCopyText.current
    val saved = libraryKey(SeriesRef(context.sourceId, card.mangaId)) in context.marks.saved
    val openWords = stringResource(Res.string.browse_open_title)
    val revealWords = stringResource(Res.string.browse_reveal_cover)
    val playWords = stringResource(Res.string.browse_hero_play)
    val playFirstWords = stringResource(Res.string.browse_hero_play_first)
    val addWords = stringResource(Res.string.search_add_to_library)
    val removeWords = stringResource(Res.string.search_remove_from_library)
    val copyWords = stringResource(Res.string.search_copy_title)
    val library = context.actions.library
    val menu: () -> List<CardMenuEntry> = {
        TitleMenuRules.linesOf(hidden, saved, canSave = library != null, canCopy = copy != null).map { line ->
            when (line) {
                TitleAction.Open -> CardMenuEntry(openWords) { context.onTap(card) }
                TitleAction.Reveal -> CardMenuEntry(revealWords) { context.onTap(card) }
                TitleAction.Play -> CardMenuEntry(playWords) { context.actions.onPlay(card) }
                TitleAction.PlayFirst -> CardMenuEntry(playFirstWords) { context.actions.onPlayFirst(card) }
                TitleAction.Add -> CardMenuEntry(addWords) { library?.add(context.sourceId, card) }
                TitleAction.Remove -> CardMenuEntry(removeWords) { library?.remove(context.sourceId, card) }
                TitleAction.Copy -> CardMenuEntry(copyWords) { copy?.invoke(card.title) }
            }
        }
    }
    wrap(menu) {
        Box(
            modifier
                .testTag(BrowseTags.card(context.sourceId, card.mangaId))
                .clickable(onClickLabel = if (hidden) revealWords else openWords, role = Role.Button) { context.onTap(card) }
                .semantics(mergeDescendants = true) {},
        ) { content() }
    }
}

/** Whether [card] of the source in [context] is one the reader has saved, for its In Library mark. */
internal fun TitleCellContext.isInLibrary(card: TitleCard): Boolean = marks.isInLibrary(sourceId, card.mangaId, card.rating)

/**
 * One title as a cover with its rating, status and In Library marks and its words under it: the title on two lines and how long it
 * runs.
 */
@Composable
internal fun TitleCell(
    card: TitleCard,
    context: TitleCellContext,
    modifier: Modifier = Modifier,
) {
    val hidden = card.coverBlurred
    val cover = LocalCover.current
    val caption = titleCaption(card)
    TitleTarget(card, context, modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(GridRecipes.COVER_ASPECT)
                    .clip(CoverShape)
                    .background(MintColors.Surface),
            ) {
                cover(card.cover, hidden, Modifier.fillMaxSize())
                BrowseCoverBadges(card.rating, card.status, card.chapterCount, hidden, context.isInLibrary(card), context.marks)
            }
            CellCaption(title = card.title, source = caption, info = null)
        }
    }
}
