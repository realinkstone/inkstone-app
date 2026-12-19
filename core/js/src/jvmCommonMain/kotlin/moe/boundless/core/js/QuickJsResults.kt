package moe.boundless.core.js

import com.dokar.quickjs.QuickJsException

private const val OBJECT_TEXT = "[object Object]"
private const val MAX_ARRAY_DEPTH = 32
private const val DEFAULT_FAILURE_TEXT = "The script failed."

// quickjs-kt prints an object it cannot describe as its class and identity hash, which would reach the reader.
private val libraryObjectName = Regex("""com\.dokar\.quickjs\.[A-Za-z0-9_.$]+@[0-9a-f]+""")

/**
 * The text of a completion value the library handed back, as JavaScript would print it for the cases a script can
 * rely on: strings as they are, numbers and booleans in their JavaScript form, `undefined` and `null` as null. An array
 * joins its items with commas, an error reads `Name: message`, anything else is `[object Object]`. None of these ever
 * shows a Kotlin class name or an identity hash, which the library's own `toString` would.
 */
internal fun quickJsText(value: Any?): String? =
    when (value) {
        null -> null
        is String -> value
        is Boolean, is Int, is Long -> value.toString()
        is Double -> jsNumberText(value)
        is Throwable -> value.message?.lineSequence()?.firstOrNull() ?: OBJECT_TEXT
        is List<*> -> joinedItems(value, depth = 1)
        else -> OBJECT_TEXT
    }

private fun joinedItems(
    items: List<*>,
    depth: Int,
): String =
    items.joinToString(",") { item ->
        when {
            item == null -> ""
            item is List<*> -> if (depth >= MAX_ARRAY_DEPTH) "" else joinedItems(item, depth + 1)
            else -> quickJsText(item).orEmpty()
        }
    }

/** The message of a script error with any library object name replaced, and a fallback for an empty one. */
internal fun quickJsFailureText(failure: QuickJsException): String {
    val text = failure.message?.replace(libraryObjectName, OBJECT_TEXT)
    return if (text.isNullOrBlank()) DEFAULT_FAILURE_TEXT else text
}
