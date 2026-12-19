package moe.boundless.desktop.ui.reader.novel

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.MintHost
import moe.boundless.desktop.ui.common.ContextMenuArea
import moe.boundless.desktop.ui.common.LocalClipboardWriter
import moe.boundless.desktop.ui.common.MenuEntry
import moe.boundless.desktop.ui.shell.LocalReduceMotion
import moe.boundless.feature.reader.NovelText
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.ui.app.reader.MintSelectionNote
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone

/** The text of the chapter in the layout the settings ask for, with the selection bar and the right click menu over it. */
@Composable
internal fun NovelContent(
    state: ReaderUiState,
    text: NovelText,
    look: NovelLook,
    onEvent: (ReaderEvent) -> Unit,
) {
    val latest by rememberUpdatedState(onEvent)
    var noteOpen by remember { mutableStateOf(false) }
    val selection = remember(text.chapterId) { NovelSelection { event -> latest(event) } }
    val marks = remember(text.paragraphs, text.marks) { NovelDecor.marksOf(text.paragraphs, text.marks) }
    val range = selection.range
    val decor = remember(marks, text.matches, text.currentMatch, range) { NovelDecor.build(marks, text.matches, text.currentMatch, range) }
    val settings = state.novelSettings
    val clipboard = LocalClipboardWriter.current
    val notices = LocalNotices.current
    val selectedText = {
        selection.range?.let { r ->
            text.paragraphs.getOrNull(r.paragraph)?.let { p ->
                p.substring(r.start.coerceIn(0, p.length), r.end.coerceIn(0, p.length))
            }
        }
    }
    val copy = {
        selectedText()?.takeIf { it.isNotBlank() }?.let { if (clipboard.write(it)) notices(NovelReaderText.COPIED) }
    }

    ContextMenuArea(
        entries = {
            val has = selection.range != null
            listOf(
                MenuEntry(NovelReaderText.HIGHLIGHT, has) { latest(ReaderEvent.AddHighlight) },
                MenuEntry(NovelReaderText.NOTE, has) { noteOpen = true },
                MenuEntry(NovelReaderText.COPY, has) { copy() },
                MenuEntry(NovelReaderText.SHARE_CARD, has) { latest(ReaderEvent.ShareAsCard()) },
                MenuEntry(NovelReaderText.BOOKMARK) { latest(ReaderEvent.ToggleBookmark) },
                MenuEntry(NovelReaderText.FIND) { latest(ReaderEvent.OpenFind) },
            )
        },
        modifier = Modifier.fillMaxSize(),
    ) {
        if (settings.readingMode.isPaged) {
            NovelPagedBody(
                text = text,
                look = look,
                rtl = settings.readingMode.isRtl,
                showPageNumber = settings.showPageNumber,
                decor = decor,
                selection = selection,
                command = state.command,
                onEvent = onEvent,
            )
        } else {
            NovelScrollBody(
                text = text,
                look = look,
                decor = decor,
                selection = selection,
                command = state.command,
                autoScroll = state.autoScroll,
                onEvent = onEvent,
                footer = { ChapterEnd(state, text, look, onEvent) },
            )
        }
    }
    if (range != null) {
        Box(Modifier.fillMaxSize().padding(bottom = SELECTION_BAR_LIFT.dp), contentAlignment = Alignment.BottomCenter) {
            SelectionBar(
                onHighlight = { onEvent(ReaderEvent.AddHighlight) },
                onNote = { noteOpen = true },
                onCopy = { copy() },
                onShare = { onEvent(ReaderEvent.ShareAsCard()) },
                onClear = selection::clear,
            )
        }
    }
    if (noteOpen) {
        MintHost {
            MintSelectionNote(
                quote = selectedText().orEmpty(),
                onSave = { note ->
                    noteOpen = false
                    onEvent(ReaderEvent.AddNote(note))
                },
                onCancel = { noteOpen = false },
                animate = !LocalReduceMotion.current,
            )
        }
    }
}

private const val SELECTION_BAR_LIFT = 24

// The words over a selection, as Mint actions on a raised panel.
@Composable
private fun SelectionBar(
    onHighlight: () -> Unit,
    onNote: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onClear: () -> Unit,
) {
    MintHost {
        val shape = RoundedCornerShape(14.dp)
        Row(
            Modifier
                .widthIn(max = 560.dp)
                .background(MintColors.Surface, shape)
                .border(1.dp, MintColors.Line, shape)
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            MintTextAction(NovelReaderText.HIGHLIGHT, onHighlight)
            MintTextAction(NovelReaderText.NOTE, onNote)
            MintTextAction(NovelReaderText.COPY, onCopy)
            MintTextAction(NovelReaderText.SHARE_CARD, onShare)
            MintTextAction(NovelReaderText.CLEAR_SELECTION, onClear)
        }
    }
}

// The foot of a scrolling chapter: where it ends, and the way on to the next one.
@Composable
private fun ChapterEnd(
    state: ReaderUiState,
    text: NovelText,
    look: NovelLook,
    onEvent: (ReaderEvent) -> Unit,
) {
    val chapter = state.chapter
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        BasicText(
            chapter?.label ?: text.title,
            style = TextStyle(color = look.muted, fontSize = 13.sp),
        )
        if (chapter?.hasNext == true) {
            MintHost {
                MintTextAction(
                    chapter.nextLabel ?: NovelReaderText.NEXT_CHAPTER,
                    { onEvent(ReaderEvent.NextChapter) },
                    tone = MintTone.Accent,
                )
            }
            val dwell = state.dwell
            if (dwell != null) {
                Box(
                    Modifier
                        .widthIn(max = 280.dp)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(look.muted),
                )
            }
        } else {
            BasicText(NovelReaderText.END_OF_SERIES, style = TextStyle(color = look.muted, fontSize = 14.sp))
        }
    }
}
