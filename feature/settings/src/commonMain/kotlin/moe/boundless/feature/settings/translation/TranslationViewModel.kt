package moe.boundless.feature.settings.translation

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import moe.boundless.core.common.IdSequence
import moe.boundless.core.common.ScreenViewModel
import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.translation.DeviceLanguage
import moe.boundless.core.model.translation.TranslationCatalog
import moe.boundless.core.model.translation.TranslationException
import moe.boundless.core.model.translation.TranslationLanguage
import moe.boundless.core.model.translation.TranslationLanguages
import moe.boundless.core.model.translation.TranslationSettings
import moe.boundless.core.preferences.TranslationPreferences
import moe.boundless.data.translation.OfflineTranslator
import moe.boundless.data.translation.PageTranslationService
import moe.boundless.data.translation.TextTranslationService
import moe.boundless.data.translation.TranslationCache
import moe.boundless.data.translation.TranslationPlatform

/**
 * State holder of the Live Translation page (the Flutter `TranslationSettingsScreen`): the languages for comics and for novels, the
 * language packs on this device, and what the feature keeps. A change of the target or the page language makes the translated pages
 * in memory stale, so the page service forgets them and the next request reads them again.
 */
public class TranslationViewModel internal constructor(
    private val preferences: TranslationPreferences,
    private val translator: OfflineTranslator,
    private val cache: TranslationCache,
    private val pages: PageTranslationService,
    private val text: TextTranslationService,
    private val catalog: TranslationCatalog,
    private val device: DeviceLanguage,
    private val platform: TranslationPlatform,
) : ScreenViewModel<TranslationUiState, TranslationEvent>() {
    private val mutableState =
        MutableStateFlow(
            TranslationUiState(
                supported = platform.supported,
                canRemovePacks = platform.canRemovePacks,
                apple = platform.apple,
                targets = catalog.offered,
                readableSources = catalog.readableSources,
                novelSources = catalog.novelSources,
            ),
        )
    override val state: StateFlow<TranslationUiState> = mutableState.asStateFlow()

    private val ids = IdSequence()

    init {
        viewModelScope.launch { preferences.settings.collect { settings -> mutableState.update { it.withSettings(settings) } } }
        refresh()
    }

    override fun onEvent(event: TranslationEvent) {
        when (event) {
            is TranslationEvent.SetTarget -> {
                val code = if (catalog.languageFor(event.code) == null) "" else event.code
                change(forgetPages = true) { it.copy(target = code) }
            }

            is TranslationEvent.SetSource -> {
                val code = event.code.takeIf { it == TranslationSettings.AUTO || readable(it) } ?: TranslationSettings.AUTO
                change(forgetPages = true) { it.copy(source = code) }
            }

            is TranslationEvent.SetNovelSource -> {
                val code =
                    event.code.takeIf { it == TranslationSettings.AUTO || catalog.languageFor(it) != null } ?: TranslationSettings.AUTO
                change { it.copy(novelSource = code) }
            }

            is TranslationEvent.SetNovelDisplay -> {
                change { it.copy(novelDisplay = event.display) }
            }

            TranslationEvent.ClearAutoTranslated -> {
                change { it.copy(novelAutoTitles = emptySet()) }
            }

            is TranslationEvent.SetWifiOnly -> {
                change { it.copy(wifiOnly = event.on) }
            }

            is TranslationEvent.Download -> {
                download(event.code)
            }

            is TranslationEvent.Delete -> {
                delete(event.code)
            }

            TranslationEvent.ClearSaved -> {
                viewModelScope.launch {
                    cache.clear()
                    pages.forgetAll()
                    text.forgetAll()
                    refresh()
                }
            }

            TranslationEvent.Resumed -> {
                refresh()
            }

            is TranslationEvent.MessageShown -> {
                mutableState.update { if (it.message?.id == event.id) it.copy(message = null) else it }
            }
        }
    }

    private fun readable(code: String): Boolean = TranslationLanguages.ocrScriptFor(code) != null && catalog.languageFor(code) != null

    private fun change(
        forgetPages: Boolean = false,
        edit: (TranslationSettings) -> TranslationSettings,
    ) {
        viewModelScope.launch {
            preferences.update(edit)
            if (forgetPages) pages.forgetAll()
        }
    }

    private fun refresh() {
        viewModelScope.launch {
            val packs = runCatching { translator.downloadedLanguages() }.getOrDefault(emptySet())
            val bytes = cache.sizeBytes()
            mutableState.update { it.withPacks(packs, bytes) }
        }
    }

    private fun download(code: String) {
        if (code in mutableState.value.busy) return
        mutableState.update { it.copy(busy = it.busy + code) }
        viewModelScope.launch {
            try {
                translator.download(code, wifiOnly = preferences.current().wifiOnly)
                pages.forgetAll()
            } catch (e: TranslationException) {
                say(e.message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say("Could not download the language pack")
            } finally {
                mutableState.update { it.copy(busy = it.busy - code) }
                refresh()
            }
        }
    }

    private fun delete(code: String) {
        if (code in mutableState.value.busy) return
        mutableState.update { it.copy(busy = it.busy + code) }
        viewModelScope.launch {
            try {
                translator.delete(code)
                pages.forgetAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                say("Could not remove the language pack")
            } finally {
                mutableState.update { it.copy(busy = it.busy - code) }
                refresh()
            }
        }
    }

    private fun say(message: String) {
        mutableState.update { it.copy(message = UserMessage(ids.next(), message, isError = true)) }
    }

    private fun TranslationUiState.withSettings(settings: TranslationSettings): TranslationUiState =
        copy(
            isLoaded = true,
            target = settings.target,
            deviceTarget = catalog.normalize(device.tag()),
            source = settings.source,
            novelSource = settings.novelSource,
            novelDisplay = settings.novelDisplay,
            autoTranslatedTitles = settings.novelAutoTitles.size,
            wifiOnly = settings.wifiOnly,
        )

    private fun TranslationUiState.withPacks(
        packs: Set<String>,
        bytes: Long,
    ): TranslationUiState =
        copy(
            packs = packs.sorted().map { code -> catalog.languageFor(code) ?: TranslationLanguage(code, code) },
            downloadable = catalog.offered.filter { it.code !in packs },
            cacheBytes = bytes,
        )
}
