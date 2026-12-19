package moe.boundless.data.translation

import moe.boundless.core.model.translation.DeviceLanguage
import moe.boundless.core.model.translation.EnglishDevice
import moe.boundless.core.model.translation.TranslationCatalog
import okio.FileSystem
import okio.Path
import org.koin.core.module.Module
import org.koin.dsl.module

/** The folder the cache of translated pages and chapters lives in. */
public class TranslationCacheRoot(
    public val path: Path,
)

/**
 * Binds the cache and the two services. A platform with a translator binds the recognizer, the translator, the platform description, the
 * device language and the cache folder after this module, so they win; the defaults translate nothing and keep the cache under the system
 * temporary directory, which a test graph can use as it is.
 */
public val translationDataModule: Module =
    module {
        single { TranslationCacheRoot(FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-translation") }
        single<PageTextRecognizer> { NoTranslation }
        single<LanguageIdentifier> { get<PageTextRecognizer>() }
        single<OfflineTranslator> { NoTranslation }
        single { TranslationPlatform(supported = false, canRemovePacks = false, apple = false) }
        single<DeviceLanguage> { EnglishDevice }
        single { TranslationCatalog(get<TranslationPlatform>().apple) }
        single { TranslationCache(FileSystem.SYSTEM, get<TranslationCacheRoot>().path) }
        single { PageTranslationService(get(), get(), get(), get(), get(), get(), get(), get()) }
        single { TextTranslationService(get(), get(), get(), get(), get(), get(), get(), get()) }
    }
