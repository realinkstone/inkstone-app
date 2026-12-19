package moe.boundless.kmp.reader.platform

import coil3.SingletonImageLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import moe.boundless.core.common.DispatcherProvider
import moe.boundless.core.preferences.ReadingCachePreferences
import moe.boundless.data.upscale.UpscaleService
import moe.boundless.feature.reader.platform.AssumingOnlineNetworkClassSource
import moe.boundless.feature.reader.platform.NetworkClassSource
import moe.boundless.feature.reader.platform.PageWarmer
import moe.boundless.feature.reader.platform.ReaderDevice
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The Android half of the reader's platform seams. Listed after `readerFeatureModule`, so its three bindings replace the quiet
 * defaults there (the last definition wins). [ReaderLoaders] is the process scoped holder the reader's route leases from and the
 * warmer reads.
 */
internal val androidReaderModule: Module =
    module {
        single { GlTextureLimit(get<DispatcherProvider>().io) }
        single<ReaderDevice> {
            val facts = AndroidDeviceFacts(androidContext())
            AndroidReaderDevice(facts::read, get(), lazy { get<UpscaleService>() }, CoroutineScope(SupervisorJob() + Dispatchers.Default))
        }
        single<NetworkClassSource> { AssumingOnlineNetworkClassSource(ConnectivityNetworkClassSource(androidContext()), get()) }
        single {
            val context = androidContext()
            val device = get<ReaderDevice>()
            val limits = get<ReadingCachePreferences>()
            ReaderLoaders(
                tier = { device.tier },
                // A reader opens on the main thread: the preference is already read by then, so this does not wait on the disk.
                diskBytes = { runBlocking { limits.current().cacheBytes } },
                factory =
                    ReaderLoaderFactory { spec ->
                        createReaderImageLoader(SingletonImageLoader.get(context), context.cacheDir, spec)
                    },
            )
        }
        single<PageWarmer> { CoilPageWarmer(get(), androidContext()) }
        single { BatteryReader(AndroidBatterySource(androidContext())) }
    }
