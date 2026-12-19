package moe.boundless.ui.app.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.novel.ProseFind
import moe.boundless.core.model.translation.NovelDisplay
import moe.boundless.feature.reader.ReaderEvent
import moe.boundless.feature.reader.ReaderSheet
import moe.boundless.feature.reader.translation.TranslationUi
import moe.boundless.ui.app.LocalBackHandler
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.rfind_close
import moe.boundless.ui.app.resources.rfind_hint
import moe.boundless.ui.app.resources.rfind_next
import moe.boundless.ui.app.resources.rfind_none
import moe.boundless.ui.app.resources.rfind_of
import moe.boundless.ui.app.resources.rfind_previous
import moe.boundless.ui.app.resources.rsheet_done
import moe.boundless.ui.app.resources.rtrans_auto
import moe.boundless.ui.app.resources.rtrans_bilingual
import moe.boundless.ui.app.resources.rtrans_original
import moe.boundless.ui.app.resources.rtrans_stop
import moe.boundless.ui.app.resources.rtrans_title
import moe.boundless.ui.app.resources.rtrans_translated
import moe.boundless.ui.app.resources.rtrans_translation
import moe.boundless.ui.mint.MintActionRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintMetrics
import moe.boundless.ui.mint.MintProgressBar
import moe.boundless.ui.mint.MintSheet
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTextField
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Test tags of the novel translation sheet and the find bar. */
public object NovelSheetTags {
    public const val TRANSLATION: String = "reader_novel_translation"
    public const val ORIGINAL: String = "reader_novel_translation_original"
    public const val AUTO: String = "reader_novel_translation_auto"
    public const val STOP: String = "reader_novel_translation_stop"
    public const val FIND: String = "reader_find"
    public const val FIND_FIELD: String = "reader_find_field"
    public const val FIND_COUNT: String = "reader_find_count"
    public const val FIND_PREVIOUS: String = "reader_find_previous"
    public const val FIND_NEXT: String = "reader_find_next"
    public const val FIND_CLOSE: String = "reader_find_close"
}

/** The translation controls of the novel on screen in Mint: its status, original or translation, the display, always translate, stop. */
@Composable
public fun MintNovelTranslationSheet(
    translation: TranslationUi,
    onEvent: (ReaderEvent) -> Unit,
    animate: Boolean = true,
) {
    val novel = translation.novel
    MintSheet(
        { onEvent(ReaderEvent.CloseSheet) },
        Modifier.testTag(NovelSheetTags.TRANSLATION),
        stringResource(Res.string.rtrans_title),
        stringResource(Res.string.rsheet_done),
        animate,
    ) {
        MintBody(novel.statusLine(), Modifier.padding(top = 12.dp), MintColors.Dim)
        if (novel.status?.name == "Working") {
            MintProgressBar(novel.fraction.toFloat(), Modifier.fillMaxWidth().padding(top = 10.dp))
        }
        MintActionRow(
            stringResource(if (novel.showsOriginal) Res.string.rtrans_translation else Res.string.rtrans_original),
            { onEvent(ReaderEvent.ToggleNovelOriginal) },
            Modifier.testTag(NovelSheetTags.ORIGINAL),
            enabled = novel.ready,
        )
        if (!novel.targetRtl) {
            val names =
                mapOf(
                    NovelDisplay.Translated to stringResource(Res.string.rtrans_translated),
                    NovelDisplay.Bilingual to stringResource(Res.string.rtrans_bilingual),
                )
            MintChoices(
                NovelDisplay.entries,
                novel.display,
                { names[it] ?: it.name },
                { onEvent(ReaderEvent.SetNovelDisplay(it)) },
                Modifier.padding(vertical = 8.dp),
            )
        }
        MintToggleRow(
            stringResource(Res.string.rtrans_auto),
            novel.autoTranslated,
            { onEvent(ReaderEvent.SetNovelAutoTranslate(it)) },
            Modifier.testTag(NovelSheetTags.AUTO),
        )
        MintActionRow(
            stringResource(Res.string.rtrans_stop),
            { onEvent(ReaderEvent.SetNovelTranslation(false)) },
            Modifier.testTag(NovelSheetTags.STOP),
        )
    }
}

/**
 * The novel's find bar in Mint: a field on a hairline, the place among the hits, previous and next, and close. It sits under the top
 * controls and is no sheet, since the page behind it is what the hits are marked on. Back closes it.
 */
@Composable
public fun MintFindBar(
    sheet: ReaderSheet.Find,
    onEvent: (ReaderEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    // Kept here: the holder answers a moment later and a field that waits for it loses its cursor.
    var typed by rememberSaveable { mutableStateOf(sheet.query) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LocalBackHandler.current(true) { onEvent(ReaderEvent.CloseSheet) }
    val canStep = sheet.matchCount > 0
    val count =
        when {
            ProseFind.normalizeQuery(typed).isEmpty() -> {
                ""
            }

            sheet.matchCount <= 0 -> {
                stringResource(Res.string.rfind_none)
            }

            else -> {
                stringResource(
                    Res.string.rfind_of,
                    sheet.current + 1,
                    "${sheet.matchCount}${if (sheet.matchCount >= ProseFind.MAX_MATCHES) "+" else ""}",
                )
            }
        }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .background(MintColors.Surface)
            .border(MintMetrics.Hairline, MintColors.Line)
            .padding(start = MintMetrics.Gutter, end = 8.dp)
            .testTag(NovelSheetTags.FIND),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MintTextField(
            typed,
            {
                typed = it
                onEvent(ReaderEvent.FindQuery(it))
            },
            Modifier.weight(1f),
            placeholder = stringResource(Res.string.rfind_hint),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { if (canStep) onEvent(ReaderEvent.FindStep(1)) }),
            fieldModifier = Modifier.focusRequester(focus).testTag(NovelSheetTags.FIND_FIELD),
        )
        MonoLabel(count, Modifier.padding(horizontal = 8.dp).testTag(NovelSheetTags.FIND_COUNT))
        MintTextAction(
            "↑",
            { onEvent(ReaderEvent.FindStep(-1)) },
            Modifier.testTag(NovelSheetTags.FIND_PREVIOUS),
            enabled = canStep,
            description = stringResource(Res.string.rfind_previous),
        )
        Spacer(Modifier.width(4.dp))
        MintTextAction(
            "↓",
            { onEvent(ReaderEvent.FindStep(1)) },
            Modifier.testTag(NovelSheetTags.FIND_NEXT),
            enabled = canStep,
            description = stringResource(Res.string.rfind_next),
        )
        Spacer(Modifier.width(4.dp))
        MintTextAction(
            "✕",
            { onEvent(ReaderEvent.CloseSheet) },
            Modifier.testTag(NovelSheetTags.FIND_CLOSE),
            tone = MintTone.Dim,
            description = stringResource(Res.string.rfind_close),
        )
    }
}
