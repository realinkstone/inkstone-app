package app.inkstone.ios.platform

import kotlinx.cinterop.DoubleVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreateMutable
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFNumberCreate
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFURLCreateWithFileSystemPath
import platform.CoreFoundation.CFURLRef
import platform.CoreFoundation.kCFNumberDoubleType
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.CoreFoundation.kCFURLPOSIXPathStyle
import platform.CoreGraphics.CGBitmapContextCreate
import platform.CoreGraphics.CGBitmapContextCreateImage
import platform.CoreGraphics.CGColorSpaceCreateDeviceRGB
import platform.CoreGraphics.CGColorSpaceRelease
import platform.CoreGraphics.CGContextDrawImage
import platform.CoreGraphics.CGContextFillRect
import platform.CoreGraphics.CGContextRef
import platform.CoreGraphics.CGContextRelease
import platform.CoreGraphics.CGContextSetRGBFillColor
import platform.CoreGraphics.CGImageAlphaInfo
import platform.CoreGraphics.CGImageGetAlphaInfo
import platform.CoreGraphics.CGImageRef
import platform.CoreGraphics.CGRectMake
import platform.ImageIO.CGImageDestinationAddImage
import platform.ImageIO.CGImageDestinationCreateWithData
import platform.ImageIO.CGImageDestinationCreateWithURL
import platform.ImageIO.CGImageDestinationFinalize
import platform.ImageIO.kCGImageDestinationLossyCompressionQuality

/** The CoreGraphics and ImageIO steps the EPUB transcoder and the PDF pages share. Every object made here is released here. */
@OptIn(ExperimentalForeignApi::class)
internal object IosPictures {
    const val JPEG = "public.jpeg"
    const val PNG = "public.png"

    /** Whether [image] carries an alpha channel, as Android's `hasAlpha` says of a decoded bitmap. */
    fun hasAlpha(image: CGImageRef): Boolean =
        when (CGImageGetAlphaInfo(image)) {
            CGImageAlphaInfo.kCGImageAlphaNone,
            CGImageAlphaInfo.kCGImageAlphaNoneSkipFirst,
            CGImageAlphaInfo.kCGImageAlphaNoneSkipLast,
            -> false

            else -> true
        }

    /** A file URL for [path]. The caller releases it. */
    fun fileUrl(path: String): CFURLRef? {
        val text = cfString(path) ?: return null
        val url = CFURLCreateWithFileSystemPath(null, text, kCFURLPOSIXPathStyle, false)
        CFRelease(text)
        return url
    }

    fun cfString(text: String): CFStringRef? = CFStringCreateWithCString(null, text, kCFStringEncodingUTF8)

    /** A plain RGB context of [width] by [height] pixels painted white, with no alpha channel. The caller releases it. */
    fun whiteContext(
        width: Int,
        height: Int,
    ): CGContextRef? {
        val space = CGColorSpaceCreateDeviceRGB()
        val context =
            CGBitmapContextCreate(
                null,
                width.toULong(),
                height.toULong(),
                BITS_PER_COMPONENT,
                0uL,
                space,
                CGImageAlphaInfo.kCGImageAlphaNoneSkipLast.value,
            )
        CGColorSpaceRelease(space)
        if (context != null) {
            CGContextSetRGBFillColor(context, 1.0, 1.0, 1.0, 1.0)
            CGContextFillRect(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()))
        }
        return context
    }

    /** [image] laid on white, so the result has no alpha channel. The caller releases it. */
    fun onWhite(
        image: CGImageRef,
        width: Int,
        height: Int,
    ): CGImageRef? {
        val context = whiteContext(width, height) ?: return null
        CGContextDrawImage(context, CGRectMake(0.0, 0.0, width.toDouble(), height.toDouble()), image)
        val flat = CGBitmapContextCreateImage(context)
        CGContextRelease(context)
        return flat
    }

    /** Writes [image] to the file at [path] as [type] ([JPEG] at [quality], or [PNG]). False when nothing was written. */
    fun write(
        image: CGImageRef,
        path: String,
        type: String,
        quality: Double = 1.0,
    ): Boolean {
        val url = fileUrl(path) ?: return false
        val kind = cfString(type)
        val destination = CGImageDestinationCreateWithURL(url, kind, 1uL, null)
        CFRelease(url)
        kind?.let { CFRelease(it) }
        if (destination == null) return false
        return try {
            withQuality(if (type == JPEG) quality else null) { options -> CGImageDestinationAddImage(destination, image, options) }
            CGImageDestinationFinalize(destination)
        } finally {
            CFRelease(destination)
        }
    }

    /** [image] as JPEG bytes at [quality], or null. */
    fun jpegBytes(
        image: CGImageRef,
        quality: Double,
    ): ByteArray? {
        val data = CFDataCreateMutable(null, 0) ?: return null
        val kind = cfString(JPEG)
        val destination = CGImageDestinationCreateWithData(data, kind, 1uL, null)
        kind?.let { CFRelease(it) }
        try {
            if (destination == null) return null
            withQuality(quality) { options -> CGImageDestinationAddImage(destination, image, options) }
            val done = CGImageDestinationFinalize(destination)
            CFRelease(destination)
            if (!done) return null
            val length = CFDataGetLength(data).toInt()
            val bytes = CFDataGetBytePtr(data) ?: return null
            return bytes.readBytes(length)
        } finally {
            CFRelease(data)
        }
    }

    // The JPEG quality as the one destination option, or no options for a PNG.
    private inline fun withQuality(
        quality: Double?,
        block: (CFDictionaryRef?) -> Unit,
    ) {
        if (quality == null) {
            block(null)
            return
        }
        memScoped {
            val value = alloc<DoubleVar>()
            value.value = quality
            val number = CFNumberCreate(null, kCFNumberDoubleType, value.ptr)
            val options = CFDictionaryCreateMutable(null, 1, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr)
            CFDictionarySetValue(options, kCGImageDestinationLossyCompressionQuality, number)
            try {
                block(options)
            } finally {
                options?.let { CFRelease(it) }
                number?.let { CFRelease(it) }
            }
        }
    }

    private const val BITS_PER_COMPONENT = 8uL
}
