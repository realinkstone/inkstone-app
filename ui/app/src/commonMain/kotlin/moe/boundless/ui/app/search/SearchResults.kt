package moe.boundless.ui.app.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.library.CoverMarks
import moe.boundless.core.model.library.libraryKey
import moe.boundless.ui.app.CardMenuEntry
import moe.boundless.ui.app.LocalCopyText
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.LocalTitleMenu
import moe.boundless.ui.app.browse.BrowseCoverBadges
import moe.boundless.ui.app.library.CellCaption
import moe.boundless.ui.app.library.CoverShape
import moe.boundless.ui.app.library.GridRecipes
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_add_to_library
import moe.boundless.ui.app.resources.search_card_open
import moe.boundless.ui.app.resources.search_card_reveal
import moe.boundless.ui.app.resources.search_copy_title
import moe.boundless.ui.app.resources.search_remove_from_library
import moe.boundless.ui.app.resources.search_section_open
import moe.boundless.ui.mint.Arrow
import moe.boundless.ui.mint.Entrances
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.fadeUp
import org.jetbrains.compose.resources.stringResource

private const val BOTTOM_PADDING_DP = 24

/**
 * The results of every source in one lazy grid: a full width header per source and the cards of that source, keyed `h:<sourceId>` and
 * `c:<sourceId>:<mangaId>`. The columns come from [ColumnRules], so the same window gives the same columns on every platform;
 * [windowDp] is the width of the window, which decides how large a cover is, while the grid itself may be narrower beside the list of
 * sources. [bottomInset] keeps the last row clear of the bar at the foot of the app.
 */
@Composable
internal fun ResultsGrid(
    items: List<SearchGridItem>,
    gridState: LazyGridState,
    marks: CoverMarks,
    actions: SearchActions,
    windowDp: Double,
    bottomInset: Dp,
    entrances: Entrances,
    animate: Boolean,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val columns =
            remember(maxWidth, windowDp, marks.gridScale) {
                ColumnRules.columnsOf((maxWidth - MintMetrics.Gutter * 2).value.toDouble(), windowDp, marks.gridScale.toDouble())
            }
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            modifier = Modifier.fillMaxSize().testTag(SearchTags.GRID),
            state = gridState,
            contentPadding =
                PaddingValues(
                    start = MintMetrics.Gutter,
                    end = MintMetrics.Gutter,
                    top = 4.dp,
                    bottom = bottomInset + BOTTOM_PADDING_DP.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(ColumnRules.GAP_DOWN_DP.dp),
            horizontalArrangement = Arrangement.spacedBy(ColumnRules.GAP_ACROSS_DP.dp),
        ) {
            itemsIndexed(
                items,
                key = { _, item -> item.key },
                span = { _, item -> GridItemSpan(if (item.fullWidth) maxLineSpan else 1) },
                contentType = { _, item -> item.contentType },
            ) { position, item ->
                when (item) {
                    is SearchGridItem.Suggestions -> {
                        SuggestionsPanel(item.items, actions.onSuggestion)
                    }

                    is SearchGridItem.Header -> {
                        SectionHeader(item, actions.onHeader)
                    }

                    is SearchGridItem.Card -> {
                        ResultCard(item, marks, actions, Modifier.fadeUp(entrances, item.key, position % columns, animate))
                    }
                }
            }
        }
    }
}

/**
 * The header of a source's block: a rule, then its icon, its name in large type and how many results it has. It spans the grid, and
 * a tap opens the source's own page.
 */
@Composable
internal fun SectionHeader(
    item: SearchGridItem.Header,
    onOpen: (SearchGridItem.Header) -> Unit,
    modifier: Modifier = Modifier,
) {
    val fonts = LocalMintFonts.current
    val name = item.section.sourceName
    val count = item.count.text()
    val openLabel = stringResource(Res.string.search_section_open, name)
    Column(modifier.fillMaxWidth().padding(top = 14.dp)) {
        Hairline()
        Row(
            Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 64.dp)
                .testTag(SearchTags.section(item.section.sourceId))
                .clickable(onClickLabel = openLabel, role = Role.Button) { onOpen(item) },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SourceMark(name, item.icon, 28.dp)
            // The name and the count share what the mark and the arrow leave, and the name is the one that gives way.
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    name,
                    Modifier.weight(1f, fill = false).semantics { heading() },
                    style = MintType.figure(fonts).copy(fontSize = 20.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                MonoLabel(count)
            }
            Arrow(MintColors.Dim, Modifier.size(12.dp))
        }
    }
}

/** The icon of a source, or the first letter of its name on the surface colour while it has none. */
@Composable
internal fun SourceMark(
    name: String,
    icon: ImageRef?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val cover = LocalCover.current
    Box(
        modifier.size(size).clip(RoundedCornerShape(3.dp)).background(MintColors.Surface),
        contentAlignment = Alignment.Center,
    ) {
        if (icon != null) {
            cover(icon, false, Modifier.fillMaxSize())
        } else {
            val letter =
                name
                    .trim()
                    .firstOrNull()
                    ?.uppercaseChar()
                    ?.toString()
                    .orEmpty()
            val style = MintType.label(LocalMintFonts.current).copy(color = MintColors.Bone, fontSize = (size.value * 0.5f).sp)
            BasicText(letter, style = style)
        }
    }
}

/**
 * One result: the cover with its rating, status and In Library marks, the title on two lines and the length under it. A tap goes to
 * [SearchActions.onCard], which shows a blurred cover and opens a shown one; a right click, where the platform has one, opens the
 * menu [EventRules.menuOf] gives.
 */
@Composable
internal fun ResultCard(
    item: SearchGridItem.Card,
    marks: CoverMarks,
    actions: SearchActions,
    modifier: Modifier = Modifier,
) {
    val card = item.card
    val hidden = card.coverBlurred
    val cover = LocalCover.current
    val wrap = LocalTitleMenu.current
    val copy = LocalCopyText.current
    val saved = libraryKey(SeriesRef(item.sourceId, card.mangaId)) in marks.saved
    val inLibrary = marks.isInLibrary(item.sourceId, card.mangaId, card.rating)
    val openWords = stringResource(Res.string.search_card_open)
    val revealWords = stringResource(Res.string.search_card_reveal)
    val addWords = stringResource(Res.string.search_add_to_library)
    val removeWords = stringResource(Res.string.search_remove_from_library)
    val copyWords = stringResource(Res.string.search_copy_title)
    val length = item.length?.text().orEmpty()
    val library = actions.library
    val menu: () -> List<CardMenuEntry> = {
        EventRules.menuOf(hidden, saved, canSave = library != null, canCopy = copy != null).map { line ->
            when (line) {
                ResultAction.Open -> CardMenuEntry(openWords) { actions.onCard(item) }
                ResultAction.Reveal -> CardMenuEntry(revealWords) { actions.onCard(item) }
                ResultAction.Add -> CardMenuEntry(addWords) { library?.add(item.sourceId, card, actions.kind) }
                ResultAction.Remove -> CardMenuEntry(removeWords) { library?.remove(item.sourceId, card) }
                ResultAction.Copy -> CardMenuEntry(copyWords) { copy?.invoke(card.title) }
            }
        }
    }
    wrap(menu) {
        Column(
            modifier
                .fillMaxWidth()
                .testTag(SearchTags.card(item.sourceId, card.mangaId))
                .clickable(onClickLabel = if (hidden) revealWords else openWords, role = Role.Button) { actions.onCard(item) }
                .semantics(mergeDescendants = true) {},
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(GridRecipes.COVER_ASPECT)
                    .clip(CoverShape)
                    .background(MintColors.Surface),
            ) {
                cover(card.cover, hidden, Modifier.fillMaxSize())
                BrowseCoverBadges(card.rating, card.status, card.chapterCount, hidden, inLibrary, marks)
            }
            CellCaption(title = card.title, source = length, info = null)
        }
    }
}
