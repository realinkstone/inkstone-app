package moe.boundless.ui.app.reader

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.translation.TranslationUi
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.rsheet_actions
import moe.boundless.ui.app.resources.rsheet_cancel
import moe.boundless.ui.app.resources.rsheet_done
import moe.boundless.ui.app.resources.rsheet_go
import moe.boundless.ui.app.resources.rsheet_jump
import moe.boundless.ui.app.resources.rsheet_jump_field
import moe.boundless.ui.app.resources.rsheet_jump_range
import moe.boundless.ui.app.resources.rsheet_offer_message
import moe.boundless.ui.app.resources.rsheet_offer_not_now
import moe.boundless.ui.app.resources.rsheet_offer_on
import moe.boundless.ui.app.resources.rsheet_offer_title
import moe.boundless.ui.app.resources.rsheet_reload
import moe.boundless.ui.app.resources.rsheet_save
import moe.boundless.ui.app.resources.rsheet_share
import moe.boundless.ui.app.resources.rsheet_show_original
import moe.boundless.ui.app.resources.rsheet_show_translation
import moe.boundless.ui.app.resources.rsheet_stop_chapter
import moe.boundless.ui.app.resources.rsheet_stop_page
import moe.boundless.ui.app.resources.rsheet_translate_chapter
import moe.boundless.ui.app.resources.rsheet_translate_page
import moe.boundless.ui.app.settings.SettingsSlider
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintTone
import org.jetbrains.compose.resources.stringResource

/** Test tags of the page actions, the jump dialog and the selection offer. */
public object PageSheetTags {
    public const val ACTIONS: String = "reader_page_actions"
    public const val RELOAD: String = "reader_page_reload"
    public const val JUMP: String = "reader_page_jump"
    public const val SHARE: String = "reader_page_share"
    public const val SAVE: String = "reader_page_save"
    public const val TRANSLATE: String = "reader_page_translate"
    public const val ORIGINAL: String = "reader_page_original"
    public const val STOP: String = "reader_page_stop"
    public const val CHAPTER: String = "reader_page_translate_chapter"
    public const val JUMP_DIALOG: String = "reader_jump_dialog"
    public const val JUMP_FIELD: String = "reader_jump_field"
    public const val JUMP_GO: String = "reader_jump_go"
    public const val OFFER: String = "reader_selection_offer"
}

/**
 * The page actions of a long press in Mint: the Live Translation rows when it is on, Reload chapter, Jump to page, and Share and Save
 * image where the platform passes them ([onShare], [onSave] null hides them). [page] counts from 0. [extras] are more rows a
 * platform adds at the end (the desktop's Copy and Open image).
 */
@Composable
public fun MintPageActionsSheet(
    page: Int,
    chapterId: String,
    pageUrl: String?,
    translation: TranslationUi,
    onEvent: (ReaderEvent) -> Unit,
    onShare: (() -> Unit)? = null,
    onSave: (() -> Unit)? = null,
    animate: Boolean = true,
    extras: List<Pair<String, () -> Unit>> = emptyList(),
) {
    val close = { onEvent(ReaderEvent.CloseSheet) }
    MintSheet(
        close,
        Modifier.testTag(PageSheetTags.ACTIONS),
        stringResource(Res.string.rsheet_actions, page + 1),
        stringResource(Res.string.rsheet_done),
        animate,
    ) {
        if (translation.available && pageUrl != null) {
            if (!translation.wants(pageUrl)) {
                Row(Res.string.rsheet_translate_page, PageSheetTags.TRANSLATE) {
                    close()
                    onEvent(ReaderEvent.TranslatePage(chapterId, page))
                }
            } else {
                val original = translation.showsOriginal(pageUrl)
                Row(if (original) Res.string.rsheet_show_translation else Res.string.rsheet_show_original, PageSheetTags.ORIGINAL) {
                    close()
                    onEvent(ReaderEvent.ToggleOriginal(chapterId, page))
                }
                if (translation.isManual(pageUrl)) {
                    Row(Res.string.rsheet_stop_page, PageSheetTags.STOP) {
                        close()
                        onEvent(ReaderEvent.StopTranslatingPage(chapterId, page))
                    }
                }
            }
            Row(if (translation.chapterOn) Res.string.rsheet_stop_chapter else Res.string.rsheet_translate_chapter, PageSheetTags.CHAPTER) {
                close()
                onEvent(ReaderEvent.SetChapterTranslation(!translation.chapterOn))
            }
        }
        Row(Res.string.rsheet_reload, PageSheetTags.RELOAD) { onEvent(ReaderEvent.ReloadChapter) }
        Row(Res.string.rsheet_jump, PageSheetTags.JUMP) { onEvent(ReaderEvent.OpenJumpToPage) }
        if (onShare != null) Row(Res.string.rsheet_share, PageSheetTags.SHARE, onShare)
        if (onSave != null) Row(Res.string.rsheet_save, PageSheetTags.SAVE, onSave)
        for ((label, run) in extras) MintActionRow(label, run)
    }
}

@Composable
private fun Row(
    text: org.jetbrains.compose.resources.StringResource,
    tag: String,
    onClick: () -> Unit,
) {
    MintActionRow(stringResource(text), onClick, Modifier.testTag(tag))
}

/**
 * Jump to page in Mint: a number field and a slider over the same page, held to the chapter's [pageCount]. Go sends the page from 0;
 * Cancel and the dimmed screen close the sheet.
 */
@Composable
public fun MintJumpToPageDialog(
    pageCount: Int,
    current: Int,
    onEvent: (ReaderEvent) -> Unit,
    animate: Boolean = true,
) {
    var typed by remember(pageCount, current) { mutableStateOf((current + 1).coerceIn(1, pageCount.coerceAtLeast(1)).toString()) }
    val number = typed.toIntOrNull()?.takeIf { it in 1..pageCount }
    val go = { number?.let { onEvent(ReaderEvent.JumpToPage(it - 1)) } }
    MintDialog(
        stringResource(Res.string.rsheet_jump),
        { onEvent(ReaderEvent.CloseSheet) },
        Modifier.testTag(PageSheetTags.JUMP_DIALOG),
        stringResource(Res.string.rsheet_jump_range, pageCount),
        animate,
        content = {
            MintTextField(
                typed,
                { text -> typed = text.filter(Char::isDigit).take(6) },
                label = stringResource(Res.string.rsheet_jump_field),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { go() }),
                fieldModifier = Modifier.testTag(PageSheetTags.JUMP_FIELD),
                isError = typed.isNotEmpty() && number == null,
            )
            if (pageCount > 1) {
                SettingsSlider(
                    (number ?: 1).toDouble(),
                    1.0,
                    pageCount.toDouble(),
                    1.0,
                    { typed = it.toInt().toString() },
                    Modifier.padding(top = 12.dp),
                    onHeld = { held -> held?.let { typed = it.toInt().toString() } },
                )
            }
        },
    ) {
        MintTextAction(stringResource(Res.string.rsheet_cancel), { onEvent(ReaderEvent.CloseSheet) })
        MintTextAction(
            stringResource(Res.string.rsheet_go),
            { go() },
            Modifier.testTag(PageSheetTags.JUMP_GO),
            MintTone.Accent,
            number != null,
        )
    }
}

/** The offer to turn on Show Actions on Long Tap, so text can be selected for a highlight or a note. */
@Composable
public fun MintSelectionOfferDialog(
    onEvent: (ReaderEvent) -> Unit,
    animate: Boolean = true,
) {
    MintDialog(
        stringResource(Res.string.rsheet_offer_title),
        { onEvent(ReaderEvent.DeclineSelectionOffer) },
        Modifier.testTag(PageSheetTags.OFFER),
        stringResource(Res.string.rsheet_offer_message),
        animate,
    ) {
        MintTextAction(stringResource(Res.string.rsheet_offer_not_now), { onEvent(ReaderEvent.DeclineSelectionOffer) })
        MintTextAction(stringResource(Res.string.rsheet_offer_on), { onEvent(ReaderEvent.AcceptSelectionOffer) }, tone = MintTone.Accent)
    }
}
