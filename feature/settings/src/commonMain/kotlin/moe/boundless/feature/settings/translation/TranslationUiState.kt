package moe.boundless.feature.settings.translation

import moe.boundless.core.common.UserMessage
import moe.boundless.core.model.translation.NovelDisplay
import moe.boundless.core.model.translation.TranslationLanguage

/** Everything the Live Translation page shows. */
public data class TranslationUiState(
    val isLoaded: Boolean = false,
    /** Whether this build can translate at all. A device that cannot says so and the controls stay out of the way. */
    val supported: Boolean = true,
    /** Whether the platform lets the app remove a language pack. Apple keeps them. */
    val canRemovePacks: Boolean = true,
    /** Whether the platform is Apple, which words the credit line and the place packs are removed. */
    val apple: Boolean = false,
    /** The language pages are translated into, or empty while it follows the phone. */
    val target: String = "",
    /** The language the phone is set to, as a translator code, shown beside "Phone language". */
    val deviceTarget: String = "en",
    /** `auto`, or the language pages are read as. */
    val source: String = "auto",
    val novelSource: String = "auto",
    val novelDisplay: NovelDisplay = NovelDisplay.Translated,
    val autoTranslatedTitles: Int = 0,
    val wifiOnly: Boolean = true,
    /** The languages a page can be translated into. */
    val targets: List<TranslationLanguage> = emptyList(),
    /** The languages whose writing the recognizer reads. */
    val readableSources: List<TranslationLanguage> = emptyList(),
    /** The languages a novel can be translated from. */
    val novelSources: List<TranslationLanguage> = emptyList(),
    /** The packs on the device, sorted by code, or null while the device is being asked. */
    val packs: List<TranslationLanguage>? = null,
    /** The languages offered that are not on the device yet. */
    val downloadable: List<TranslationLanguage> = emptyList(),
    /** The packs being downloaded or removed now. */
    val busy: Set<String> = emptySet(),
    val cacheBytes: Long = 0L,
    val message: UserMessage? = null,
)

/** What the reader can do on the Live Translation page. */
public sealed interface TranslationEvent {
    /** Translate into [code], or follow the phone when it is empty. */
    public data class SetTarget(
        val code: String,
    ) : TranslationEvent

    public data class SetSource(
        val code: String,
    ) : TranslationEvent

    public data class SetNovelSource(
        val code: String,
    ) : TranslationEvent

    public data class SetNovelDisplay(
        val display: NovelDisplay,
    ) : TranslationEvent

    /** Stop every title from opening translated. */
    public data object ClearAutoTranslated : TranslationEvent

    public data class SetWifiOnly(
        val on: Boolean,
    ) : TranslationEvent

    public data class Download(
        val code: String,
    ) : TranslationEvent

    public data class Delete(
        val code: String,
    ) : TranslationEvent

    /** Delete the saved translations of pages and chapters. */
    public data object ClearSaved : TranslationEvent

    /** The page came to the front: the packs may have changed in the system. */
    public data object Resumed : TranslationEvent

    public data class MessageShown(
        val id: Long,
    ) : TranslationEvent
}
