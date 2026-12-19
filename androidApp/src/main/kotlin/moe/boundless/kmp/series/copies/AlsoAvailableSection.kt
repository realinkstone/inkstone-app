package moe.boundless.kmp.series.copies

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.SeriesRef
import moe.boundless.core.model.design.TextRole
import moe.boundless.feature.series.copies.SeriesCopiesEvent
import moe.boundless.feature.series.copies.SeriesCopiesUiState
import moe.boundless.feature.series.copies.SeriesCopy
import moe.boundless.kmp.R
import moe.boundless.kmp.series.page.HeaderRecipes
import moe.boundless.kmp.series.page.metaLine
import moe.boundless.kmp.ui.components.AppSpinner
import moe.boundless.kmp.ui.panel.PanelCard
import moe.boundless.kmp.ui.panel.SecondaryTextButton
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.Dimens
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

private val CardWidth = 188.dp
private val CardMinHeight = 56.dp
private val SpinnerSize = 16.dp
private val ChevronSize = 20.dp
private const val UNAVAILABLE_ALPHA = 0.5f

/**
 * Also Available From: the other sources holding the title as a row of cards (source, language, chapters, a chevron), a Search
 * again button beside the heading, or with no copy a quiet Find button, a spinner while the sources are asked and a note when they
 * had none. It draws nothing until the catalogue has been read. A copy of a source that is off or gone is dimmed and does not open.
 */
@Composable
internal fun AlsoAvailableSection(
    ui: SeriesCopiesUi,
    modifier: Modifier = Modifier,
) {
    val state = ui.state
    if (!state.isLoaded && state.copies.isEmpty() && !state.isFinding) return
    val find: () -> Unit = remember(ui.onEvent) { { ui.onEvent(SeriesCopiesEvent.Find) } }
    Column(modifier = modifier.fillMaxWidth().padding(vertical = Dimens.spaceS).tag(CopiesTags.SECTION)) {
        if (state.copies.isEmpty()) {
            NoCopies(state = state, onFind = find)
        } else {
            CopiesHeader(count = state.copies.size, finding = state.isFinding, onFind = find)
            LazyRow(
                contentPadding = PaddingValues(horizontal = Dimens.screenGutter),
                horizontalArrangement = Arrangement.spacedBy(Dimens.gridSpacing),
            ) {
                items(state.copies, key = { "${it.series.sourceId}:${it.series.mangaId}" }, contentType = { "copy" }) { copy ->
                    CopyCard(copy = copy, onOpen = { ui.onEvent(SeriesCopiesEvent.OpenCopy(copy)) })
                }
            }
        }
    }
}

@Composable
private fun CopiesHeader(
    count: Int,
    finding: Boolean,
    onFind: () -> Unit,
) {
    val theme = MaterialTheme.panel
    val title = remember(theme) { theme.typography.style(TextRole.Title).copy(fontSize = HeaderRecipes.TITLE_SP.sp, color = theme.text) }
    val action = remember(theme) { theme.typography.style(TextRole.Caps) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = Dimens.screenGutter, end = Dimens.spaceXs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.catalogue_copies_count, count),
            style = title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        if (finding) {
            val label = stringResource(R.string.catalogue_finding)
            AppSpinner(
                modifier = Modifier.padding(horizontal = Dimens.spaceM).size(SpinnerSize).semantics { contentDescription = label },
                strokeWidth = 2.dp,
                color = theme.accent.tint,
            )
        } else {
            TextButton(onClick = onFind, modifier = Modifier.tag(CopiesTags.FIND_AGAIN)) {
                Text(text = stringResource(R.string.catalogue_find_again).uppercase(), style = action)
            }
        }
    }
}

/** No copy known: a spinner while the sources are asked, else the note when they had none, and the Find button. */
@Composable
private fun NoCopies(
    state: SeriesCopiesUiState,
    onFind: () -> Unit,
) {
    val theme = MaterialTheme.panel
    val note = remember(theme) { theme.typography.style(TextRole.RowSubtitle).copy(color = theme.textMuted) }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Dimens.screenGutter),
        verticalArrangement = Arrangement.spacedBy(Dimens.spaceS),
    ) {
        when {
            state.isFinding -> {
                Row(
                    modifier = Modifier.heightIn(min = 48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Dimens.spaceM),
                ) {
                    AppSpinner(modifier = Modifier.size(SpinnerSize), strokeWidth = 2.dp, color = theme.accent.tint)
                    Text(text = stringResource(R.string.catalogue_finding), style = note, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            else -> {
                if (state.found) {
                    Text(
                        text = stringResource(R.string.catalogue_find_none),
                        style = note,
                        modifier = Modifier.tag(CopiesTags.NOT_FOUND),
                    )
                }
                SecondaryTextButton(
                    label = stringResource(if (state.found) R.string.catalogue_find_again else R.string.catalogue_find),
                    onClick = onFind,
                    icon = Icons.Outlined.Search,
                    dense = true,
                    modifier = Modifier.tag(CopiesTags.FIND),
                )
            }
        }
    }
}

/** One copy: the source's name, its language and chapter count, and a chevron. A copy that cannot open is dimmed and says so. */
@Composable
private fun CopyCard(
    copy: SeriesCopy,
    onOpen: () -> Unit,
) {
    val theme = MaterialTheme.panel
    val nameStyle = remember(theme) { theme.typography.style(TextRole.RowLabel).copy(color = theme.text) }
    val metaStyle = remember(theme) { theme.typography.style(TextRole.RowSubtitle).copy(color = theme.textMuted) }
    val chapters = copy.chapterCount?.takeIf { it > 0 }?.let { stringResource(R.string.catalogue_copy_chapters, it) }
    val meta =
        if (copy.isAvailable) {
            metaLine(copy.language?.takeIf { it.isNotBlank() }?.uppercase(), chapters)
        } else {
            stringResource(R.string.catalogue_copy_unavailable)
        }
    val label = stringResource(R.string.catalogue_copy_open, copy.sourceName)
    PanelCard(
        modifier = Modifier.width(CardWidth).tag(CopiesTags.copy(copy.series.sourceId)),
        padding = PaddingValues(horizontal = Dimens.spaceM, vertical = Dimens.spaceS),
        onClick = if (copy.isAvailable) onOpen else null,
        onClickLabel = label,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = CardMinHeight).alpha(if (copy.isAvailable) 1f else UNAVAILABLE_ALPHA),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = copy.sourceName, style = nameStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (meta != null) Text(text = meta, style = metaStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (copy.isAvailable) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = theme.textMuted,
                    modifier = Modifier.size(ChevronSize),
                )
            }
        }
    }
}

private fun previewCopy(
    id: String,
    available: Boolean = true,
) = SeriesCopy(SeriesRef(id, "m"), "Source $id With A Long Name", "en", 120, "Title", available)

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun AlsoAvailableSectionPreview() =
    PreviewLooks {
        Column(verticalArrangement = Arrangement.spacedBy(Dimens.spaceL)) {
            AlsoAvailableSection(
                ui =
                    SeriesCopiesUi(
                        SeriesCopiesUiState(isLoaded = true, copies = listOf(previewCopy("a"), previewCopy("b", available = false))),
                        {},
                    ),
            )
            AlsoAvailableSection(ui = SeriesCopiesUi(SeriesCopiesUiState(isLoaded = true, found = true), {}))
        }
    }
