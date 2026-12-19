package moe.boundless.ui.app.export

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import moe.boundless.core.model.downloads.ComicExportFormat
import moe.boundless.core.model.downloads.ExportDirection
import moe.boundless.core.model.downloads.ExportOrder
import moe.boundless.core.model.downloads.NovelExportFormat
import moe.boundless.core.model.export.ExportProgress
import moe.boundless.core.model.export.ExportStage
import moe.boundless.feature.downloads.export.ExportEvent
import moe.boundless.feature.downloads.export.ExportPhase
import moe.boundless.feature.downloads.export.ExportUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.export_button
import moe.boundless.ui.app.resources.export_cancel
import moe.boundless.ui.app.resources.export_chapters
import moe.boundless.ui.app.resources.export_close
import moe.boundless.ui.app.resources.export_direction
import moe.boundless.ui.app.resources.export_direction_auto
import moe.boundless.ui.app.resources.export_direction_auto_detail
import moe.boundless.ui.app.resources.export_direction_ltr
import moe.boundless.ui.app.resources.export_direction_ltr_detail
import moe.boundless.ui.app.resources.export_direction_rtl
import moe.boundless.ui.app.resources.export_direction_rtl_detail
import moe.boundless.ui.app.resources.export_done
import moe.boundless.ui.app.resources.export_empty_comics
import moe.boundless.ui.app.resources.export_empty_novel
import moe.boundless.ui.app.resources.export_files
import moe.boundless.ui.app.resources.export_finishing
import moe.boundless.ui.app.resources.export_format
import moe.boundless.ui.app.resources.export_format_cbz_per_chapter
import moe.boundless.ui.app.resources.export_format_cbz_per_chapter_detail
import moe.boundless.ui.app.resources.export_format_cbz_single
import moe.boundless.ui.app.resources.export_format_cbz_single_detail
import moe.boundless.ui.app.resources.export_format_epub
import moe.boundless.ui.app.resources.export_format_epub_detail
import moe.boundless.ui.app.resources.export_format_html
import moe.boundless.ui.app.resources.export_format_html_detail
import moe.boundless.ui.app.resources.export_format_image_zip
import moe.boundless.ui.app.resources.export_format_image_zip_detail
import moe.boundless.ui.app.resources.export_format_novel_epub
import moe.boundless.ui.app.resources.export_format_novel_epub_detail
import moe.boundless.ui.app.resources.export_format_novel_pdf
import moe.boundless.ui.app.resources.export_format_novel_pdf_detail
import moe.boundless.ui.app.resources.export_format_pdf
import moe.boundless.ui.app.resources.export_format_pdf_detail
import moe.boundless.ui.app.resources.export_format_text
import moe.boundless.ui.app.resources.export_format_text_detail
import moe.boundless.ui.app.resources.export_loading_chapter
import moe.boundless.ui.app.resources.export_order
import moe.boundless.ui.app.resources.export_order_number
import moe.boundless.ui.app.resources.export_order_number_detail
import moe.boundless.ui.app.resources.export_order_offline
import moe.boundless.ui.app.resources.export_order_release
import moe.boundless.ui.app.resources.export_order_release_detail
import moe.boundless.ui.app.resources.export_order_source
import moe.boundless.ui.app.resources.export_order_source_detail
import moe.boundless.ui.app.resources.export_page
import moe.boundless.ui.app.resources.export_pages
import moe.boundless.ui.app.resources.export_per_chapter
import moe.boundless.ui.app.resources.export_per_chapter_detail
import moe.boundless.ui.app.resources.export_preparing
import moe.boundless.ui.app.resources.export_preparing_chapter
import moe.boundless.ui.app.resources.export_select_all
import moe.boundless.ui.app.resources.export_select_none
import moe.boundless.ui.app.resources.export_share
import moe.boundless.ui.app.resources.export_title
import moe.boundless.ui.app.resources.export_try_again
import moe.boundless.ui.app.resources.export_writing_chapter
import moe.boundless.ui.mint.FittedHeadline
import moe.boundless.ui.mint.LocalMintAccent
import moe.boundless.ui.mint.LocalMintFonts
import moe.boundless.ui.mint.MintButton
import moe.boundless.ui.mint.MintCheckRow
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintOptionRow
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MintType
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Test tags of the export sheet. */
public object ExportTags {
    public const val SHEET: String = "export_sheet"
    public const val START: String = "export_start"
    public const val SELECT_ALL: String = "export_select_all"
    public const val CANCEL: String = "export_cancel"
    public const val RETRY: String = "export_retry"
    public const val SHARE: String = "export_share"
    public const val CLOSE: String = "export_close"
    public const val PROGRESS: String = "export_progress"
    public const val NOTICE: String = "export_notice"
    public const val PER_CHAPTER: String = "export_per_chapter"
    public const val ORDER_NOTE: String = "export_order_note"

    public fun format(name: String): String = "export_format_$name"

    public fun order(name: String): String = "export_order_$name"

    public fun direction(name: String): String = "export_direction_$name"

    public fun chapter(id: String): String = "export_chapter_$id"
}

private const val DIM = 0.4f

/**
 * One title's artifact: pick a format and chapters, watch the files being written, then share them. [onShare] hands the finished
 * files to the platform; [onDismiss] closes, and the host releases the holder so a running export stops.
 */
@Composable
public fun ExportSheet(
    state: ExportUiState,
    onEvent: (ExportEvent) -> Unit,
    onShare: () -> Unit,
    onDismiss: () -> Unit,
    animate: Boolean = true,
) {
    MintSheet(
        onDismiss = onDismiss,
        modifier = Modifier.testTag(ExportTags.SHEET),
        title = stringResource(Res.string.export_title),
        doneLabel = stringResource(Res.string.export_close),
        animate = animate,
    ) {
        MonoLabel(state.title, maxLines = 1)
        when (state.phase) {
            ExportPhase.Loading -> Body(stringResource(Res.string.export_preparing), MintColors.Dim, Modifier.padding(vertical = 18.dp))
            ExportPhase.Choosing -> Choosing(state, onEvent)
            ExportPhase.Running -> Running(state, onEvent)
            ExportPhase.Failed -> Failed(state, onEvent)
            ExportPhase.Done -> Done(state, onShare, onDismiss, animate)
        }
    }
}

@Composable
private fun ColumnScope.Choosing(
    state: ExportUiState,
    onEvent: (ExportEvent) -> Unit,
) {
    Section(stringResource(Res.string.export_format))
    if (state.isNovel) {
        for (format in NovelExportFormat.entries) {
            key(format) {
                MintOptionRow(
                    text = stringResource(novelFormatLabel(format)),
                    chosen = format == state.novelFormat,
                    onChoose = { onEvent(ExportEvent.SelectNovelFormat(format)) },
                    modifier = Modifier.testTag(ExportTags.format(format.storedName)),
                    note = stringResource(novelFormatDetail(format)),
                )
            }
        }
    } else {
        for (format in ComicExportFormat.entries) {
            key(format) {
                MintOptionRow(
                    text = stringResource(formatLabel(format)),
                    chosen = format == state.format,
                    onChoose = { onEvent(ExportEvent.SelectFormat(format)) },
                    modifier = Modifier.testTag(ExportTags.format(format.storedName)),
                    note = stringResource(formatDetail(format)),
                )
            }
        }
    }
    if (state.perChapterApplies) {
        Section(stringResource(Res.string.export_files))
        MintToggleRow(
            title = stringResource(Res.string.export_per_chapter),
            checked = state.filePerChapter,
            onChange = { onEvent(ExportEvent.SetFilePerChapter(it)) },
            modifier = Modifier.testTag(ExportTags.PER_CHAPTER),
            note = stringResource(Res.string.export_per_chapter_detail),
        )
    }
    Section(stringResource(Res.string.export_order))
    for (order in ExportOrder.entries) {
        key(order) {
            MintOptionRow(
                text = stringResource(orderLabel(order)),
                chosen = order == state.order,
                onChoose = { onEvent(ExportEvent.SelectOrder(order)) },
                modifier = Modifier.testTag(ExportTags.order(order.storedName)),
                note = stringResource(orderDetail(order)),
            )
        }
    }
    if (state.showsOrderNote) {
        Body(stringResource(Res.string.export_order_offline), MintColors.Dim, Modifier.testTag(ExportTags.ORDER_NOTE))
    }
    if (state.directionApplies) {
        Section(stringResource(Res.string.export_direction))
        for (direction in ExportDirection.entries) {
            key(direction) {
                MintOptionRow(
                    text = stringResource(directionLabel(direction)),
                    chosen = direction == state.direction,
                    onChoose = { onEvent(ExportEvent.SelectDirection(direction)) },
                    modifier = Modifier.testTag(ExportTags.direction(direction.storedName)),
                    note = stringResource(directionDetail(direction)),
                )
            }
        }
    }
    val count = state.selected.size
    Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.weight(1f)) { MonoLabel(stringResource(Res.string.export_chapters), Modifier.semantics { heading() }) }
        if (state.choices.isNotEmpty()) {
            MintTextAction(
                stringResource(if (count == state.choices.size) Res.string.export_select_none else Res.string.export_select_all),
                { onEvent(ExportEvent.ToggleAll) },
                Modifier.testTag(ExportTags.SELECT_ALL),
                tone = MintTone.Accent,
            )
        }
    }
    if (state.choices.isEmpty()) {
        Body(
            stringResource(if (state.isNovel) Res.string.export_empty_novel else Res.string.export_empty_comics),
            MintColors.Dim,
            Modifier.padding(vertical = 12.dp),
        )
        return
    }
    val onePage = stringResource(Res.string.export_page)
    for (choice in state.choices) {
        key(choice.id) {
            val pages = choice.detail
            MintCheckRow(
                text = choice.label,
                checked = choice.id in state.selected,
                onChange = { onEvent(ExportEvent.Toggle(choice.id)) },
                modifier = Modifier.testTag(ExportTags.chapter(choice.id)),
                trailing = pages?.let { if (it == 1) onePage else stringResource(Res.string.export_pages, it) },
            )
        }
    }
    Spacer(Modifier.height(14.dp))
    Box(Modifier.alpha(if (state.canStart) 1f else DIM).testTag(ExportTags.START)) {
        MintButton(
            text = pluralStringResource(Res.plurals.export_button, count, count),
            onClick = { if (state.canStart) onEvent(ExportEvent.Start) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ColumnScope.Running(
    state: ExportUiState,
    onEvent: (ExportEvent) -> Unit,
) {
    Spacer(Modifier.height(18.dp))
    Body(progressText(state.progress), MintColors.Bone, Modifier.testTag(ExportTags.PROGRESS))
    Spacer(Modifier.height(12.dp))
    MintProgressBar((state.progress?.fraction ?: 0.0).toFloat())
    Spacer(Modifier.height(14.dp))
    MintTextAction(stringResource(Res.string.export_cancel), { onEvent(ExportEvent.Cancel) }, Modifier.testTag(ExportTags.CANCEL))
}

@Composable
private fun progressText(progress: ExportProgress?): String =
    when {
        progress == null -> {
            stringResource(Res.string.export_preparing)
        }

        progress.done >= progress.total -> {
            stringResource(Res.string.export_finishing)
        }

        else -> {
            val current = minOf(progress.done + 1, progress.total)
            stringResource(
                when (progress.stage) {
                    ExportStage.Loading -> Res.string.export_loading_chapter
                    ExportStage.Preparing -> Res.string.export_preparing_chapter
                    ExportStage.Writing -> Res.string.export_writing_chapter
                },
                current,
                progress.total,
            )
        }
    }

@Composable
private fun ColumnScope.Failed(
    state: ExportUiState,
    onEvent: (ExportEvent) -> Unit,
) {
    Spacer(Modifier.height(18.dp))
    Body(state.error.orEmpty(), MintColors.Error)
    Spacer(Modifier.height(14.dp))
    MintButton(
        stringResource(Res.string.export_try_again),
        { onEvent(ExportEvent.Retry) },
        Modifier.fillMaxWidth().testTag(ExportTags.RETRY),
    )
}

@Composable
private fun ColumnScope.Done(
    state: ExportUiState,
    onShare: () -> Unit,
    onClose: () -> Unit,
    animate: Boolean,
) {
    Spacer(Modifier.height(18.dp))
    FittedHeadline(stringResource(Res.string.export_done), Modifier.fillMaxWidth(), largest = 40.sp, animate = animate)
    Spacer(Modifier.height(10.dp))
    for (file in state.files) MonoLabel(file.name, color = MintColors.Body, maxLines = 1)
    for (notice in state.notices) Body(notice, LocalMintAccent.current, Modifier.testTag(ExportTags.NOTICE))
    Spacer(Modifier.height(16.dp))
    MintButton(stringResource(Res.string.export_share), onShare, Modifier.fillMaxWidth().testTag(ExportTags.SHARE))
    Spacer(Modifier.height(6.dp))
    MintTextAction(stringResource(Res.string.export_close), onClose, Modifier.testTag(ExportTags.CLOSE), tone = MintTone.Dim)
}

@Composable
private fun Section(text: String) {
    MonoLabel(text, Modifier.padding(top = 22.dp, bottom = 4.dp).semantics { heading() })
}

@Composable
private fun Body(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
) {
    BasicText(
        text,
        modifier.padding(vertical = 2.dp),
        style = MintType.body(LocalMintFonts.current).copy(color = color, fontSize = 14.sp, lineHeight = 20.sp),
    )
}

private fun formatLabel(format: ComicExportFormat): StringResource =
    when (format) {
        ComicExportFormat.CbzSingle -> Res.string.export_format_cbz_single
        ComicExportFormat.CbzPerChapter -> Res.string.export_format_cbz_per_chapter
        ComicExportFormat.Epub -> Res.string.export_format_epub
        ComicExportFormat.Pdf -> Res.string.export_format_pdf
        ComicExportFormat.ImageZip -> Res.string.export_format_image_zip
    }

private fun formatDetail(format: ComicExportFormat): StringResource =
    when (format) {
        ComicExportFormat.CbzSingle -> Res.string.export_format_cbz_single_detail
        ComicExportFormat.CbzPerChapter -> Res.string.export_format_cbz_per_chapter_detail
        ComicExportFormat.Epub -> Res.string.export_format_epub_detail
        ComicExportFormat.Pdf -> Res.string.export_format_pdf_detail
        ComicExportFormat.ImageZip -> Res.string.export_format_image_zip_detail
    }

private fun novelFormatLabel(format: NovelExportFormat): StringResource =
    when (format) {
        NovelExportFormat.Epub -> Res.string.export_format_novel_epub
        NovelExportFormat.Pdf -> Res.string.export_format_novel_pdf
        NovelExportFormat.Html -> Res.string.export_format_html
        NovelExportFormat.Text -> Res.string.export_format_text
    }

private fun novelFormatDetail(format: NovelExportFormat): StringResource =
    when (format) {
        NovelExportFormat.Epub -> Res.string.export_format_novel_epub_detail
        NovelExportFormat.Pdf -> Res.string.export_format_novel_pdf_detail
        NovelExportFormat.Html -> Res.string.export_format_html_detail
        NovelExportFormat.Text -> Res.string.export_format_text_detail
    }

private fun orderLabel(order: ExportOrder): StringResource =
    when (order) {
        ExportOrder.ChapterNumber -> Res.string.export_order_number
        ExportOrder.ReleaseDate -> Res.string.export_order_release
        ExportOrder.SourceOrder -> Res.string.export_order_source
    }

private fun orderDetail(order: ExportOrder): StringResource =
    when (order) {
        ExportOrder.ChapterNumber -> Res.string.export_order_number_detail
        ExportOrder.ReleaseDate -> Res.string.export_order_release_detail
        ExportOrder.SourceOrder -> Res.string.export_order_source_detail
    }

private fun directionLabel(direction: ExportDirection): StringResource =
    when (direction) {
        ExportDirection.Auto -> Res.string.export_direction_auto
        ExportDirection.LeftToRight -> Res.string.export_direction_ltr
        ExportDirection.RightToLeft -> Res.string.export_direction_rtl
    }

private fun directionDetail(direction: ExportDirection): StringResource =
    when (direction) {
        ExportDirection.Auto -> Res.string.export_direction_auto_detail
        ExportDirection.LeftToRight -> Res.string.export_direction_ltr_detail
        ExportDirection.RightToLeft -> Res.string.export_direction_rtl_detail
    }
