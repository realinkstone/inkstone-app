package moe.boundless.feature.sources.catalog.support

import moe.boundless.feature.sources.catalog.LanguageOrder

internal const val MULTI_KEY = "multi"
internal const val ENGLISH_KEY = "en"

private val MULTI_CODES = setOf("multi", "all", "mul", "xx", "other")

private val NAMES =
    mapOf(
        "en" to "English",
        "es" to "Spanish",
        "tr" to "Turkish",
        "pt" to "Portuguese",
        "fr" to "French",
        "vi" to "Vietnamese",
        "th" to "Thai",
        "id" to "Indonesian",
        "it" to "Italian",
        "zh" to "Chinese",
        "ru" to "Russian",
        "ar" to "Arabic",
        "ja" to "Japanese",
        "de" to "German",
        "ko" to "Korean",
        "pl" to "Polish",
        "nl" to "Dutch",
        "hi" to "Hindi",
        "uk" to "Ukrainian",
        "fa" to "Persian",
        "he" to "Hebrew",
        "bn" to "Bengali",
        "ms" to "Malay",
        "cs" to "Czech",
        "ro" to "Romanian",
        "hu" to "Hungarian",
        "el" to "Greek",
        "sv" to "Swedish",
        "fil" to "Filipino",
        "tl" to "Filipino",
    )

/** The group a listing's language belongs to: a lowercase primary code, [MULTI_KEY] for none or several. */
internal fun languageKey(language: String?): String {
    val code = language?.trim()?.lowercase().orEmpty()
    if (code.isEmpty() || code in MULTI_CODES) return MULTI_KEY
    return code.substringBefore('-').substringBefore('_')
}

internal fun languageTitle(key: String): String =
    when (key) {
        MULTI_KEY -> "Multi"
        else -> NAMES[key] ?: key.uppercase()
    }

/** The keys in the order [order] lists them: English, Multi, then the rest. [counts] maps each key to how many listings it holds. */
internal fun orderedLanguageKeys(
    counts: Map<String, Int>,
    order: LanguageOrder,
): List<String> {
    val rest = counts.keys.filter { it != ENGLISH_KEY && it != MULTI_KEY }
    val sortedRest =
        when (order) {
            LanguageOrder.ByCount -> rest.sortedWith(compareByDescending<String> { counts.getValue(it) }.thenBy { languageTitle(it) })
            else -> rest.sortedBy { languageTitle(it) }
        }
    return listOf(ENGLISH_KEY, MULTI_KEY).filter { it in counts } + sortedRest
}
