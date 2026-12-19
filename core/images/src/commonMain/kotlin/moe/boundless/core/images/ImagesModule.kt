package moe.boundless.core.images

import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Binds the callback bridge. The `ImageRequestResolver` and the `ImageDescrambleGateway` it wraps are bound by
 * `sourcesDataModule`, because only the source layer knows a picture's headers and its descrambler.
 */
public val imagesModule: Module =
    module {
        single { ImageRequestBridge(get(), get(), get()) }
    }
