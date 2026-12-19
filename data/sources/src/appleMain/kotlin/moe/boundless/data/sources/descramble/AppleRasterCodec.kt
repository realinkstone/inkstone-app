@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package moe.boundless.data.sources.descramble

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataCreateMutable
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.kCFNumberFloat64Type
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateWithName
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetHeight
import platform.CoreGraphics.CGImageGetWidth
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGImageRelease
import platform.CoreGraphics.CGRectMake
import platform.CoreGraphics.kCGBitmapByteOrder32Little
import platform.CoreGraphics.kCGColorSpaceSRGB
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.CGImageDestinationRef
import platform.ImageIO.CGImageSourceCreateImageAtIndex
import platform.ImageIO.CGImageSourceCreateWithData
import platform.ImageIO.kCGImageDestinationLossyCompressionQuality
import platform.posix.memcpy

private const val BYTES_PER_PIXEL = 4
private const val PERCENT = 100.0
private const val JPEG_TYPE = "public.jpeg"
private const val OPAQUE = -0x1000000

// Four bytes per pixel, the first of them unused, in little endian order: in memory that is blue, green, red, then the
// spare byte, which reads back as the Int 0xXXRRGGBB the Raster holds. The spare byte is set to opaque after drawing.
private val BITMAP_INFO: UInt = CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst.value or kCGBitmapByteOrder32Little

/**
 * ImageIO decoding and JPEG encoding through CoreGraphics bitmap contexts, in sRGB, so a wide gamut or grey picture is
 * colour managed on its way in. Every Core Foundation and CoreGraphics object made here is released before the call
 * returns. A transparent area draws black, because the JPEG it ends up in has no alpha.
 */
internal class AppleRasterCodec : RasterCodec {
    override fun decode(bytes: ByteArray): Raster? {
        if (bytes.isEmpty()) return null
        val data = bytes.usePinned { CFDataCreate(null, it.addressOf(0).reinterpret<UByteVar>(), bytes.size.toLong()) } ?: return null
        try {
            val source = CGImageSourceCreateWithData(data, null) ?: return null
            try {
                val image = CGImageSourceCreateImageAtIndex(source, 0uL, null) ?: return null
                try {
                    return draw(image)
                } finally {
                    CGImageRelease(image)
                }
            } finally {
                CFRelease(source)
            }
        } finally {
            CFRelease(data)
        }
    }

    override fun encodeJpeg(
        raster: Raster,
        quality: Int,
    ): ByteArray? {
        if (raster.pixels.isEmpty() || raster.pixels.size != raster.width * raster.height) return null
        val space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB) ?: return null
        try {
            // The context reads the pixels where they are, so everything that uses it ends before they are unpinned.
            return raster.pixels.usePinned { pinned ->
                val context =
                    CGBitmapContextCreate(
                        pinned.addressOf(0),
                        raster.width.toULong(),
                        raster.height.toULong(),
                        8uL,
                        (raster.width * BYTES_PER_PIXEL).toULong(),
                        space,
                        BITMAP_INFO,
                    ) ?: return@usePinned null
                try {
                    val image = CGBitmapContextCreateImage(context) ?: return@usePinned null
                    try {
                        compress(image, quality)
                    } finally {
                        CGImageRelease(image)
                    }
                } finally {
                    CGContextRelease(context)
                }
            }
        } finally {
            CGColorSpaceRelease(space)
        }
    }
}

private fun draw(image: CGImageRef): Raster? {
    val width = CGImageGetWidth(image).toInt()
    val height = CGImageGetHeight(image).toInt()
    if (!fitsRaster(width, height)) return null
    val pixels = IntArray(width * height)
    val space = CGColorSpaceCreateWithName(kCGColorSpaceSRGB) ?: return null
    try {
        val drawn =
            pixels.usePinned { pinned ->
                val context =
                    CGBitmapContextCreate(
                        pinned.addressOf(0),
                        width.toULong(),
                        height.toULong(),
                        8uL,
                        (width * BYTES_PER_PIXEL).toULong(),
                        space,
                        BITMAP_INFO,
                    ) ?: return@usePinned false
                CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image)
                CGContextRelease(context)
                true
            }
        if (!drawn) return null
    } finally {
        CGColorSpaceRelease(space)
    }
    for (index in pixels.indices) pixels[index] = pixels[index] or OPAQUE
    return Raster(width, height, pixels)
}

private fun compress(
    image: CGImageRef,
    quality: Int,
): ByteArray? {
    val output = CFDataCreateMutable(null, 0) ?: return null
    try {
        val type = CFStringCreateWithCString(null, JPEG_TYPE, kCFStringEncodingUTF8) ?: return null
        try {
            val destination = CGImageDestinationCreateWithData(output, type, 1uL, null) ?: return null
            try {
                addWithQuality(destination, image, quality)
                if (!CGImageDestinationFinalize(destination)) return null
            } finally {
                CFRelease(destination)
            }
        } finally {
            CFRelease(type)
        }
        return bytesOf(output)
    } finally {
        CFRelease(output)
    }
}

private fun addWithQuality(
    destination: CGImageDestinationRef,
    image: CGImageRef,
    quality: Int,
) {
    memScoped {
        val fraction = alloc<DoubleVar>()
        fraction.value = quality / PERCENT
        val number = CFNumberCreate(null, kCFNumberFloat64Type, fraction.ptr)
        val options = CFDictionaryCreateMutable(null, 1, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
        try {
            CFDictionaryAddValue(options, kCGImageDestinationLossyCompressionQuality, number)
            CGImageDestinationAddImage(destination, image, options)
        } finally {
            release(options)
            release(number)
        }
    }
}

/** `CFRelease` crashes on null, and every creating call here can return it. */
private fun release(reference: COpaquePointer?) {
    if (reference != null) CFRelease(reference)
}

private fun bytesOf(data: CFDataRef): ByteArray {
    val length = CFDataGetLength(data).toInt()
    val result = ByteArray(length)
    if (length > 0) {
        val source = CFDataGetBytePtr(data)
        result.usePinned { memcpy(it.addressOf(0), source, length.toULong()) }
    }
    return result
}
