package moe.boundless.data.upscale

import okio.FileSystem
import okio.Path
import org.koin.core.module.Module
import org.koin.dsl.module

/** The folders the upscaler keeps things in: [cache] for the pictures, which the system may purge, and [state] for the benchmark. */
public class UpscalePaths(
    public val cache: Path,
    public val state: Path,
)

/**
 * Binds the cache and the state. A platform with a model binds the [TileEngineFactory], the [UpscaleImages], the paths and the service
 * after this module; the defaults make no engine, so a build without one answers every request with nothing.
 */
public val upscaleDataModule: Module =
    module {
        single {
            UpscalePaths(
                FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-upscale",
                FileSystem.SYSTEM_TEMPORARY_DIRECTORY / "boundless-upscale-state",
            )
        }
        single<TileEngineFactory> { NoTileEngines }
        single<UpscaleStateStore> { FileUpscaleStateStore(FileSystem.SYSTEM, get<UpscalePaths>().state / "upscale.json") }
        single {
            UpscaleCache(FileSystem.SYSTEM, get<UpscalePaths>().cache, {
                kotlin.time.Clock.System
                    .now()
                    .toEpochMilliseconds()
            })
        }
    }
