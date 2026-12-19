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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import moe.boundless.core.model.library.CoverMarks
import moe.boundless.feature.browse.catalog.CatalogCard
import moe.boundless.feature.browse.catalog.MergedCatalogueEvent
import moe.boundless.ui.app.CardMenuEntry
import moe.boundless.ui.app.LocalCopyText
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.LocalTitleMenu
import moe.boundless.ui.app.library.CellCaption
import moe.boundless.ui.app.library.ChipCorner
import moe.boundless.ui.app.library.CornerItem
import moe.boundless.ui.app.library.CoverShape
import moe.boundless.ui.app.library.GridRecipes
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.browse_episode_count
import moe.boundless.ui.app.resources.catalogue_card_meta
import moe.boundless.ui.app.resources.catalogue_card_more_description
import moe.boundless.ui.app.resources.catalogue_card_more_sources
import moe.boundless.ui.app.resources.catalogue_open_title
import moe.boundless.ui.app.resources.catalogue_reveal_cover
import moe.boundless.ui.app.resources.search_copy_title
import moe.boundless.ui.mint.CoverTag
import moe.boundless.ui.mint.MintColors
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** The marks of a cover of the merged catalogue: it has no library to say which titles are saved, so the defaults stand. */
private val NoMarks = CoverMarks()

/** What a cover of the merged catalogue needs from its page: what a tap does. */
@Immutable
internal class CatalogueCellContext(
    val onTap: (CatalogCard) -> Unit,
)

/** The lines of the menu of a card of the merged catalogue, in order. */
internal enum class CatalogueAction { Open, Reveal, Copy }

/** What each line of a catalogue card's menu is, and what a tap on the card asks. Pure, so a test pins it. */
internal object CatalogueCardRules {
    /** A hidden cover offers to be shown and not opened; copying the name is offered where the host [canCopy]. */
    fun linesOf(
        hidden: Boolean,
        canCopy: Boolean,
    ): List<CatalogueAction> =
        buildList {
            add(if (hidden) CatalogueAction.Reveal else CatalogueAction.Open)
            if (canCopy) add(CatalogueAction.Copy)
        }

    /** How many more sources hold the work than the one whose copy shows. */
    fun moreSources(card: CatalogCard): Int = (card.sourceCount - 1).coerceAtLeast(0)

    /** The first fact the sources gave of a card to put after its source: its episodes, else (a film too) the year it came out. */
    fun factOf(card: CatalogCard): CatalogueFact {
        val count = card.chapterCount
        val year = card.year
        return when {
            count != null && count > 1 -> CatalogueFact.Episodes(count)
            year != null -> CatalogueFact.Year(year)
            else -> CatalogueFact.None
        }
    }

    /** What a tap on [card] asks: a hidden cover is shown first, a shown one is opened. */
    fun tapEvent(card: CatalogCard): MergedCatalogueEvent =
        if (card.coverBlurred) MergedCatalogueEvent.Reveal(card) else MergedCatalogueEvent.Open(card)
}

/** The fact that stands after the source under a card's title. */
internal sealed interface CatalogueFact {
    data class Episodes(
        val count: Int,
    ) : CatalogueFact

    data class Year(
        val year: Int,
    ) : CatalogueFact

    data object None : CatalogueFact
}

/** The line under a card's title: its source, then the fact its sources gave when they gave one. */
@Composable
private fun catalogueMeta(card: CatalogCard): String {
    val fact =
        when (val fact = CatalogueCardRules.factOf(card)) {
            is CatalogueFact.Episodes -> pluralStringResource(Res.plurals.browse_episode_count, fact.count, fact.count)
            is CatalogueFact.Year -> fact.year.toString()
            CatalogueFact.None -> null
        }
    return if (fact == null) card.sourceName else stringResource(Res.string.catalogue_card_meta, card.sourceName, fact)
}

/** The "+2" chip of a card that more sources hold, as an item for the corner stacks of its cover. */
@Composable
private fun moreChip(card: CatalogCard): List<CornerItem> {
    val more = CatalogueCardRules.moreSources(card)
    if (more <= 0) return emptyList()
    val text = stringResource(Res.string.catalogue_card_more_sources, more)
    val words = pluralStringResource(Res.plurals.catalogue_card_more_description, more, more)
    return listOf(CornerItem(ChipCorner.BottomEnd) { CoverTag(text, Modifier.semantics { contentDescription = words }) })
}

/**
 * What makes a card of the merged catalogue a target: its test tag, a tap that goes to [CatalogueCellContext.onTap] and, where the
 * platform has a right click, the menu [CatalogueCardRules] gives. The whole of [content] is one element to a screen reader.
 */
@Composable
internal fun CatalogueTarget(
    card: CatalogCard,
    context: CatalogueCellContext,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val hidden = card.coverBlurred
    val wrap = LocalTitleMenu.current
    val copy = LocalCopyText.current
    val openWords = stringResource(Res.string.catalogue_open_title)
    val revealWords = stringResource(Res.string.catalogue_reveal_cover)
    val copyWords = stringResource(Res.string.search_copy_title)
    val menu: () -> List<CardMenuEntry> = {
        CatalogueCardRules.linesOf(hidden, canCopy = copy != null).map { line ->
            when (line) {
                CatalogueAction.Open -> CardMenuEntry(openWords) { context.onTap(card) }
                CatalogueAction.Reveal -> CardMenuEntry(revealWords) { context.onTap(card) }
                CatalogueAction.Copy -> CardMenuEntry(copyWords) { copy?.invoke(card.title) }
            }
        }
    }
    wrap(menu) {
        Box(
            modifier
                .testTag(CatalogueTags.card(card.id))
                .clickable(onClickLabel = if (hidden) revealWords else openWords, role = Role.Button) { context.onTap(card) }
                .semantics(mergeDescendants = true) {},
        ) { content() }
    }
}

/**
 * One work of the merged catalogue: its cover with its status and rating, "+2" at its foot when two more sources hold it, then the
 * title on two lines and the source it comes from with how long it runs.
 */
@Composable
internal fun CatalogueCell(
    card: CatalogCard,
    context: CatalogueCellContext,
    modifier: Modifier = Modifier,
) {
    val hidden = card.coverBlurred
    val cover = LocalCover.current
    val chip = moreChip(card)
    val meta = catalogueMeta(card)
    CatalogueTarget(card, context, modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(GridRecipes.COVER_ASPECT)
                    .clip(CoverShape)
                    .background(MintColors.Surface),
            ) {
                cover(card.cover, hidden, Modifier.fillMaxSize())
                BrowseCoverBadges(card.rating, card.status, card.chapterCount, hidden, inLibrary = false, marks = NoMarks, extra = chip)
            }
            CellCaption(title = card.title, source = meta, info = null)
        }
    }
}
