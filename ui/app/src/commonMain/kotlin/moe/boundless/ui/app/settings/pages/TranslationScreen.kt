package moe.boundless.ui.app.settings.pages

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.reader.PageTransfer
import moe.boundless.core.model.translation.NovelDisplay
import moe.boundless.core.model.translation.TranslationLanguage
import moe.boundless.feature.settings.translation.TranslationEvent
import moe.boundless.feature.settings.translation.TranslationUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.settings_choose
import moe.boundless.ui.app.resources.settings_remove
import moe.boundless.ui.app.resources.translation_auto_titles
import moe.boundless.ui.app.resources.translation_bilingual
import moe.boundless.ui.app.resources.translation_built_in
import moe.boundless.ui.app.resources.translation_checking
import moe.boundless.ui.app.resources.translation_clear
import moe.boundless.ui.app.resources.translation_clear_action
import moe.boundless.ui.app.resources.translation_clear_note
import moe.boundless.ui.app.resources.translation_credit_apple
import moe.boundless.ui.app.resources.translation_credit_google
import moe.boundless.ui.app.resources.translation_detect
import moe.boundless.ui.app.resources.translation_download
import moe.boundless.ui.app.resources.translation_downloading
import moe.boundless.ui.app.resources.translation_intro
import moe.boundless.ui.app.resources.translation_languages
import moe.boundless.ui.app.resources.translation_languages_note
import moe.boundless.ui.app.resources.translation_novel_language
import moe.boundless.ui.app.resources.translation_novels
import moe.boundless.ui.app.resources.translation_novels_note
import moe.boundless.ui.app.resources.translation_on_device
import moe.boundless.ui.app.resources.translation_packs
import moe.boundless.ui.app.resources.translation_page_language
import moe.boundless.ui.app.resources.translation_phone_language
import moe.boundless.ui.app.resources.translation_show_as
import moe.boundless.ui.app.resources.translation_stop_auto
import moe.boundless.ui.app.resources.translation_storage
import moe.boundless.ui.app.resources.translation_title
import moe.boundless.ui.app.resources.translation_translate_into
import moe.boundless.ui.app.resources.translation_translated
import moe.boundless.ui.app.resources.translation_unsupported
import moe.boundless.ui.app.resources.translation_wifi_only
import moe.boundless.ui.app.resources.translation_wifi_only_note
import moe.boundless.ui.app.settings.MintPick
import moe.boundless.ui.app.settings.MintPickRow
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** The Live translation page in Mint: the languages, novels, the packs on the device and what the feature keeps. */
@Composable
public fun TranslationScreen(
    state: TranslationUiState,
    onEvent: (TranslationEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    Box(modifier.fillMaxSize().testTag("translation_list")) {
        MintSettingsPage(stringResource(Res.string.translation_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            MintBody(
                stringResource(if (state.supported) Res.string.translation_intro else Res.string.translation_unsupported),
                color = MintColors.Dim,
            )
            if (!state.supported) return@MintSettingsPage
            Languages(state, onEvent, animate)
            Novels(state, onEvent, animate)
            Packs(state, onEvent, animate)
            MintSection(stringResource(Res.string.translation_storage))
            MintLineRow(
                stringResource(Res.string.translation_clear),
                Modifier.testTag("translation_clear"),
                note = null,
            ) {
                MintTextAction(
                    stringResource(Res.string.translation_clear_action),
                    { onEvent(TranslationEvent.ClearSaved) },
                    tone = MintTone.Error,
                )
            }
            MintBody(stringResource(Res.string.translation_clear_note, PageTransfer.size(state.cacheBytes)), color = MintColors.Dim)
            MintBody(
                stringResource(if (state.apple) Res.string.translation_credit_apple else Res.string.translation_credit_google),
                Modifier.padding(top = 14.dp),
                color = MintColors.Dim,
            )
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(TranslationEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
}

private fun TranslationUiState.label(code: String): String {
    for (list in listOf(targets, novelSources, readableSources)) {
        list.firstOrNull { it.code == code }?.let { return it.label }
    }
    return code
}

private fun List<TranslationLanguage>.picks(): List<MintPick> = map { MintPick(it.code, it.label) }

@Composable
private fun Languages(
    state: TranslationUiState,
    onEvent: (TranslationEvent) -> Unit,
    animate: Boolean,
) {
    MintSection(stringResource(Res.string.translation_languages))
    val phone = stringResource(Res.string.translation_phone_language, state.label(state.deviceTarget))
    val detect = stringResource(Res.string.translation_detect)
    MintPickRow(
        stringResource(Res.string.translation_translate_into),
        listOf(MintPick("", phone)) + state.targets.picks(),
        state.target,
        { onEvent(TranslationEvent.SetTarget(it)) },
        Modifier.testTag("translation_target"),
        animate = animate,
    )
    MintPickRow(
        stringResource(Res.string.translation_page_language),
        listOf(MintPick("auto", detect)) + state.readableSources.picks(),
        state.source,
        { onEvent(TranslationEvent.SetSource(it)) },
        Modifier.testTag("translation_source"),
        animate = animate,
    )
    MintBody(stringResource(Res.string.translation_languages_note), color = MintColors.Dim)
}

@Composable
private fun Novels(
    state: TranslationUiState,
    onEvent: (TranslationEvent) -> Unit,
    animate: Boolean,
) {
    MintSection(stringResource(Res.string.translation_novels))
    val detect = stringResource(Res.string.translation_detect)
    MintPickRow(
        stringResource(Res.string.translation_novel_language),
        listOf(MintPick("auto", detect)) + state.novelSources.picks(),
        state.novelSource,
        { onEvent(TranslationEvent.SetNovelSource(it)) },
        Modifier.testTag("translation_novel_source"),
        animate = animate,
    )
    MonoLabel(stringResource(Res.string.translation_show_as), Modifier.padding(top = 10.dp, bottom = 6.dp), MintColors.Body)
    val translated = stringResource(Res.string.translation_translated)
    val bilingual = stringResource(Res.string.translation_bilingual)
    MintChoices(
        NovelDisplay.entries.toList(),
        state.novelDisplay,
        { if (it == NovelDisplay.Bilingual) bilingual else translated },
        { onEvent(TranslationEvent.SetNovelDisplay(it)) },
        Modifier.testTag("translation_display"),
    )
    if (state.autoTranslatedTitles > 0) {
        MintLineRow(
            stringResource(Res.string.translation_stop_auto),
            Modifier.testTag("translation_stop_auto"),
            note = stringResource(Res.string.translation_auto_titles, state.autoTranslatedTitles),
        ) {
            MintTextAction(stringResource(Res.string.translation_clear_action), { onEvent(TranslationEvent.ClearAutoTranslated) })
        }
    }
    MintBody(stringResource(Res.string.translation_novels_note), color = MintColors.Dim)
}

@Composable
private fun Packs(
    state: TranslationUiState,
    onEvent: (TranslationEvent) -> Unit,
    animate: Boolean,
) {
    MintSection(stringResource(Res.string.translation_packs))
    MintToggleRow(
        stringResource(Res.string.translation_wifi_only),
        state.wifiOnly,
        { onEvent(TranslationEvent.SetWifiOnly(it)) },
        Modifier.testTag("translation_wifi_only"),
        note = stringResource(Res.string.translation_wifi_only_note),
    )
    val packs = state.packs
    if (packs == null) {
        MintLineRow(stringResource(Res.string.translation_checking)) { MintSpinner() }
        return
    }
    for (pack in packs) {
        MintLineRow(
            pack.label,
            Modifier.testTag("translation_pack_${pack.code}"),
            note = stringResource(if (pack.code == "en") Res.string.translation_built_in else Res.string.translation_on_device),
        ) {
            if (pack.code != "en") {
                if (pack.code in state.busy) {
                    MintSpinner()
                } else if (state.canRemovePacks) {
                    MintTextAction(
                        stringResource(Res.string.settings_remove),
                        { onEvent(TranslationEvent.Delete(pack.code)) },
                        Modifier.testTag("translation_remove_${pack.code}"),
                        tone = MintTone.Error,
                    )
                }
            }
        }
    }
    val choose = stringResource(Res.string.settings_choose)
    val downloading = stringResource(Res.string.translation_downloading)
    MintPickRow(
        stringResource(Res.string.translation_download),
        listOf(MintPick("", if (state.busy.isEmpty()) choose else downloading)) + state.downloadable.picks(),
        "",
        { if (it.isNotEmpty()) onEvent(TranslationEvent.Download(it)) },
        Modifier.testTag("translation_download"),
        animate = animate,
    )
}
