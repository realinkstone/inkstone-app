package moe.boundless.ui.app.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.reader.novel.MarksArrangement
import moe.boundless.core.model.reader.novel.MarksSort
import moe.boundless.core.model.reader.novel.MarksTab
import moe.boundless.core.model.reader.novel.NovelMark
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.rmarks_all
import moe.boundless.ui.app.resources.rmarks_bookmark
import moe.boundless.ui.app.resources.rmarks_bookmark_hint
import moe.boundless.ui.app.resources.rmarks_bookmarks
import moe.boundless.ui.app.resources.rmarks_by_chapter
import moe.boundless.ui.app.resources.rmarks_counter
import moe.boundless.ui.app.resources.rmarks_delete
import moe.boundless.ui.app.resources.rmarks_delete_message
import moe.boundless.ui.app.resources.rmarks_delete_title
import moe.boundless.ui.app.resources.rmarks_edit
import moe.boundless.ui.app.resources.rmarks_empty
import moe.boundless.ui.app.resources.rmarks_highlights
import moe.boundless.ui.app.resources.rmarks_name
import moe.boundless.ui.app.resources.rmarks_newest
import moe.boundless.ui.app.resources.rmarks_no_match
import moe.boundless.ui.app.resources.rmarks_note_add
import moe.boundless.ui.app.resources.rmarks_note_bookmark
import moe.boundless.ui.app.resources.rmarks_note_edit
import moe.boundless.ui.app.resources.rmarks_note_hint
import moe.boundless.ui.app.resources.rmarks_notes
import moe.boundless.ui.app.resources.rmarks_save
import moe.boundless.ui.app.resources.rmarks_search
import moe.boundless.ui.app.resources.rmarks_share
import moe.boundless.ui.app.resources.rmarks_title
import moe.boundless.ui.app.resources.rmarks_unavailable
import moe.boundless.ui.app.resources.rsheet_cancel
import moe.boundless.ui.app.resources.rsheet_clear
import moe.boundless.ui.app.resources.rsheet_done
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Test tags of the marks sheet. */
public object MarksSheetTags {
    public const val SHEET: String = "reader_marks_sheet"
    public const val SEARCH: String = "reader_marks_search"
    public const val SORT: String = "reader_marks_sort"
    public const val LIST: String = "reader_marks_list"
    public const val EMPTY: String = "reader_marks_empty"
    public const val NOTE_FIELD: String = "reader_marks_note_field"
    public const val NOTE_SAVE: String = "reader_marks_note_save"

    public fun mark(id: String): String = "reader_mark_$id"

    public fun tab(tab: MarksTab): String = "reader_marks_tab_${tab.name}"
}

/**
 * The notes, highlights and bookmarks of the title in Mint. The tab, sort and search are the sheet's own and [MarksArrangement] decides
 * the rows. A mark opens its place, is edited or named, deleted (asked first when it has a note) and shared as a card when it has text.
 */
@Composable
public fun MintMarksSheet(
    sheet: ReaderSheet.Marks,
    onEvent: (ReaderEvent) -> Unit,
    animate: Boolean = true,
) {
    var tab by rememberSaveable { mutableStateOf(MarksTab.All) }
    var sort by rememberSaveable { mutableStateOf(MarksSort.Chapter) }
    var query by rememberSaveable { mutableStateOf("") }
    var editing by remember { mutableStateOf<NovelMark?>(null) }
    var deleting by remember { mutableStateOf<NovelMark?>(null) }
    val shown = remember(sheet, tab, sort, query) { MarksArrangement.arrange(sheet.marks, tab, sort, sheet.chapters, query) }
    val unavailable = stringResource(Res.string.rmarks_unavailable)
    MintSheet(
        { onEvent(ReaderEvent.CloseSheet) },
        Modifier.testTag(MarksSheetTags.SHEET),
        stringResource(Res.string.rmarks_title),
        animate = animate,
        scrolls = false,
        headerActions = {
            MintTextAction(
                stringResource(if (sort == MarksSort.Chapter) Res.string.rmarks_by_chapter else Res.string.rmarks_newest),
                { sort = if (sort == MarksSort.Chapter) MarksSort.Time else MarksSort.Chapter },
                Modifier.testTag(MarksSheetTags.SORT),
            )
            Spacer(Modifier.width(12.dp))
            MintTextAction(stringResource(Res.string.rsheet_done), { onEvent(ReaderEvent.CloseSheet) }, tone = MintTone.Accent)
        },
    ) {
        val names =
            mapOf(
                MarksTab.All to stringResource(Res.string.rmarks_all),
                MarksTab.Highlights to stringResource(Res.string.rmarks_highlights),
                MarksTab.Notes to stringResource(Res.string.rmarks_notes),
                MarksTab.Bookmarks to stringResource(Res.string.rmarks_bookmarks),
            )
        MintChoices(
            MarksTab.entries,
            tab,
            { names.getValue(it) },
            { tab = it },
            Modifier.padding(top = 10.dp, bottom = 4.dp),
            optionModifier = { Modifier.testTag(MarksSheetTags.tab(it)) },
        )
        MintTextField(
            query,
            { query = it },
            placeholder = stringResource(Res.string.rmarks_search),
            fieldModifier = Modifier.testTag(MarksSheetTags.SEARCH),
            trailing = if (query.isEmpty()) null else ({ MintTextAction(stringResource(Res.string.rsheet_clear), { query = "" }) }),
        )
        if (shown.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth().testTag(MarksSheetTags.EMPTY), Arrangement.Center) {
                MintBody(
                    stringResource(if (sheet.marks.isEmpty()) Res.string.rmarks_empty else Res.string.rmarks_no_match),
                    color = MintColors.Dim,
                )
            }
            return@MintSheet
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag(MarksSheetTags.LIST)) {
            val byChapter = sort == MarksSort.Chapter
            shown.forEachIndexed { index, mark ->
                val label = MarksArrangement.chapterLabel(mark.chapterId, sheet.chapters)
                if (byChapter && MarksArrangement.startsGroup(shown, index)) {
                    item(key = "chapter:${mark.chapterId}:$index") {
                        MonoLabel(
                            label ?: unavailable,
                            Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() },
                            MintColors.Bone,
                        )
                    }
                }
                item(key = "mark:${mark.id}") {
                    MarkRow(
                        mark = mark,
                        chapter = if (byChapter) null else (label ?: unavailable),
                        canOpen = label != null,
                        onEvent = onEvent,
                        onEdit = { editing = mark },
                        onDelete = {
                            if (MarksArrangement.deleteNeedsConfirm(
                                    mark,
                                )
                            ) {
                                deleting = mark
                            } else {
                                onEvent(ReaderEvent.RemoveMark(mark.id))
                            }
                        },
                    )
                }
            }
        }
    }
    editing?.let { mark ->
        NoteDialog(mark, animate, onDismiss = { editing = null }) { text ->
            editing = null
            onEvent(ReaderEvent.EditMark(mark.id, note = text))
        }
    }
    deleting?.let { mark ->
        MintDialog(
            stringResource(Res.string.rmarks_delete_title),
            { deleting = null },
            message = stringResource(Res.string.rmarks_delete_message),
            animate = animate,
        ) {
            MintTextAction(stringResource(Res.string.rsheet_cancel), { deleting = null })
            MintTextAction(
                stringResource(Res.string.rmarks_delete),
                {
                    deleting = null
                    onEvent(ReaderEvent.RemoveMark(mark.id))
                },
                tone = MintTone.Error,
            )
        }
    }
}

// One mark: its colour, the quote in italic, the note, the chapter when no heading names it, and its actions in mono.
@Composable
private fun MarkRow(
    mark: NovelMark,
    chapter: String?,
    canOpen: Boolean,
    onEvent: (ReaderEvent) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    val fonts = LocalMintFonts.current
    val bookmark = mark.kind == MarkKind.Bookmark
    Column(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = canOpen) { onEvent(ReaderEvent.JumpToMark(mark.id)) }
            .padding(vertical = 12.dp)
            .testTag(MarksSheetTags.mark(mark.id)),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(Modifier.padding(top = 5.dp, end = 12.dp)) {
                if (bookmark) {
                    MonoLabel(stringResource(Res.string.rmarks_bookmark), color = LocalMintAccent.current)
                } else {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(Color(mark.color.argb)))
                }
            }
            Column(Modifier.weight(1f)) {
                if (mark.quote.isNotEmpty()) {
                    BasicText(
                        mark.quote,
                        style =
                            MintType
                                .body(
                                    fonts,
                                ).copy(color = if (canOpen) MintColors.Bone else MintColors.Dim, fontStyle = FontStyle.Italic),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (mark.note.isNotBlank()) {
                    BasicText(
                        mark.note,
                        Modifier.padding(top = 4.dp),
                        style = MintType.body(fonts).copy(color = MintColors.Bone, fontWeight = FontWeight.SemiBold),
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (chapter != null) MonoLabel(chapter, Modifier.padding(top = 4.dp))
            }
        }
        Row(Modifier.padding(top = 6.dp, start = 22.dp)) {
            if (MarksArrangement.canShareCard(mark)) {
                MintTextAction(stringResource(Res.string.rmarks_share), { onEvent(ReaderEvent.ShareAsCard(mark.id)) })
                Spacer(Modifier.width(16.dp))
            }
            MintTextAction(stringResource(if (bookmark) Res.string.rmarks_name else Res.string.rmarks_edit), onEdit)
            Spacer(Modifier.width(16.dp))
            MintTextAction(stringResource(Res.string.rmarks_delete), onDelete, tone = MintTone.Error)
        }
    }
    Box(Modifier.fillMaxWidth().height(MintMetrics.Hairline).background(MintColors.Line))
}

// The note of a mark, or the name of a bookmark, held to the store's limit.
@Composable
internal fun NoteDialog(
    mark: NovelMark,
    animate: Boolean,
    canSaveBlank: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val bookmark = mark.kind == MarkKind.Bookmark
    var text by remember(mark.id) { mutableStateOf(mark.note) }
    val limit = NovelMark.NOTE_MAX
    val title =
        when {
            bookmark -> Res.string.rmarks_note_bookmark
            mark.note.isBlank() -> Res.string.rmarks_note_add
            else -> Res.string.rmarks_note_edit
        }
    MintDialog(
        stringResource(title),
        onDismiss,
        message = mark.quote.takeIf { it.isNotBlank() },
        animate = animate,
        content = {
            MintTextField(
                text,
                { text = it.take(limit) },
                placeholder = stringResource(if (bookmark) Res.string.rmarks_bookmark_hint else Res.string.rmarks_note_hint),
                singleLine = bookmark,
                fieldModifier = Modifier.testTag(MarksSheetTags.NOTE_FIELD),
            )
            if (!bookmark) {
                MonoLabel(
                    stringResource(Res.string.rmarks_counter, text.length, limit),
                    Modifier.padding(top = 4.dp),
                    if (text.length >= limit - limit / 10) MintColors.Error else MintColors.Dim,
                )
            }
        },
    ) {
        MintTextAction(stringResource(Res.string.rsheet_cancel), onDismiss)
        MintTextAction(
            stringResource(Res.string.rmarks_save),
            { onSave(text.trim()) },
            Modifier.testTag(MarksSheetTags.NOTE_SAVE),
            MintTone.Accent,
            enabled = canSaveBlank || text.isNotBlank(),
        )
    }
}
