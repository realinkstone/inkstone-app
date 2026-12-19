package moe.boundless.kmp.reader.sheets

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import moe.boundless.feature.reader.ReaderBody
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.ReaderUiState
import moe.boundless.kmp.navigation.rememberReduceMotion
import moe.boundless.kmp.ui.MintHost
import moe.boundless.ui.app.reader.MintChapterSheet
import moe.boundless.ui.app.reader.MintFindBar
import moe.boundless.ui.app.reader.MintJumpToPageDialog
import moe.boundless.ui.app.reader.MintMarksSheet
import moe.boundless.ui.app.reader.MintNovelTranslationSheet
import moe.boundless.ui.app.reader.MintPageActionsSheet
import moe.boundless.ui.app.reader.MintSelectionOfferDialog

/**
 * The sheet in front of the reader (design 5.5): the one `ReaderUiState.sheet` names, or nothing. The chapter sheet, the quick
 * settings, the page actions and the marks are modal sheets (a side sheet in a wide window), the jump to page dialog and the
 * selection offer are alerts, and the Find bar is a bar under the top controls. Each closes with `CloseSheet`, which is what going
 * back, touching outside and the close button send, and the offer takes the back as Not Now. While any of them is open the chrome is
 * held with `HoldChrome`, so the controls do not hide under it. The Share as Card editor is not drawn here: the novel task's
 * `ShareCardEditor` is shown by the wiring task for `ReaderSheet.ShareCard`.
 *
 * Put it over the reader's content: it draws no background of its own, and only the Find bar takes room in the layout.
 */
@Composable
internal fun ReaderSheetHost(
    state: ReaderUiState,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheet = state.sheet
    HoldChromeWhileOpen(open = sheet != null, onEvent = onEvent)
    val animate = !rememberReduceMotion()
    Box(modifier = modifier) {
        when (sheet) {
            null -> {}

            is ReaderSheet.Chapters -> {
                MintHost { MintChapterSheet(sheet.state, state.chapter?.id, onEvent, animate) }
            }

            ReaderSheet.QuickSettings -> {
                state.title?.series?.let { QuickSettingsSheet(kind = state.kind, series = it, onEvent = onEvent) }
            }

            is ReaderSheet.PageActions -> {
                val images = rememberPageImageActions()
                val ref = pageRefOf(state, sheet)
                val canSave = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q
                MintHost {
                    MintPageActionsSheet(
                        page = sheet.page,
                        chapterId = sheet.chapterId,
                        pageUrl = pageUrlOf(state, sheet),
                        translation = state.translation,
                        onEvent = onEvent,
                        onShare = ref?.let { { images.share(it) } },
                        onSave = ref?.takeIf { canSave }?.let { { images.save(it) } },
                        animate = animate,
                    )
                }
            }

            ReaderSheet.NovelTranslation -> {
                MintHost { MintNovelTranslationSheet(state.translation, onEvent, animate) }
            }

            is ReaderSheet.Marks -> {
                MintHost { MintMarksSheet(sheet, onEvent, animate) }
            }

            is ReaderSheet.JumpToPage -> {
                MintHost { MintJumpToPageDialog(sheet.pageCount, sheet.current, onEvent, animate) }
            }

            ReaderSheet.SelectionOffer -> {
                MintHost { MintSelectionOfferDialog(onEvent, animate) }
            }

            is ReaderSheet.Find -> {
                MintHost {
                    MintFindBar(
                        sheet,
                        onEvent,
                        Modifier
                            .align(Alignment.TopCenter)
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top))
                            .padding(top = 66.dp),
                    )
                }
            }

            // The editor is the novel task's, shown by the wiring task.
            is ReaderSheet.ShareCard -> {}
        }
    }
}

// The reference of the page the actions are for, which the picture is fetched by.
private fun pageRefOf(
    state: ReaderUiState,
    sheet: ReaderSheet.PageActions,
): moe.boundless.core.images.ImageRef? =
    (state.body as? ReaderBody.Comic)
        ?.book
        ?.chapters
        ?.firstOrNull { it.chapterId == sheet.chapterId }
        ?.pages
        ?.getOrNull(sheet.page)

// The address of the page the actions are for, which Live Translation keys its pages by.
private fun pageUrlOf(
    state: ReaderUiState,
    sheet: ReaderSheet.PageActions,
): String? =
    (state.body as? ReaderBody.Comic)
        ?.book
        ?.chapters
        ?.firstOrNull { it.chapterId == sheet.chapterId }
        ?.pages
        ?.getOrNull(sheet.page)
        ?.url

// The chrome is held from the moment a sheet shows until it goes, and let go when the host leaves the screen with one still open.
@Composable
private fun HoldChromeWhileOpen(
    open: Boolean,
    onEvent: (ReaderEvent) -> Unit,
) {
    val latest by rememberUpdatedState(onEvent)
    DisposableEffect(open) {
        if (open) latest(ReaderEvent.HoldChrome(held = true))
        onDispose { if (open) latest(ReaderEvent.HoldChrome(held = false)) }
    }
}
