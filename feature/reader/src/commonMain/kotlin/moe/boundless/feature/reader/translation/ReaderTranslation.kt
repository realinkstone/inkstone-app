package moe.boundless.feature.reader.translation

import moe.boundless.core.model.translation.DeviceLanguage
import moe.boundless.core.model.translation.TranslationCatalog
import moe.boundless.core.preferences.TranslationPreferences
import moe.boundless.data.translation.OfflineTranslator
import moe.boundless.data.translation.PageTranslationService
import moe.boundless.data.translation.TextTranslationService
import moe.boundless.data.translation.TranslationPlatform

/** What the reader needs of Live Translation, gathered so the services do not grow a parameter for each part. */
internal class ReaderTranslation(
    val pages: PageTranslationService,
    val text: TextTranslationService,
    val translator: OfflineTranslator,
    val preferences: TranslationPreferences,
    val platform: TranslationPlatform,
    val catalog: TranslationCatalog,
    val device: DeviceLanguage,
)
