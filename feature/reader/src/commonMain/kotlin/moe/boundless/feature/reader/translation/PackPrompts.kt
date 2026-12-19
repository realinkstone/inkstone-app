package moe.boundless.feature.reader.translation

import kotlinx.coroutines.CancellationException
import moe.boundless.core.model.translation.TranslationException
import moe.boundless.feature.reader.ReaderToastIcon
import moe.boundless.feature.reader.session.ReaderHost

/**
 * The language pack question of Live Translation (the Flutter `offerLanguagePacks`), for a page of a comic and a chapter of a novel
 * alike: it offers the packs a translation needs, downloads them when the reader says yes, and makes every page or chapter ask again. What
 * it knows is in the state ([TranslationUi.prompt], [TranslationUi.packsDeclined], [TranslationUi.retry]), so two parts of the reader can
 * share it.
 */
internal class PackPrompts(
    private val host: ReaderHost,
) {
    private val translation get() = host.services.translation

    /** Asks whether to download [languages] for what is being translated ([noun] is `page` or `chapter`), unless one question is open. */
    fun offer(
        languages: List<String>,
        noun: String,
    ) {
        val t = translation ?: return
        if (languages.isEmpty() || host.current.translation.prompt != null) return
        edit { it.copy(prompt = TranslationPrompt.Download(languages, languages.map(t.catalog::label), noun)) }
    }

    /** The reader said no: nothing asks again until translation is turned on by hand. */
    fun decline() {
        edit { it.copy(prompt = null, packsDeclined = true) }
    }

    /** The reader said yes: downloads the packs one by one, with the progress in the state, then tells everyone to ask again. */
    suspend fun download(prompt: TranslationPrompt.Download) {
        val t = translation ?: return
        val wifiOnly = t.preferences.current().wifiOnly
        try {
            for ((i, code) in prompt.languages.withIndex()) {
                edit { it.copy(prompt = TranslationPrompt.Downloading("Downloading ${prompt.names[i]}…")) }
                t.translator.download(code, wifiOnly)
            }
        } catch (e: TranslationException) {
            edit { it.copy(prompt = null) }
            host.toast(e.message, ReaderToastIcon.Translate)
            return
        } catch (e: CancellationException) {
            throw e
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            edit { it.copy(prompt = null) }
            host.toast("Could not download the language pack.", ReaderToastIcon.Translate)
            return
        }
        t.pages.forgetAll()
        edit { it.copy(prompt = null, retry = it.retry + 1) }
        host.toast("Language packs ready.", ReaderToastIcon.Translate)
    }

    private fun edit(change: (TranslationUi) -> TranslationUi) {
        host.update { it.copy(translation = change(it.translation)) }
    }
}
