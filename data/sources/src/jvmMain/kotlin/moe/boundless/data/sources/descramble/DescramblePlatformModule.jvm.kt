package moe.boundless.data.sources.descramble

import org.koin.core.module.Module
import org.koin.dsl.module

/** The JVM target exists for tests and tools, so it decodes and encodes with the JDK's ImageIO. */
internal actual val descramblePlatformModule: Module =
    module {
        single<RasterCodec> { JvmRasterCodec() }
    }
