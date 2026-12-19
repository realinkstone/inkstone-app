package moe.boundless.kmp.translation

import coil3.SingletonImageLoader
import coil3.network.okhttp.asNetworkClient
import moe.boundless.core.images.ImageDescrambleGateway
import moe.boundless.core.images.ImageRequestResolver
import moe.boundless.core.model.translation.DeviceLanguage
import moe.boundless.data.translation.OfflineTranslator
import moe.boundless.data.translation.PageTextRecognizer
import moe.boundless.data.translation.TranslationCacheRoot
import moe.boundless.data.translation.TranslationPlatform
import okhttp3.OkHttpClient
import okio.Path.Companion.toPath
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module
import java.util.Locale

/**
 * The Android half of Live Translation: ML Kit reads and translates, the cache lives under the app's cache folder, and the phone's language
 * is the one the system reports. Listed after the settings module, which brings the translation data module whose quiet defaults these
 * replace.
 */
internal val androidTranslationModule: Module =
    module {
        single {
            val context = androidContext()
            PageFiles(
                context = context,
                imageLoader = { SingletonImageLoader.get(context) },
                resolver = { get<ImageRequestResolver>() },
                gateway = { get<ImageDescrambleGateway>() },
                client = lazy { OkHttpClient.Builder().build().asNetworkClient() },
                dispatchers = get(),
            )
        }
        single { MlKitTranslation(androidContext(), get()) }
        single<PageTextRecognizer> { get<MlKitTranslation>() }
        single<OfflineTranslator> { get<MlKitTranslation>() }
        single { TranslationPlatform(supported = true, canRemovePacks = true, apple = false) }
        single { DeviceLanguage { Locale.getDefault().language } }
        single { TranslationCacheRoot(androidContext().cacheDir.path.toPath() / "page_translation") }
    }
