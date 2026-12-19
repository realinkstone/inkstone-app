package moe.boundless.data.sources.descramble

import org.koin.core.module.Module
import org.koin.dsl.module

/** Apple decodes with ImageIO and CoreGraphics and encodes JPEG with ImageIO, not UIKit, so iOS and macOS share it. */
internal actual val descramblePlatformModule: Module =
    module {
        single<RasterCodec> { AppleRasterCodec() }
    }
