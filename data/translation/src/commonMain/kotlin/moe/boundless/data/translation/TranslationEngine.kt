package moe.boundless.data.translation

import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.translation.OcrScript
import moe.boundless.core.model.translation.RecognitionResult
import moe.boundless.core.model.translation.TranslationException

/** Tells what language a piece of text is written in, on the device. */
public interface LanguageIdentifier {
    /** The language of [text] as a translator code, or null when unsure. */
    public suspend fun identify(text: String): String?
}

/** Reads the text on a page image on the device. The platform fetches the picture itself, so its session and headers apply. */
public interface PageTextRecognizer : LanguageIdentifier {
    /** The text lines of [page] read as [script], in the page's own pixels. */
    public suspend fun recognize(
        page: ImageRef,
        script: OcrScript,
    ): RecognitionResult
}

/** Translates text on the device with downloadable language packs. */
public interface OfflineTranslator {
    /** The codes of the language packs on the device. */
    public suspend fun downloadedLanguages(): Set<String>

    /** Downloads the pack for [code]; with [wifiOnly] a mobile connection ends in `needs_wifi`. */
    public suspend fun download(
        code: String,
        wifiOnly: Boolean,
    )

    /** Removes the pack for [code], where the platform lets the app. */
    public suspend fun delete(code: String)

    /** [texts] from [source] into [target], same order. Both languages' packs must already be on the device. */
    public suspend fun translate(
        source: String,
        target: String,
        texts: List<String>,
    ): List<String>
}

/** What a platform can do. */
public data class TranslationPlatform(
    /** Whether this build can translate at all: ML Kit on Android, Vision and Translation on iOS 18 or later and the Mac. */
    val supported: Boolean,
    /** Android keeps its language packs in the app; Apple owns them, so the app cannot remove one. */
    val canRemovePacks: Boolean,
    /** Whether the language list is Apple's smaller set. */
    val apple: Boolean,
)

/** The engine of a device with no translation: every call says so. */
public object NoTranslation : PageTextRecognizer, OfflineTranslator {
    private fun unsupported(): Nothing = throw TranslationException("unsupported", "Live Translation is not available on this device.")

    override suspend fun identify(text: String): String? = null

    override suspend fun recognize(
        page: ImageRef,
        script: OcrScript,
    ): RecognitionResult = unsupported()

    override suspend fun downloadedLanguages(): Set<String> = emptySet()

    override suspend fun download(
        code: String,
        wifiOnly: Boolean,
    ): Unit = unsupported()

    override suspend fun delete(code: String): Unit = unsupported()

    override suspend fun translate(
        source: String,
        target: String,
        texts: List<String>,
    ): List<String> = unsupported()
}
