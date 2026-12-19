package moe.boundless.data.sources.descramble

import org.koin.core.module.Module

/** Binds the platform's [RasterCodec]: BitmapFactory on Android, ImageIO and CoreGraphics on Apple, ImageIO on the JVM. */
internal expect val descramblePlatformModule: Module
