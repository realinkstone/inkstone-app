package moe.boundless.ui.mint

import androidx.compose.ui.text.intl.Locale

/** Capitals for the small caps labels, with the Turkish and Azeri dotted capital I that plain `uppercase()` gets wrong. */
public fun String.mintCaps(): String {
    val dotted = Locale.current.language.let { it == "tr" || it == "az" }
    return (if (dotted) replace('i', 'İ') else this).uppercase()
}
