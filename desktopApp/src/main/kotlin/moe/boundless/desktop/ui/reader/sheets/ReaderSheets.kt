package moe.boundless.desktop.ui.reader.sheets

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.SeriesRef
import moe.boundless.desktop.platform.LocalWindowFrame
import moe.boundless.desktop.reader.PageImages
import moe.boundless.desktop.reader.ReaderPageFiles
import moe.boundless.desktop.ui.LocalDesktopPaths
import moe.boundless.desktop.ui.LocalKoin
import moe.boundless.desktop.ui.LocalNotices
import moe.boundless.desktop.ui.reader.ReaderText
import moe.boundless.desktop.ui.rememberHolder
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.feature.reader.rules.ReaderKind
import moe.boundless.feature.reader.settings.ReadingSettingsEvent
import moe.boundless.feature.reader.settings.ReadingSettingsKind
import moe.boundless.feature.reader.settings.ReadingSettingsSurface
import moe.boundless.feature.reader.settings.ReadingSettingsViewModel
import moe.boundless.ui.app.reader.MintChapterSheet
import moe.boundless.ui.app.reader.MintFindBar
import moe.boundless.ui.app.reader.MintJumpToPageDialog
import moe.boundless.ui.app.reader.MintMarksSheet
import moe.boundless.ui.app.reader.MintNovelTranslationSheet
import moe.boundless.ui.app.reader.MintPageActionsSheet
import moe.boundless.ui.app.reader.MintQuickSettingsSheet
import moe.boundless.ui.app.reader.MintSelectionOfferDialog
import org.koin.core.parameter.parametersOf

/**
 * The sheet in front of the reader, if the state names one, in the shared Mint sheets: the chapters, the quick settings, the actions of
 * a page, the novel's translation and marks, the jump to page and selection offer dialogs, the Find bar under the top controls and the
 * Share as Card editor. Each closes with `CloseSheet`, which Escape and a click outside also send. Put it over the pages inside a Box.
 */
@Composable
internal fun BoxScope.ReaderSheets(
    state: ReaderUiState,
    onEvent: (ReaderEvent) -> Unit,
    animate: Boolean,
) {
    when (val sheet = state.sheet) {
        null -> {}

        is ReaderSheet.Chapters -> {
            MintChapterSheet(sheet.state, state.chapter?.id, onEvent, animate)
        }

        ReaderSheet.QuickSettings -> {
            state.title?.series?.let { QuickSettings(state.kind, it, onEvent, animate) }
        }

        is ReaderSheet.PageActions -> {
            PageActions(state, sheet, onEvent, animate)
        }

        ReaderSheet.NovelTranslation -> {
            MintNovelTranslationSheet(state.translation, onEvent, animate)
        }

        is ReaderSheet.Marks -> {
            MintMarksSheet(sheet, onEvent, animate)
        }

        is ReaderSheet.JumpToPage -> {
            MintJumpToPageDialog(sheet.pageCount, sheet.current, onEvent, animate)
        }

        ReaderSheet.SelectionOffer -> {
            MintSelectionOfferDialog(onEvent, animate)
        }

        is ReaderSheet.Find -> {
            MintFindBar(sheet, onEvent, Modifier.align(Alignment.TopCenter).padding(top = FIND_TOP.dp))
        }

        is ReaderSheet.ShareCard -> {
            ShareCardEditor(sheet.request, state.novelSettings, onClose = { onEvent(ReaderEvent.CloseSheet) }, animate = animate)
        }
    }
}

private const val FIND_TOP = 66

// The quick settings over a holder made for the quick surface of the title, so the reading mode and the colour filter rows apply to it.
@Composable
private fun QuickSettings(
    kind: ReaderKind?,
    series: SeriesRef,
    onEvent: (ReaderEvent) -> Unit,
    animate: Boolean,
) {
    val settingsKind = if (kind == ReaderKind.Novel) ReadingSettingsKind.Novels else ReadingSettingsKind.Comics
    val surface = remember(series) { ReadingSettingsSurface.QuickSheet(series) }
    val holder =
        rememberHolder<ReadingSettingsViewModel>(
            key = "reader_quick_${series.sourceId}_${series.mangaId}_${settingsKind.name}",
            parameters = { parametersOf(settingsKind, surface) },
        )
    val state by holder.state.collectAsState()
    val notices = LocalNotices.current
    LaunchedEffect(state.message?.id) {
        val message = state.message ?: return@LaunchedEffect
        notices(message.text)
        holder.onEvent(ReadingSettingsEvent.MessageShown(message.id))
    }
    MintQuickSettingsSheet(
        state = state,
        onEvent = holder::onEvent,
        onAll = { onEvent(ReaderEvent.OpenReadingSettings) },
        onManageRules = { onEvent(ReaderEvent.OpenTextReplace) },
        onClose = { onEvent(ReaderEvent.CloseSheet) },
        animate = animate,
    )
}

// The actions of a page: the shared rows, and the picture out of the reader (Save asks where, Copy and Open are the desktop's own).
@Composable
private fun PageActions(
    state: ReaderUiState,
    sheet: ReaderSheet.PageActions,
    onEvent: (ReaderEvent) -> Unit,
    animate: Boolean,
) {
    val koin = LocalKoin.current
    val notices = LocalNotices.current
    val frame = LocalWindowFrame.current
    val folder = LocalDesktopPaths.current.cacheDirectory.resolve("reader_share")
    val scope = rememberCoroutineScope()
    val ref = pageRef(state, sheet)
    // Runs [work] with the bytes of the page, which are on disk once the page was shown.
    val withPicture: (suspend (ByteArray) -> Unit) -> Unit = { work ->
        onEvent(ReaderEvent.CloseSheet)
        scope.launch {
            val bytes = ref?.let { runCatching { koin.get<ReaderPageFiles>().bytes(it) }.getOrNull() }
            if (bytes == null) notices(ReaderText.IMAGE_NOT_READY) else work(bytes)
        }
    }
    val name: (ByteArray) -> String = { bytes ->
        PageImages.fileName(state.title?.title ?: "Page", state.chapter?.label ?: "", sheet.page + 1, PageImages.extensionOf(bytes))
    }
    val page =
        (state.body as? ReaderBody.Comic)?.book?.chapters?.firstOrNull { it.chapterId == sheet.chapterId }?.pages?.getOrNull(
            sheet.page,
        )
    MintPageActionsSheet(
        page = sheet.page,
        chapterId = sheet.chapterId,
        pageUrl = page?.url,
        translation = state.translation,
        onEvent = onEvent,
        onSave =
            ref?.let {
                {
                    withPicture { bytes ->
                        val saved = PageImages.saveAs(frame.parent, bytes, name(bytes))
                        if (saved != null) notices(ReaderText.imageSaved(saved.fileName.toString()))
                    }
                }
            },
        animate = animate,
        extras =
            if (ref == null) {
                emptyList()
            } else {
                listOf(
                    ReaderText.COPY_IMAGE to {
                        withPicture { bytes ->
                            notices(if (PageImages.copy(bytes)) ReaderText.IMAGE_COPIED else ReaderText.IMAGE_COPY_FAILED)
                        }
                    },
                    ReaderText.OPEN_IMAGE to {
                        withPicture { bytes -> if (!PageImages.open(folder, bytes, name(bytes))) notices(ReaderText.IMAGE_OPEN_FAILED) }
                    },
                )
            },
    )
}

// The picture reference of the page the actions are about.
private fun pageRef(
    state: ReaderUiState,
    sheet: ReaderSheet.PageActions,
): ImageRef? =
    (state.body as? ReaderBody.Comic)
        ?.book
        ?.chapters
        ?.firstOrNull { it.chapterId == sheet.chapterId }
        ?.pages
        ?.getOrNull(sheet.page)
