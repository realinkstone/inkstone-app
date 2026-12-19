package moe.boundless.data.sources.descramble

import org.koin.core.module.Module
import org.koin.dsl.module

/** Android decodes and encodes with the framework's BitmapFactory and Bitmap. */
internal actual val descramblePlatformModule: Module =
    module {
        single<RasterCodec> { AndroidRasterCodec() }
    }
