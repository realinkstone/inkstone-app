package moe.boundless.kmp.series.accent

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import moe.boundless.core.images.ImageCacheKey
import moe.boundless.core.images.ImageRef
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.kmp.ui.theme.LocalPanelTheme
import moe.boundless.kmp.ui.theme.PanelTheme
import moe.boundless.kmp.ui.theme.panel

/**
 * The accent of a title's own cover (Dynamic Cover Accent), or null while there is none: the setting is off ([seeds] is null),
 * the cover is hidden or missing, or its seed is not ready. Until it exists the page draws with the app's accent, then it eases
 * over in [CoverAccentSteps.SWITCH_MILLIS] ms, or at once when effects are reduced. Call it outside [CoverAccentTheme], because
 * it reads the app's accent as the start of the switch.
 */
@Composable
internal fun rememberCoverAccent(
    cover: ImageRef?,
    seeds: CoverSeedSource?,
): AccentPalette? {
    val theme = MaterialTheme.panel
    val kept = remember(cover, seeds) { if (cover == null || seeds == null) null else seeds.cachedSeed(cover) }
    val seed by produceState<Int?>(initialValue = kept, cover, seeds) {
        value = kept
        value = if (cover == null || seeds == null) null else seeds.seedOf(cover)
    }
    // A cover already known starts at its own accent: only a first meeting is eased in.
    val progress = remember { Animatable(if (kept != null) 1f else 0f) }
    val reduced = theme.effectsReduced
    LaunchedEffect(seed, reduced) {
        when {
            seed == null -> progress.snapTo(0f)
            reduced -> progress.snapTo(1f)
            else -> progress.animateTo(1f, tween(CoverAccentSteps.SWITCH_MILLIS, easing = LinearEasing))
        }
    }
    // Read through a derived state, so only a change of step recomposes the page and not every frame of the animation.
    val step by remember { derivedStateOf { CoverAccentSteps.quantize(progress.value) } }
    val globalTint = theme.look.accent.tint
    val current = seed
    return remember(current, step, globalTint, cover) {
        if (current == null || cover == null) {
            null
        } else {
            CoverAccentSteps.paletteAt(globalTint, current, step, CoverAccentSteps.idOf(ImageCacheKey.of(cover)))
        }
    }
}

/**
 * Draws [content] with [accent] as the page's accent: the panel theme and the Material colors are made again from the look with
 * that accent, so every kit control and native control below tints with it. The rest of the app keeps the chosen accent. With a
 * null [accent] it provides the same theme it found, so the content never changes place in the composition.
 */
@Composable
internal fun CoverAccentTheme(
    accent: AccentPalette?,
    content: @Composable () -> Unit,
) {
    val base = MaterialTheme.panel
    val theme = remember(base, accent) { if (accent == null) base else PanelTheme(CoverAccents.lookWith(base.look, accent)) }
    CompositionLocalProvider(LocalPanelTheme provides theme) {
        MaterialTheme(
            colorScheme = theme.colorScheme,
            shapes = theme.shapes.material,
            typography = theme.typography.material,
            content = content,
        )
    }
}
