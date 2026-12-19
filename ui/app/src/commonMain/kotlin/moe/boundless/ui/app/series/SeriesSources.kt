package moe.boundless.ui.app.series

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.feature.series.copies.ChapterScope
import moe.boundless.feature.series.copies.MergedChapterRow
import moe.boundless.feature.series.copies.SeriesCopiesEvent
import moe.boundless.feature.series.copies.SeriesCopiesUiState
import moe.boundless.feature.series.sources.SourcePill
import moe.boundless.feature.series.sources.SourcesEvent
import moe.boundless.feature.series.sources.SourcesUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.search
import moe.boundless.ui.app.resources.series_cancel
import moe.boundless.ui.app.resources.sources_all
import moe.boundless.ui.app.resources.sources_also_on
import moe.boundless.ui.app.resources.sources_current
import moe.boundless.ui.app.resources.sources_find
import moe.boundless.ui.app.resources.sources_finding
import moe.boundless.ui.app.resources.sources_link
import moe.boundless.ui.app.resources.sources_none_found
import moe.boundless.ui.app.resources.sources_on
import moe.boundless.ui.app.resources.sources_owner
import moe.boundless.ui.app.resources.sources_source
import moe.boundless.ui.app.resources.sources_this
import moe.boundless.ui.app.resources.sources_title
import moe.boundless.ui.app.resources.sources_unavailable
import moe.boundless.ui.app.resources.sources_unlink
import moe.boundless.ui.app.resources.sources_unlink_body
import moe.boundless.ui.app.resources.sources_unlink_title
import moe.boundless.ui.app.resources.track_no_results
import moe.boundless.ui.app.resources.track_search_hint
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import org.jetbrains.compose.resources.stringResource

/**
 * The same title on other sources, in the Info page: the ones linked to it (open, or unlink), a way to link another, and the copies
 * found by searching every installed source.
 */
@Composable
internal fun SourcesSection(
    sources: SourcesUiState?,
    onSources: (SourcesEvent) -> Unit,
    copies: SeriesCopiesUiState?,
    onCopies: (SeriesCopiesEvent) -> Unit,
    title: String,
) {
    val linked = sources?.takeIf { it.isAvailable }
    if (linked == null && copies == null) return
    Field(stringResource(Res.string.sources_title)) {
        linked?.pills?.forEach { pill -> PillLine(pill, onSources) }
        // Text actions carry 6 dp of their own padding: pulled out so their words line up with the gutter.
        Row(Modifier.offset(x = (-6).dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (linked != null) MintTextAction(stringResource(Res.string.sources_link), { onSources(SourcesEvent.StartLink(title)) })
            if (copies != null && !copies.found && !copies.isFinding) {
                MintTextAction(stringResource(Res.string.sources_find), { onCopies(SeriesCopiesEvent.Find) })
            }
        }
        if (copies != null) Copies(copies, onCopies)
    }
    linked?.let { SourcesOverlays(it, onSources) }
}

@Composable
private fun PillLine(
    pill: SourcePill,
    onEvent: (SourcesEvent) -> Unit,
) {
    val mark =
        when {
            !pill.isAvailable -> stringResource(Res.string.sources_unavailable)
            pill.isCurrent -> stringResource(Res.string.sources_current)
            pill.isOwner -> stringResource(Res.string.sources_owner)
            else -> null
        }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(enabled = pill.isAvailable && !pill.isCurrent, role = Role.Button) { onEvent(SourcesEvent.OpenSource(pill.series)) },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        BasicText(
            pill.label,
            Modifier.weight(1f),
            style = MintType.title(LocalMintFonts.current).copy(color = if (pill.isAvailable) MintColors.Bone else MintColors.Dim),
            maxLines = 1,
        )
        mark?.let { MonoLabel(it, color = if (pill.isCurrent) MintColors.Bone else MintColors.Dim) }
        if (!pill.isOwner) {
            MintTextAction(stringResource(Res.string.sources_unlink), {
                onEvent(SourcesEvent.AskUnlink(pill.series))
            }, Modifier.offset(x = 6.dp), tone = MintTone.Dim)
        }
    }
}

@Composable
private fun Copies(
    copies: SeriesCopiesUiState,
    onEvent: (SeriesCopiesEvent) -> Unit,
) {
    when {
        copies.isFinding -> {
            MonoLabel(stringResource(Res.string.sources_finding))
        }

        copies.found && copies.copies.isEmpty() -> {
            MonoLabel(stringResource(Res.string.sources_none_found))
        }

        copies.copies.isNotEmpty() -> {
            MonoLabel(stringResource(Res.string.sources_also_on), Modifier.padding(top = 8.dp))
            copies.copies.forEach { copy ->
                val note = listOfNotNull(copy.language?.uppercase(), copy.chapterCount?.let { "$it ch" }).joinToString(" / ")
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clickable(enabled = copy.isAvailable, role = Role.Button) { onEvent(SeriesCopiesEvent.OpenCopy(copy)) },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BasicText(copy.sourceName, Modifier.weight(1f), style = MintType.title(LocalMintFonts.current), maxLines = 1)
                    if (note.isNotEmpty()) MonoLabel(note)
                }
            }
        }
    }
}

/** The This source / All sources switch over the chapter list, shown once copies can be merged into it. */
@Composable
internal fun ScopeTabs(
    copies: SeriesCopiesUiState,
    onEvent: (SeriesCopiesEvent) -> Unit,
) {
    val labels =
        mapOf(
            ChapterScope.ThisSource to stringResource(Res.string.sources_this),
            ChapterScope.AllSources to stringResource(Res.string.sources_all),
        )
    MonoTabs(ChapterScope.entries, copies.scope, { labels.getValue(it) }, { onEvent(SeriesCopiesEvent.SetScope(it)) })
}

@Composable
private fun SourcesOverlays(
    state: SourcesUiState,
    onEvent: (SourcesEvent) -> Unit,
) {
    state.link?.let { link ->
        MintSheet(
            { onEvent(SourcesEvent.CancelLink) },
            title = stringResource(Res.string.sources_link),
            doneLabel = stringResource(Res.string.series_cancel),
        ) {
            MonoLabel(stringResource(Res.string.sources_source), Modifier.padding(bottom = 4.dp))
            link.candidates.forEach { candidate ->
                MintOptionRow(
                    candidate.name,
                    link.selected == candidate.sourceId,
                    { onEvent(SourcesEvent.SelectCandidate(candidate.sourceId)) },
                )
            }
            MintTextField(
                link.query,
                { onEvent(SourcesEvent.SetQuery(it)) },
                Modifier.fillMaxWidth().padding(top = 14.dp),
                placeholder = stringResource(Res.string.track_search_hint),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { if (link.canSearch) onEvent(SourcesEvent.Search) }),
                trailing = {
                    MintTextAction(
                        stringResource(Res.string.search),
                        { onEvent(SourcesEvent.Search) },
                        enabled = link.canSearch,
                    )
                },
            )
            link.error?.let { MonoLabel(it, Modifier.padding(top = 10.dp), color = MintColors.Error, maxLines = 3) }
            if (link.isSearching) MonoLabel(stringResource(Res.string.sources_finding), Modifier.padding(top = 10.dp))
            if (link.searched && !link.isSearching && link.results.isEmpty() && link.error == null) {
                MonoLabel(stringResource(Res.string.track_no_results), Modifier.padding(top = 10.dp))
            }
            link.results.forEach { result ->
                MintOptionRow(result.title, false, { onEvent(SourcesEvent.LinkResultTapped(result.series)) })
            }
        }
    }
    state.unlinking?.let { pill ->
        MintDialog(
            stringResource(Res.string.sources_unlink_title, pill.label),
            { onEvent(SourcesEvent.CancelUnlink) },
            message = stringResource(Res.string.sources_unlink_body),
        ) {
            MintTextAction(stringResource(Res.string.series_cancel), { onEvent(SourcesEvent.CancelUnlink) }, tone = MintTone.Dim)
            MintTextAction(stringResource(Res.string.sources_unlink), { onEvent(SourcesEvent.ConfirmUnlink) }, tone = MintTone.Accent)
        }
    }
}

/** A chapter in the all-sources list: drawn like the page's own rows, with the source it comes from in the meta line. */
@Composable
internal fun MergedLine(
    row: MergedChapterRow,
    date: String?,
    onOpen: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    val text = if (row.read) MintColors.Dim else MintColors.Bone
    Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onOpen)) {
        Hairline(Modifier.padding(horizontal = MintMetrics.Gutter))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = MintMetrics.Gutter, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val number = row.number.orEmpty()
            BasicText(
                number.ifEmpty { "-" },
                Modifier.width(56.dp),
                style = MintType.figure(fonts).copy(color = text, fontSize = 20.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (number.isEmpty() || !isPlainName(row.label, number)) {
                    BasicText(row.label, style = MintType.title(fonts).copy(color = text), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val meta =
                    listOfNotNull(stringResource(Res.string.sources_on, row.sourceName), date, row.scanlator?.takeIf { it.isNotBlank() })
                MonoLabel(meta.joinToString(" / "), maxLines = 1, color = if (row.elsewhere) MintColors.Body else MintColors.Dim)
            }
        }
    }
}
