package moe.boundless.ui.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import moe.boundless.ui.mint.MintLanguages
import moe.boundless.ui.mint.holdProcessLanguage

/**
 * Draws [content] in the language [code] (a tag of [MintLanguages]), the device's when null. A change rereads every string at once and
 * keeps the screen's state: string lookups remember their environment by the density they read, so a new density object (same
 * values) makes each one look again against the new process locale.
 */
@Composable
public fun ProvideAppLanguage(
    code: String?,
    content: @Composable () -> Unit,
) {
    val known = code?.takeIf { tag -> MintLanguages.any { it.first == tag } }
    val token = holdProcessLanguage(known)
    val base = LocalDensity.current
    val density = remember(known, token, base) { LanguageDensity(base) }
    CompositionLocalProvider(LocalDensity provides density, content = content)
}

// Not a data class on purpose: each language gets an unequal object with the same values.
private class LanguageDensity(
    base: Density,
) : Density by base
