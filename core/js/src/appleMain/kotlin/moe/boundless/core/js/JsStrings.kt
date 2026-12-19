@file:OptIn(ExperimentalForeignApi::class)

package moe.boundless.core.js

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UShortVar
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.convert
import kotlinx.cinterop.get
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.set
import platform.JavaScriptCore.JSStringCreateWithCharacters
import platform.JavaScriptCore.JSStringCreateWithUTF8CString
import platform.JavaScriptCore.JSStringGetCharactersPtr
import platform.JavaScriptCore.JSStringGetLength
import platform.JavaScriptCore.JSStringRef
import platform.JavaScriptCore.JSStringRelease

/**
 * A new JavaScriptCore string holding exactly the UTF-16 code units of [text], or null when memory ran out. The caller
 * owns it and hands it back with [releaseJsString]; JavaScriptCore never frees a string it did not keep itself, and a
 * script of 190 KB left behind on every call is how a runtime fills a phone.
 *
 * The units are copied into native memory one by one instead of going through a UTF-8 C string. That keeps a NUL and a
 * lone surrogate as they are, and leaves no copy of the script on the Kotlin heap for the garbage collector to find later.
 */
internal fun newJsString(text: String): JSStringRef? {
    if (text.isEmpty()) return JSStringCreateWithUTF8CString("")
    return memScoped {
        val units = allocArray<UShortVar>(text.length)
        for (index in text.indices) units[index] = text[index].code.toUShort()
        JSStringCreateWithCharacters(units, text.length.convert())
    }
}

/** Gives back a string made by [newJsString] or copied out of a value. Null is allowed. */
internal fun releaseJsString(string: JSStringRef?) {
    if (string != null) JSStringRelease(string)
}

/** The text of [string], every code unit kept. Does not release it. */
internal fun readJsString(string: JSStringRef): String {
    val length = JSStringGetLength(string).toInt()
    if (length == 0) return ""
    val units = JSStringGetCharactersPtr(string) ?: return ""
    return CharArray(length) { index -> units[index].toInt().toChar() }.concatToString()
}
