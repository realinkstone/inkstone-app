package app.inkstone.ios.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.inkstone.ios.IosImageLoader
import app.inkstone.ui.ink.Ink
import app.inkstone.ui.ink.InkButton
import app.inkstone.ui.ink.InkButtonKind
import app.inkstone.ui.ink.InkIconButton
import app.inkstone.ui.ink.InkIcons
import app.inkstone.ui.ink.InkMotion
import app.inkstone.ui.ink.InkPillTabs
import app.inkstone.ui.ink.InkRow
import app.inkstone.ui.ink.InkRule
import app.inkstone.ui.ink.InkSearchField
import app.inkstone.ui.ink.InkShapes
import app.inkstone.ui.ink.InkSpace
import app.inkstone.ui.ink.InkSwitch
import app.inkstone.ui.ink.InkText
import kotlinx.coroutines.launch
import moe.boundless.core.model.reader.novel.MarkKind
import moe.boundless.core.model.translation.NovelDisplay
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import org.koin.compose.koinInject

/**
 * The reader's sheets on iPhone, in Inkstone's own look: the quick settings, the chapter list with its pages, the page actions, jump to
 * page, find in chapter, the marks, the selection offer and the novel translation. Each closes by telling the holder.
 */
@Composable
internal fun ReaderSheetHost(
    state: ReaderUiState,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
    notify: (String) -> Unit,
) {
    val close = { send(ReaderEvent.CloseSheet) }
    // The last sheet stays drawn while it fades out, so closing one is as soft as opening it.
    var last by remember { mutableStateOf(state.sheet) }
    if (state.sheet != null) last = state.sheet
    AnimatedVisibility(
        state.sheet != null,
        enter = fadeIn(tween(InkMotion.MEDIUM)),
        exit = fadeOut(tween(InkMotion.SHORT)),
    ) {
        CompositionLocalProvider(LocalSheetMotion provides this) { Sheet(last, state, insets, send, notify, close) }
    }
}

@Composable
private fun Sheet(
    shown: ReaderSheet?,
    state: ReaderUiState,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
    notify: (String) -> Unit,
    close: () -> Unit,
) {
    when (val sheet = shown) {
        null -> {}

        ReaderSheet.QuickSettings -> {
            QuickSettingsSheet(state, insets, send)
        }

        is ReaderSheet.Chapters -> {
            ChapterSheet(sheet.state, insets, send)
        }

        is ReaderSheet.PageActions -> {
            PageActionsSheet(state, sheet, insets, send, notify)
        }

        is ReaderSheet.JumpToPage -> {
            JumpDialog(sheet, insets, send)
        }

        is ReaderSheet.Find -> {
            FindBar(sheet, insets, send)
        }

        is ReaderSheet.Marks -> {
            MarksSheet(sheet, insets, send)
        }

        ReaderSheet.SelectionOffer -> {
            SelectionOfferDialog(insets, send)
        }

        ReaderSheet.NovelTranslation -> {
            NovelTranslationSheet(state, insets, send)
        }

        is ReaderSheet.ShareCard -> {
            // The card picture is not drawn on iPhone yet, so the quote goes to the share sheet as words.
            LaunchedEffect(sheet) {
                val r = sheet.request
                PageImages.shareText("\u201C${r.quote}\u201D\n${r.title}, ${r.chapterLabel}")
                close()
            }
        }
    }
}

// The sheet host's fade, so a sheet's panel can rise and sink with it.
private val LocalSheetMotion = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * A sheet from the bottom over a dimmed reader: a grabber, a title, Done, and what it holds. It rises as it opens. A tap on the
 * dimmed part closes it.
 */
@Composable
internal fun SheetFrame(
    title: String,
    insets: PaddingValues,
    onClose: () -> Unit,
    scroll: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Ink.colors
    val motion = LocalSheetMotion.current
    val rise =
        motion?.run {
            Modifier.animateEnterExit(
                enter = slideInVertically(tween(InkMotion.LONG, easing = InkMotion.Enter)) { it / 3 },
                exit = slideOutVertically(tween(InkMotion.SHORT, easing = InkMotion.Exit)) { it / 3 },
            )
        } ?: Modifier
    Box(
        Modifier
            .fillMaxSize()
            .background(c.scrim)
            .clickable(remember { MutableInteractionSource() }, null, onClick = onClose),
        Alignment.BottomCenter,
    ) {
        Column(
            rise
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .fillMaxHeight(SHEET_HEIGHT)
                .clip(SHEET_SHAPE)
                .background(c.paper)
                .border(1.dp, c.hairline, SHEET_SHAPE)
                .clickable(remember { MutableInteractionSource() }, null) {}
                .padding(bottom = insets.calculateBottomPadding()),
        ) {
            Box(
                Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 8.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(InkShapes.Pill)
                    .background(c.muted.copy(alpha = 0.35f)),
            )
            Row(
                Modifier.fillMaxWidth().padding(start = InkSpace.Gutter, end = 8.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BasicText(title, Modifier.weight(1f), style = InkText.heading(24), maxLines = 1, overflow = TextOverflow.Ellipsis)
                InkButton("Done", onClose, kind = InkButtonKind.Quiet)
            }
            InkRule()
            val body = if (scroll) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier.weight(1f)
            Column(body) { content() }
        }
    }
}

private const val SHEET_HEIGHT = 0.82f

// Round at the top only: the sheet meets the bottom of the screen.
private val SHEET_SHAPE = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)

/** A plain row that runs [onClick]. */
@Composable
internal fun ActionLine(
    text: String,
    onClick: () -> Unit,
    subtitle: String? = null,
) {
    InkRow(text, subtitle = subtitle, onClick = onClick)
}

@Composable
private fun PageActionsSheet(
    state: ReaderUiState,
    sheet: ReaderSheet.PageActions,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
    notify: (String) -> Unit,
) {
    val loader = koinInject<IosImageLoader>()
    val scope = rememberCoroutineScope()
    val close = { send(ReaderEvent.CloseSheet) }
    val ref =
        (state.body as? ReaderBody.Comic)
            ?.book
            ?.chapters
            ?.firstOrNull { it.chapterId == sheet.chapterId }
            ?.pages
            ?.getOrNull(sheet.page)
    val translation = state.translation
    SheetFrame("Page ${sheet.page + 1}", insets, close) {
        val url = ref?.url
        if (translation.available && url != null) {
            if (!translation.wants(url)) {
                ActionLine("Translate page", {
                    close()
                    send(ReaderEvent.TranslatePage(sheet.chapterId, sheet.page))
                })
            } else {
                ActionLine(if (translation.showsOriginal(url)) "Show translation" else "Show original", {
                    close()
                    send(ReaderEvent.ToggleOriginal(sheet.chapterId, sheet.page))
                })
                if (translation.isManual(url)) {
                    ActionLine("Stop translating page", {
                        close()
                        send(ReaderEvent.StopTranslatingPage(sheet.chapterId, sheet.page))
                    })
                }
            }
            ActionLine(if (translation.chapterOn) "Stop translating chapter" else "Translate chapter", {
                close()
                send(ReaderEvent.SetChapterTranslation(!translation.chapterOn))
            })
        }
        ActionLine("Reload chapter", { send(ReaderEvent.ReloadChapter) })
        ActionLine("Jump to page", { send(ReaderEvent.OpenJumpToPage) })
        if (ref != null) {
            val name = state.title?.title ?: "Page"
            val chapter = state.chapter?.label ?: ""
            ActionLine("Share image", {
                scope.launch {
                    val bytes = loader.bytes(ref)
                    if (bytes == null || !PageImages.share(bytes, PageImages.fileName(name, chapter, sheet.page + 1, bytes))) {
                        notify("The page could not be shared.")
                    }
                    close()
                }
            })
            ActionLine("Save image", {
                scope.launch {
                    val bytes = loader.bytes(ref)
                    if (bytes == null) {
                        notify("The page could not be saved.")
                    } else {
                        PageImages.save(bytes) { saved -> notify(if (saved) "Saved to Photos" else "The page could not be saved.") }
                    }
                    close()
                }
            })
        }
    }
}

@Composable
private fun JumpDialog(
    sheet: ReaderSheet.JumpToPage,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
) {
    val c = Ink.colors
    var field by remember { mutableStateOf((sheet.current + 1).toString()) }
    val page = field.toIntOrNull()?.takeIf { it in 1..sheet.pageCount }
    ReaderDialog(insets, { send(ReaderEvent.CloseSheet) }) {
        BasicText("Jump to page", style = InkText.heading(24))
        BasicText("1 to ${sheet.pageCount}", style = InkText.small())
        BasicTextField(
            field,
            { next -> field = next.filter { it.isDigit() }.take(DIGITS) },
            Modifier
                .fillMaxWidth()
                .clip(InkShapes.Pill)
                .background(c.tile)
                .border(1.dp, c.hairline, InkShapes.Pill)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            textStyle = InkText.title().copy(color = c.ink),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            cursorBrush = SolidColor(c.seal),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InkButton("Cancel", { send(ReaderEvent.CloseSheet) }, Modifier.weight(1f), kind = InkButtonKind.Ghost)
            InkButton("Go", { page?.let { send(ReaderEvent.JumpToPage(it - 1)) } }, Modifier.weight(1f), enabled = page != null)
        }
    }
}

private const val DIGITS = 5

@Composable
private fun SelectionOfferDialog(
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
) {
    ReaderDialog(insets, { send(ReaderEvent.DeclineSelectionOffer) }) {
        BasicText("Highlight and add notes", style = InkText.heading(24))
        BasicText("Turn on Show Actions on Long Tap to select text for a highlight or a note.", style = InkText.body())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            InkButton("Not now", { send(ReaderEvent.DeclineSelectionOffer) }, Modifier.weight(1f), kind = InkButtonKind.Ghost)
            InkButton("Turn on", { send(ReaderEvent.AcceptSelectionOffer) }, Modifier.weight(1f))
        }
    }
}

/** Find in chapter: a field at the top, the count, and steps to the hit before and after. */
@Composable
private fun FindBar(
    sheet: ReaderSheet.Find,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
) {
    val c = Ink.colors
    Box(Modifier.fillMaxSize().padding(insets).padding(top = 8.dp, start = 12.dp, end = 12.dp), Alignment.TopCenter) {
        Row(
            Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .clip(InkShapes.Card)
                .background(c.paper)
                .border(1.dp, c.hairline, InkShapes.Card)
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            InkSearchField(sheet.query, { send(ReaderEvent.FindQuery(it)) }, "Find in chapter", Modifier.weight(1f))
            val count =
                when {
                    sheet.query.isBlank() -> ""
                    sheet.matchCount == 0 -> "None"
                    else -> "${sheet.current + 1} of ${sheet.matchCount}"
                }
            if (count.isNotEmpty()) BasicText(count, Modifier.padding(horizontal = 8.dp), style = InkText.small())
            InkIconButton(InkIcons.Back, "Previous", { send(ReaderEvent.FindStep(-1)) })
            InkIconButton(InkIcons.Forward, "Next", { send(ReaderEvent.FindStep(1)) })
            InkIconButton(InkIcons.Close, "Close", { send(ReaderEvent.CloseSheet) })
        }
    }
}

@Composable
private fun MarksSheet(
    sheet: ReaderSheet.Marks,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
) {
    val labels = sheet.chapters.associate { it.id to it.label }
    SheetFrame("Marks", insets, { send(ReaderEvent.CloseSheet) }) {
        if (sheet.marks.isEmpty()) {
            Box(Modifier.fillMaxWidth().padding(InkSpace.Gutter * 2), Alignment.Center) {
                BasicText("No highlights, notes or bookmarks yet.", style = InkText.body())
            }
        }
        for (mark in sheet.marks) {
            val kind =
                when (mark.kind) {
                    MarkKind.Highlight -> "Highlight"
                    MarkKind.Note -> "Note"
                    MarkKind.Bookmark -> "Bookmark"
                }
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { send(ReaderEvent.JumpToMark(mark.id)) }
                    .padding(horizontal = InkSpace.Gutter, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .width(4.dp)
                        .height(40.dp)
                        .clip(InkShapes.Pill)
                        .background(
                            androidx.compose.ui.graphics
                                .Color(mark.color.argb),
                        ),
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    BasicText(
                        "$kind \u00B7 ${labels[mark.chapterId] ?: ""}".trimEnd(' ', '\u00B7'),
                        style = InkText.kicker(),
                    )
                    if (mark.quote.isNotBlank()) {
                        BasicText(
                            mark.quote,
                            style = InkText.body().copy(color = Ink.colors.ink),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (mark.note.isNotBlank()) {
                        BasicText(
                            mark.note,
                            style = InkText.small(),
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                InkIconButton(InkIcons.Close, "Remove", { send(ReaderEvent.RemoveMark(mark.id)) }, tint = Ink.colors.muted)
            }
        }
    }
}

@Composable
private fun NovelTranslationSheet(
    state: ReaderUiState,
    insets: PaddingValues,
    send: (ReaderEvent) -> Unit,
) {
    val t = state.translation
    val novel = t.novel
    SheetFrame("Translate", insets, { send(ReaderEvent.CloseSheet) }) {
        InkRow(
            "Translate this novel",
            subtitle = novel.message.ifBlank { null },
            onClick = { send(ReaderEvent.SetNovelTranslation(!novel.on)) },
            trailing = { InkSwitch(novel.on, { send(ReaderEvent.SetNovelTranslation(it)) }) },
        )
        if (novel.on) {
            SettingTitle("Show")
            val displays = NovelDisplay.entries
            InkPillTabs(
                displays.map { if (it == NovelDisplay.Translated) "Translation" else "Both" },
                displays.indexOf(novel.display).coerceAtLeast(0),
                { send(ReaderEvent.SetNovelDisplay(displays[it])) },
            )
            Spacer(Modifier.height(8.dp))
            ActionLine(if (novel.showsOriginal) "Show translation" else "Show original", { send(ReaderEvent.ToggleNovelOriginal) })
        }
        if (t.languages.isNotEmpty()) {
            SettingTitle("Translate into")
            InkPillTabs(
                t.languages.map { it.label },
                t.languages.indexOfFirst { it.code == t.target }.coerceAtLeast(0),
                { send(ReaderEvent.SetTranslationTarget(t.languages[it].code)) },
            )
        }
    }
}

@Composable
internal fun SettingTitle(text: String) {
    BasicText(text, Modifier.padding(start = InkSpace.Gutter, end = InkSpace.Gutter, top = 16.dp, bottom = 8.dp), style = InkText.title())
}
