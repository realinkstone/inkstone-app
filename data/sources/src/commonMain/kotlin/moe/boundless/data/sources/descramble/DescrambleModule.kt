package moe.boundless.data.sources.descramble

import org.koin.core.module.Module
import org.koin.dsl.module

/** Wiring for the image descrambler: the platform codec and the shared tile logic over it. */
internal val descrambleModule: Module =
    module {
        includes(descramblePlatformModule)
        single<ImageDescrambler> { DefaultImageDescrambler(get(), get()) }
    }
