@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package moe.boundless.core.security

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.COpaquePointer
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.memcpy

/**
 * Owns every Core Foundation object made through it, so a Keychain query is released as one when the call that built it
 * ends. A dictionary holds its own reference to what it contains, and this scope releases its own on top of that.
 */
internal class CoreFoundationScope {
    private val owned = mutableListOf<COpaquePointer>()

    /** A string with the text of [value]. */
    fun text(value: String): CFStringRef? = track(CFStringCreateWithCString(null, value, kCFStringEncodingUTF8))

    /** A data object holding [value]. */
    fun data(value: ByteArray): CFTypeRef? = track(CFBridgingRetain(value.toNSData()))

    /** A dictionary of [entries], which are pairs of key and value. */
    fun dictionary(vararg entries: Pair<CFTypeRef?, CFTypeRef?>): CFDictionaryRef? {
        val created =
            track(
                CFDictionaryCreateMutable(
                    null,
                    entries.size.toLong(),
                    kCFTypeDictionaryKeyCallBacks.ptr,
                    kCFTypeDictionaryValueCallBacks.ptr,
                ),
            )
        for ((key, value) in entries) CFDictionaryAddValue(created, key, value)
        return created
    }

    /** Gives back everything made through this scope. */
    fun release() {
        owned.forEach { CFRelease(it) }
        owned.clear()
    }

    private fun <T : CPointer<*>> track(created: T?): T? {
        if (created != null) owned.add(created)
        return created
    }
}

/** Runs [block] with a scope that releases what it made, even when the block throws. */
internal inline fun <T> withCoreFoundation(block: CoreFoundationScope.() -> T): T {
    val scope = CoreFoundationScope()
    try {
        return scope.block()
    } finally {
        scope.release()
    }
}

internal fun ByteArray.toNSData(): NSData {
    if (isEmpty()) return NSData()
    return usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }
}

internal fun NSData.toByteArray(): ByteArray {
    val count = length.toInt()
    val out = ByteArray(count)
    if (count > 0) out.usePinned { memcpy(it.addressOf(0), bytes, length) }
    return out
}
