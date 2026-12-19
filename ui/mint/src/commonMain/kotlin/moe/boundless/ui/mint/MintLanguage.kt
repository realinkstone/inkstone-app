package moe.boundless.ui.mint

import androidx.compose.runtime.Composable

/** The languages the app's own words come in, by BCP 47 tag, each named in its own words. */
public val MintLanguages: List<Pair<String, String>> =
    listOf(
        "en" to "English",
        "es" to "Español",
        "fr" to "Français",
        "pt-BR" to "Português (Brasil)",
        "id" to "Bahasa Indonesia",
        "tr" to "Türkçe",
        "ru" to "Русский",
    )

/**
 * Makes [code] (a tag of [MintLanguages]) the language of the process, or the device's when null, and keeps it so. Returns a token that
 * changes when the platform may have put its own back (an Android configuration change), so string lookups read again.
 */
@Composable
public expect fun holdProcessLanguage(code: String?): Any
