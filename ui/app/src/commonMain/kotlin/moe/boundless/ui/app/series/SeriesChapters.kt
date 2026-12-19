package moe.boundless.ui.app.series

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.downloads.DownloadStatus
import moe.boundless.feature.series.ChapterRow
import moe.boundless.feature.series.ChapterSort
import moe.boundless.feature.series.DuplicateChoice
import moe.boundless.feature.series.SeriesEvent
import moe.boundless.feature.series.SeriesUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.series_all_groups
import moe.boundless.ui.app.resources.series_cancel
import moe.boundless.ui.app.resources.series_chapters
import moe.boundless.ui.app.resources.series_clear
import moe.boundless.ui.app.resources.series_delete
import moe.boundless.ui.app.resources.series_delete_downloads
import moe.boundless.ui.app.resources.series_done
import moe.boundless.ui.app.resources.series_download
import moe.boundless.ui.app.resources.series_download_all
import moe.boundless.ui.app.resources.series_download_next
import moe.boundless.ui.app.resources.series_download_unread
import moe.boundless.ui.app.resources.series_downloaded
import moe.boundless.ui.app.resources.series_duplicate_add
import moe.boundless.ui.app.resources.series_duplicate_body
import moe.boundless.ui.app.resources.series_duplicate_link
import moe.boundless.ui.app.resources.series_duplicate_title
import moe.boundless.ui.app.resources.series_failed_download
import moe.boundless.ui.app.resources.series_filter
import moe.boundless.ui.app.resources.series_filters_title
import moe.boundless.ui.app.resources.series_group
import moe.boundless.ui.app.resources.series_hide_read
import moe.boundless.ui.app.resources.series_locked
import moe.boundless.ui.app.resources.series_mark_read
import moe.boundless.ui.app.resources.series_mark_unread
import moe.boundless.ui.app.resources.series_merge
import moe.boundless.ui.app.resources.series_newest
import moe.boundless.ui.app.resources.series_oldest
import moe.boundless.ui.app.resources.series_order
import moe.boundless.ui.app.resources.series_queued
import moe.boundless.ui.app.resources.series_read
import moe.boundless.ui.app.resources.series_read_up_to
import moe.boundless.ui.app.resources.series_retry
import moe.boundless.ui.app.resources.series_search
import moe.boundless.ui.app.resources.series_search_hint
import moe.boundless.ui.app.resources.series_selected
import moe.boundless.ui.app.resources.series_star
import moe.boundless.ui.app.resources.series_starred
import moe.boundless.ui.app.resources.series_unstar
import moe.boundless.ui.app.resources.series_volumes
import moe.boundless.ui.app.resources.series_volumes_failed
import moe.boundless.ui.app.resources.series_which_chapter
import moe.boundless.ui.app.resources.series_which_gone
import moe.boundless.ui.app.resources.series_which_many
import moe.boundless.ui.mint.AccentDot
import moe.boundless.ui.mint.Hairline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintCheckRow
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintRing
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import moe.boundless.ui.mint.MonoTabs
import org.jetbrains.compose.resources.stringResource

/** What the chapter part of the page keeps while it is on screen: the open search, the open sheet, and the rows picked. */
@Stable
internal class ChapterPageState(
    searchText: String,
) {
    var searchOpen by mutableStateOf(searchText.isNotEmpty())
    var searchText by mutableStateOf(searchText)
    var sheet by mutableStateOf(ChapterSheet.None)
    val picked: SnapshotStateList<String> = emptyList<String>().toMutableStateList()
    val picking: Boolean get() = picked.isNotEmpty()

    fun toggle(id: String) {
        if (!picked.remove(id)) picked.add(id)
    }
}

internal enum class ChapterSheet { None, Filter, Download }

/** The line over the list: the order, search, filter (with a dot while something narrows it) and download. */
@Composable
internal fun ChapterTools(
    state: SeriesUiState,
    page: ChapterPageState,
    onEvent: (SeriesEvent) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter).padding(top = 6.dp)) {
        state.volumes?.let { volumes ->
            val labels = mapOf(false to stringResource(Res.string.series_chapters), true to stringResource(Res.string.series_volumes))
            MonoTabs(listOf(false, true), volumes.isShowing, { labels.getValue(it) }, { onEvent(SeriesEvent.SetShowVolumes(it)) })
        }
        // The actions carry 6 dp of their own: pulled out by it, their words meet the gutter at both ends.
        Row(
            Modifier.layout { measurable, constraints ->
                val bleed = 6.dp.roundToPx()
                val wide = constraints.maxWidth + bleed * 2
                val placeable = measurable.measure(constraints.copy(minWidth = wide, maxWidth = wide))
                layout(constraints.maxWidth, placeable.height) { placeable.place(-bleed, 0) }
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            val sort = state.filters.sort
            val next = if (sort == ChapterSort.NewestFirst) ChapterSort.OldestFirst else ChapterSort.NewestFirst
            val word = stringResource(if (sort == ChapterSort.NewestFirst) Res.string.series_newest else Res.string.series_oldest)
            MintTextAction(word + if (sort == ChapterSort.NewestFirst) " ↓" else " ↑", { onEvent(SeriesEvent.SetSort(next)) })
            Box(Modifier.weight(1f))
            MintTextAction(stringResource(Res.string.series_search), { page.searchOpen = !page.searchOpen }, dot = page.searchOpen)
            MintTextAction(stringResource(Res.string.series_filter), { page.sheet = ChapterSheet.Filter }, dot = state.filters.isNarrowing)
            if (state.canDownload) MintTextAction(stringResource(Res.string.series_download), { page.sheet = ChapterSheet.Download })
        }
        if (page.searchOpen) {
            MintTextField(
                page.searchText,
                {
                    page.searchText = it
                    onEvent(SeriesEvent.SearchChapters(it))
                },
                Modifier.fillMaxWidth().padding(bottom = 8.dp),
                placeholder = stringResource(Res.string.series_search_hint),
                trailing = {
                    MintTextAction(stringResource(Res.string.series_clear), {
                        page.searchText = ""
                        page.searchOpen = false
                        onEvent(SeriesEvent.SearchChapters(""))
                    }, tone = MintTone.Dim)
                },
            )
        }
    }
    when (page.sheet) {
        ChapterSheet.Filter -> FilterSheet(state, onEvent) { page.sheet = ChapterSheet.None }
        ChapterSheet.Download -> DownloadSheet(state, onEvent) { page.sheet = ChapterSheet.None }
        ChapterSheet.None -> Unit
    }
}

@Composable
private fun FilterSheet(
    state: SeriesUiState,
    onEvent: (SeriesEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    val filters = state.filters
    MintSheet(onDismiss, title = stringResource(Res.string.series_filters_title), doneLabel = stringResource(Res.string.series_done)) {
        SheetLabel(stringResource(Res.string.series_order))
        MintOptionRow(stringResource(Res.string.series_newest), filters.sort == ChapterSort.NewestFirst, {
            onEvent(SeriesEvent.SetSort(ChapterSort.NewestFirst))
        })
        MintOptionRow(stringResource(Res.string.series_oldest), filters.sort == ChapterSort.OldestFirst, {
            onEvent(SeriesEvent.SetSort(ChapterSort.OldestFirst))
        })
        SheetLabel(stringResource(Res.string.series_filter))
        MintCheckRow(stringResource(Res.string.series_hide_read), filters.hideRead, { onEvent(SeriesEvent.SetHideRead(it)) })
        if (state.chapters.hasDuplicates || filters.mergeDuplicates) {
            MintCheckRow(stringResource(Res.string.series_merge), filters.mergeDuplicates, { onEvent(SeriesEvent.SetMergeDuplicates(it)) })
        }
        if (state.chapters.scanlators.size > 1) {
            SheetLabel(stringResource(Res.string.series_group))
            MintOptionRow(stringResource(Res.string.series_all_groups), filters.scanlator == null, {
                onEvent(SeriesEvent.SelectScanlator(null))
            })
            state.chapters.scanlators.forEach { group ->
                MintOptionRow(group, filters.scanlator == group, { onEvent(SeriesEvent.SelectScanlator(group)) })
            }
        }
    }
}

@Composable
private fun DownloadSheet(
    state: SeriesUiState,
    onEvent: (SeriesEvent) -> Unit,
    onDismiss: () -> Unit,
) {
    MintSheet(onDismiss, title = stringResource(Res.string.series_download), doneLabel = stringResource(Res.string.series_done)) {
        fun send(event: SeriesEvent) {
            onEvent(event)
            onDismiss()
        }
        listOf(1, 5, 10).forEach { n ->
            MintOptionRow(stringResource(Res.string.series_download_next, n), false, { send(SeriesEvent.DownloadNext(n)) })
        }
        MintOptionRow(stringResource(Res.string.series_download_unread), false, { send(SeriesEvent.DownloadUnread) })
        MintOptionRow(stringResource(Res.string.series_download_all), false, { send(SeriesEvent.DownloadAll) })
        if (state.downloadedCount > 0) {
            MintOptionRow(stringResource(Res.string.series_delete_downloads), false, { send(SeriesEvent.DeleteAllDownloads) })
        }
    }
}

@Composable
private fun SheetLabel(text: String) {
    MonoLabel(text, Modifier.padding(top = 18.dp, bottom = 4.dp))
}

/** One chapter: its number in mono, the name and the date and group, and at the end what is true of it. Hold to pick. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ChapterLine(
    row: ChapterRow,
    date: String?,
    picked: Boolean,
    picking: Boolean,
    onOpen: () -> Unit,
    onPick: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    val accent = LocalMintAccent.current
    val text = if (row.isRead) MintColors.Dim else MintColors.Bone
    Column(
        Modifier
            .fillMaxWidth()
            .background(if (picked) accent.copy(alpha = 0.12f) else Color.Transparent)
            .semantics { if (picking) selected = picked }
            .combinedClickable(role = Role.Button, onLongClick = onPick, onClick = if (picking) onPick else onOpen)
            .testTag(SeriesTags.CHAPTER),
    ) {
        Hairline(Modifier.padding(horizontal = MintMetrics.Gutter))
        Row(
            Modifier.fillMaxWidth().heightIn(min = 64.dp).padding(horizontal = MintMetrics.Gutter, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // The number is the row's headline. The name follows only when it says more than "Chapter 12".
            val named = row.numberText.isEmpty() || !isPlainName(row.title, row.numberText)
            BasicText(
                row.numberText.ifEmpty { "-" },
                Modifier.width(56.dp),
                style = MintType.figure(fonts).copy(color = if (row.isResume) accent else text, fontSize = 20.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (named) {
                    BasicText(row.title, style = MintType.title(fonts).copy(color = text), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                val meta =
                    listOfNotNull(
                        if (row.isStarred) stringResource(Res.string.series_starred) else null,
                        date,
                        row.scanlator?.takeIf { it.isNotBlank() },
                        row.lockedCountdown,
                    ).joinToString(" / ")
                if (meta.isNotEmpty()) MonoLabel(meta, maxLines = 1, color = if (named || row.isRead) MintColors.Dim else MintColors.Body)
            }
            ChapterEnd(row)
        }
        if (row.progressFraction > 0.0 && !row.isRead) {
            Box(Modifier.padding(horizontal = MintMetrics.Gutter).fillMaxWidth().height(2.dp)) {
                Box(Modifier.fillMaxWidth(row.progressFraction.toFloat().coerceIn(0f, 1f)).height(2.dp).background(accent))
            }
        }
    }
}

/** A name that is only the number again, as most sources send it: "Chapter 12", "Ch. 12", "Episode 12". */
internal fun isPlainName(
    title: String,
    number: String,
): Boolean {
    val match = PLAIN_NAME.matchEntire(title.trim().lowercase()) ?: return false
    return match.groupValues[1] == number.lowercase()
}

private val PLAIN_NAME = Regex("""(?:chapter|ch|episode|ep|part)\.?\s*#?\s*([0-9][0-9.]*)""")

@Composable
private fun ChapterEnd(row: ChapterRow) {
    val download = row.download
    when {
        download?.status == DownloadStatus.Downloading -> MintRing(download.progress ?: 0f, Modifier.size(26.dp))
        download?.status == DownloadStatus.Queued -> MonoLabel(stringResource(Res.string.series_queued))
        download?.status == DownloadStatus.Failed -> MonoLabel(stringResource(Res.string.series_failed_download), color = MintColors.Error)
        row.lockedCountdown != null -> MonoLabel(stringResource(Res.string.series_locked))
        row.isResume -> AccentDot()
        download?.status == DownloadStatus.Completed -> MonoLabel(stringResource(Res.string.series_downloaded))
        row.isRead -> MonoLabel(stringResource(Res.string.series_read))
    }
}

/** The bar over the foot while rows are picked: how many, and what can be done to all of them. */
@Composable
internal fun PickBar(
    state: SeriesUiState,
    page: ChapterPageState,
    onEvent: (SeriesEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ids = page.picked.toList()
    val rows = state.chapters.rows.filter { it.id in ids }
    val done = { page.picked.clear() }
    Column(modifier.fillMaxWidth().background(MintColors.Page)) {
        Hairline()
        Row(
            Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            MonoLabel(stringResource(Res.string.series_selected, ids.size), color = MintColors.Bone)
            Box(Modifier.weight(1f))
            MintTextAction(stringResource(Res.string.series_cancel), done, Modifier.offset(x = 6.dp), tone = MintTone.Dim)
        }
        Row(
            // The actions carry 6 dp of their own, so their words line up with the count above.
            Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter - 6.dp).padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val anyUnread = rows.any { !it.isRead }
            MintTextAction(stringResource(if (anyUnread) Res.string.series_mark_read else Res.string.series_mark_unread), {
                onEvent(SeriesEvent.SetChaptersRead(ids, anyUnread))
                done()
            })
            if (ids.size == 1) {
                MintTextAction(stringResource(Res.string.series_read_up_to), {
                    onEvent(SeriesEvent.MarkReadUpTo(ids.single()))
                    done()
                })
                val starred = rows.singleOrNull()?.isStarred == true
                MintTextAction(stringResource(if (starred) Res.string.series_unstar else Res.string.series_star), {
                    onEvent(SeriesEvent.SetChapterStarred(ids.single(), !starred))
                    done()
                })
            }
            if (state.canDownload) {
                if (rows.any { it.download?.status == DownloadStatus.Completed }) {
                    MintTextAction(stringResource(Res.string.series_delete), {
                        onEvent(SeriesEvent.DeleteDownloads(ids))
                        done()
                    }, tone = MintTone.Error)
                } else {
                    MintTextAction(stringResource(Res.string.series_download), {
                        onEvent(SeriesEvent.DownloadChapters(ids))
                        done()
                    })
                }
            }
        }
    }
}

/** A volume of a title split into volumes: one line that opens it. */
@Composable
internal fun VolumesFailed(onEvent: (SeriesEvent) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = MintMetrics.Gutter, vertical = 20.dp)) {
        MonoLabel(stringResource(Res.string.series_volumes_failed))
        MintTextAction(stringResource(Res.string.series_retry), { onEvent(SeriesEvent.RetryVolumes) })
    }
}

/** The questions the page can put: which chapter to carry on from, and what to do with a title saved from another source. */
@Composable
internal fun SeriesQuestions(
    state: SeriesUiState,
    onEvent: (SeriesEvent) -> Unit,
) {
    state.chapterChoices?.let { choices ->
        MintSheet(
            { onEvent(SeriesEvent.DismissChapterChoices) },
            title = stringResource(Res.string.series_which_chapter),
            doneLabel = stringResource(Res.string.series_cancel),
        ) {
            val words = if (choices.ambiguous) Res.string.series_which_many else Res.string.series_which_gone
            BasicText(
                stringResource(words, choices.savedLabel),
                Modifier.padding(vertical = 8.dp),
                style = MintType.body(LocalMintFonts.current),
            )
            choices.choices.forEach { choice ->
                MintOptionRow(choice.title, choice.chapterId == choices.highlightChapterId, {
                    onEvent(SeriesEvent.ChooseChapter(choice.chapterId))
                })
            }
        }
    }
    state.duplicate?.let { prompt ->
        MintDialog(
            stringResource(Res.string.series_duplicate_title),
            { onEvent(SeriesEvent.ResolveDuplicate(DuplicateChoice.Cancel)) },
            message = stringResource(Res.string.series_duplicate_body, prompt.title, prompt.ownerLabel),
        ) {
            MintTextAction(stringResource(Res.string.series_cancel), {
                onEvent(SeriesEvent.ResolveDuplicate(DuplicateChoice.Cancel))
            }, tone = MintTone.Dim)
            MintTextAction(stringResource(Res.string.series_duplicate_add), {
                onEvent(SeriesEvent.ResolveDuplicate(DuplicateChoice.AddSeparate))
            })
            MintTextAction(stringResource(Res.string.series_duplicate_link), {
                onEvent(SeriesEvent.ResolveDuplicate(DuplicateChoice.LinkInstead))
            }, tone = MintTone.Accent)
        }
    }
}
