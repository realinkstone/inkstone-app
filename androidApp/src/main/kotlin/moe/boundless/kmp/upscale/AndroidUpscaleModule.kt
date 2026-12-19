package moe.boundless.kmp.upscale

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import moe.boundless.data.upscale.TileEngineFactory
import moe.boundless.data.upscale.UpscaleCache
import moe.boundless.data.upscale.UpscaleImages
import moe.boundless.data.upscale.UpscalePaths
import moe.boundless.data.upscale.UpscaleService
import moe.boundless.feature.reader.platform.ReaderDevice
import okio.FileSystem
import okio.Path.Companion.toPath
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * The Android half of AI upscaling: LiteRT runs the model from the app's assets, the original of a picture comes from the app's image
 * disk cache, results are kept under the cache folder (the system may purge them; each can be made again) and the benchmark under the
 * files folder. Listed after the modules that bring the data module whose quiet defaults these replace.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal val androidUpscaleModule: Module =
    module {
        single {
            UpscalePaths(
                cache = androidContext().cacheDir.path.toPath() / "upscale",
                state =
                    androidContext().filesDir.path.toPath() / "upscale",
            )
        }
        single<TileEngineFactory> { LiteRtTileEngines(androidContext()) }
        single<UpscaleImages> { AndroidUpscaleImages(files = get(), textureLimit = { get<ReaderDevice>().maxTextureSide }) }
        single {
            val cache = UpscaleCache(FileSystem.SYSTEM, get<UpscalePaths>().cache, { System.currentTimeMillis() })
            val serial = Dispatchers.Default.limitedParallelism(1)
            UpscaleService(
                cache = cache,
                images = get(),
                engines = get(),
                store = get(),
                scope = CoroutineScope(SupervisorJob() + serial),
                workDispatcher = Dispatchers.Default.limitedParallelism(1),
                log = { Log.w("Upscale", it) },
            )
        }
    }
