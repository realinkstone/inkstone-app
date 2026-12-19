package moe.boundless.ui.app.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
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
import moe.boundless.feature.search.LibrarySuggestion
import moe.boundless.ui.app.LocalCover
import moe.boundless.ui.app.library.CaptionMono
import moe.boundless.ui.app.library.CoverShape
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search_recent_clear
import moe.boundless.ui.app.resources.search_recent_clear_description
import moe.boundless.ui.app.resources.search_recent_remove
import moe.boundless.ui.app.resources.search_recent_title
import moe.boundless.ui.app.resources.search_recent_use
import moe.boundless.ui.app.resources.search_suggestion_open
import moe.boundless.ui.app.resources.search_suggestions_title
import moe.boundless.ui.mint.Cross
import moe.boundless.ui.mint.Entrances
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMarkButton
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.fadeUp
import moe.boundless.ui.mint.mintCaps
import moe.boundless.ui.mint.rememberEntrances
import org.jetbrains.compose.resources.stringResource

/** The numbers of the panels. Pure, so a test pins them. */
internal object PanelRecipes {
    /** The size a saved search is set at, in the display face; a long one wraps to a second line. */
    const val RECENT_SP = 26

    /** The least height of the row of a saved search, in dp. */
    const val RECENT_ROW_DP = 64

    /** The width of the cover of a suggestion in the strip, in dp. */
    const val STRIP_COVER_DP = 92
}

private const val THUMB_ASPECT = 2f / 3f

/** The tallest the Recent panel and the suggestions grow above a full screen state before they scroll. */
internal val PanelMaxHeight = 300.dp

/**
 * The searches the reader ran, newest first, shown while the field is empty: the Recent label with Clear, then each search in large
 * capitals with a cross that removes it. A tap on a row runs it. The rows rise in one after another, unless [animate] is off. The list
 * scrolls inside whatever height the caller gives it.
 */
@Composable
internal fun RecentPanel(
    queries: List<String>,
    onUse: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    entrances: Entrances = rememberEntrances(),
    animate: Boolean = false,
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = MintMetrics.Gutter)
            .padding(bottom = bottomInset)
            .testTag(SearchTags.RECENT_PANEL),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            MonoLabel(stringResource(Res.string.search_recent_title), Modifier.weight(1f).semantics { heading() })
            MintTextAction(
                stringResource(Res.string.search_recent_clear),
                onClear,
                Modifier.testTag(SearchTags.RECENT_CLEAR),
                description = stringResource(Res.string.search_recent_clear_description),
            )
        }
        Hairline()
        queries.forEachIndexed { index, query ->
            key(query) { RecentRow(index, query, onUse, onRemove, entrances, animate) }
        }
    }
}

@Composable
private fun RecentRow(
    index: Int,
    query: String,
    onUse: (String) -> Unit,
    onRemove: (String) -> Unit,
    entrances: Entrances,
    animate: Boolean,
) {
    val fonts = LocalMintFonts.current
    val useLabel = stringResource(Res.string.search_recent_use, query)
    val removeLabel = stringResource(Res.string.search_recent_remove, query)
    Column(Modifier.fadeUp(entrances, "recent:$query", index, animate)) {
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = PanelRecipes.RECENT_ROW_DP.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = PanelRecipes.RECENT_ROW_DP.dp)
                    .testTag(SearchTags.recent(index))
                    .clickable(onClickLabel = useLabel, role = Role.Button) { onUse(query) }
                    .padding(vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                BasicText(
                    query.mintCaps(),
                    style = MintType.display(fonts).copy(fontSize = PanelRecipes.RECENT_SP.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            MintMarkButton(removeLabel, { onRemove(query) }, Modifier.testTag(SearchTags.recentRemove(index))) {
                Cross(MintColors.Dim, Modifier.size(11.dp))
            }
        }
        Hairline()
    }
}

/**
 * The saved titles that match what the reader typed, under the In your library label: a strip of covers, each with its title and its
 * source under it, which scrolls across. The holder keeps hidden and blurred titles out, so no cover here is blurred. A tap opens the
 * title.
 */
@Composable
internal fun SuggestionsPanel(
    items: List<LibrarySuggestion>,
    onOpen: (LibrarySuggestion) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().testTag(SearchTags.SUGGESTIONS), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        MonoLabel(stringResource(Res.string.search_suggestions_title), Modifier.padding(top = 10.dp).semantics { heading() })
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items.forEach { suggestion -> key(suggestion.series) { SuggestionTile(suggestion, onOpen) } }
        }
        Hairline()
    }
}

@Composable
private fun SuggestionTile(
    suggestion: LibrarySuggestion,
    onOpen: (LibrarySuggestion) -> Unit,
) {
    val fonts = LocalMintFonts.current
    val cover = LocalCover.current
    val openLabel = stringResource(Res.string.search_suggestion_open, suggestion.title)
    Column(
        Modifier
            .width(PanelRecipes.STRIP_COVER_DP.dp)
            .testTag(SearchTags.suggestion(suggestion.series.sourceId, suggestion.series.mangaId))
            .clickable(onClickLabel = openLabel, role = Role.Button) { onOpen(suggestion) },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(THUMB_ASPECT)
                .clip(CoverShape)
                .background(MintColors.Surface),
        ) {
            cover(suggestion.cover, false, Modifier.fillMaxSize())
        }
        BasicText(
            suggestion.title,
            style = MintType.title(fonts).copy(fontSize = 13.sp, lineHeight = 17.sp),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        CaptionMono(suggestion.sourceLabel)
    }
}
