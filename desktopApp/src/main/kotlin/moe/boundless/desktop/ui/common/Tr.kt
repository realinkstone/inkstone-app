package moe.boundless.desktop.ui.common

import java.util.Locale

/**
 * The text of a desktop screen in the language of the app. [t] takes the English words and gives back their translation, or the
 * English when the language is English or a phrase has none yet. The language is read at each call, so a change of it shows at once.
 */
internal object Tr {
    fun t(english: String): String = tableFor(Locale.getDefault().language)?.get(english) ?: english

    /** [pattern] with each `{0}`, `{1}` in it replaced by the matching argument, after the pattern is translated. */
    fun f(
        pattern: String,
        vararg args: Any,
    ): String {
        var text = t(pattern)
        args.forEachIndexed { index, value -> text = text.replace("{$index}", value.toString()) }
        return text
    }

    private fun tableFor(language: String): Map<String, String>? =
        when (language) {
            "es" -> DesktopTranslations.ES
            "fr" -> DesktopTranslations.FR
            "id", "in" -> DesktopTranslations.ID
            "pt" -> DesktopTranslations.PT
            "ru" -> DesktopTranslations.RU
            "tr" -> DesktopTranslations.TR
            else -> null
        }
}
