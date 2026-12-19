package moe.boundless.kmp.settings.appearance

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import moe.boundless.core.model.design.AccentPalette
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.BrowseLayout
import moe.boundless.core.model.design.BrowseStart
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.ProgressStyle
import moe.boundless.core.model.design.ProgressWeight
import moe.boundless.core.model.design.UiFont
import moe.boundless.feature.settings.appearance.AppearanceUiState
import moe.boundless.kmp.R

/** One swatch of the accent grid: the stored id it sets, the name under it and the color it shows. */
@Immutable
internal data class AccentOption(
    val id: String,
    val label: String,
    val color: Color,
    /** The accent's brand gradient, which the swatch paints in Liquid Glass. */
    val brand: List<Color> = emptyList(),
)

/** The segments of the Display control, in order. */
internal val DisplayModes: List<AppearanceMode> =
    listOf(AppearanceMode.System, AppearanceMode.Light, AppearanceMode.Dark, AppearanceMode.Amoled)

/** The segments of the UI Theme control, in order. */
internal val UiThemes: List<ChromeFinish> = listOf(ChromeFinish.Flat, ChromeFinish.Glass)

/** The segments of the Interface Font control, in order. */
internal val InterfaceFonts: List<UiFont> = listOf(UiFont.Bricolage, UiFont.System)

/**
 * The swatches of the grid: the nine accents in the order of the picker, then Wallpaper only when the page is told the system
 * has a color to take. [wallpaperLabel] is the word under that swatch.
 */
internal fun accentOptions(
    state: AppearanceUiState,
    wallpaperLabel: String,
): List<AccentOption> =
    buildList {
        for (palette in AccentPalettes.all) {
            add(
                AccentOption(palette.id, palette.displayName, Color(palette.tint), palette.brand.map(::Color)),
            )
        }
        if (state.wallpaperOffered) {
            val wallpaper = wallpaperPalette(state)
            add(AccentOption(AccentPalettes.WALLPAPER_ID, wallpaperLabel, Color(wallpaper.tint), wallpaper.brand.map(::Color)))
        }
    }

/**
 * The id of the swatch that carries the check. It is the stored accent with the old Nova name renamed. An id this build does not
 * know, and Wallpaper while no system color is offered, resolve to Default in the look, so Default is the one checked.
 */
internal fun chosenAccentId(state: AppearanceUiState): String {
    val stored = AccentPalettes.canonicalId(state.settings.accentId)
    return when {
        stored == AccentPalettes.WALLPAPER_ID && state.wallpaperOffered -> AccentPalettes.WALLPAPER_ID
        stored != null && AccentPalettes.byId(stored) != null -> stored
        else -> AccentPalettes.DEFAULT_ID
    }
}

/**
 * The palette of the Wallpaper swatch: the system color cached in the settings, else the one the look draws while Wallpaper is the
 * accent, else the gray placeholder of the palette.
 */
internal fun wallpaperPalette(state: AppearanceUiState): AccentPalette {
    val seed = state.settings.systemAccentSeed
    return when {
        seed != null -> AccentPalettes.systemAccent(seed)
        chosenAccentId(state) == AccentPalettes.WALLPAPER_ID -> state.look.accent
        else -> AccentPalettes.materialYou
    }
}

/** The color of the Wallpaper swatch, the tint of [wallpaperPalette]. */
internal fun wallpaperColor(state: AppearanceUiState): Color = Color(wallpaperPalette(state).tint)

/** The word on the segment of this display mode. */
@StringRes
internal fun AppearanceMode.labelRes(): Int =
    when (this) {
        AppearanceMode.System -> R.string.appearance_display_system
        AppearanceMode.Light -> R.string.appearance_display_light
        AppearanceMode.Dark -> R.string.appearance_display_dark
        AppearanceMode.Amoled -> R.string.appearance_display_amoled
    }

/** The word on the segment of this finish: Normal or Liquid Glass. */
@StringRes
internal fun ChromeFinish.labelRes(): Int =
    when (this) {
        ChromeFinish.Flat -> R.string.appearance_theme_normal
        ChromeFinish.Glass -> R.string.appearance_theme_glass
    }

/** The word on the segment of this font. */
@StringRes
internal fun UiFont.labelRes(): Int =
    when (this) {
        UiFont.Bricolage -> R.string.appearance_font_default
        UiFont.System -> R.string.appearance_font_system
    }

/** The Browse Layout segments, List first as the Flutter screen has them. */
internal val BrowseLayouts: List<BrowseLayout> = listOf(BrowseLayout.Sectioned, BrowseLayout.TopBar)

/** The word on the segment of this layout: List or Top Bar. */
@StringRes
internal fun BrowseLayout.labelRes(): Int =
    when (this) {
        BrowseLayout.Sectioned -> R.string.appearance_browse_layout_list
        BrowseLayout.TopBar -> R.string.appearance_browse_layout_top_bar
    }

/** The Open Browse On segments. */
internal val BrowseStarts: List<BrowseStart> = BrowseStart.entries

/** The word on the segment of this start. */
@StringRes
internal fun BrowseStart.labelRes(): Int =
    when (this) {
        BrowseStart.Automatic -> R.string.appearance_browse_start_automatic
        BrowseStart.AllSources -> R.string.appearance_browse_start_all
        BrowseStart.Sources -> R.string.appearance_browse_start_sources
    }

/** The Loading Indicator Weight segments, thin to thick. */
internal val ProgressWeights: List<ProgressWeight> = ProgressWeight.entries

/** The word on the segment of this weight. */
@StringRes
internal fun ProgressWeight.labelRes(): Int =
    when (this) {
        ProgressWeight.Thin -> R.string.appearance_progress_weight_thin
        ProgressWeight.Regular -> R.string.appearance_progress_weight_regular
        ProgressWeight.Thick -> R.string.appearance_progress_weight_thick
    }

/** The line under the weight control that says what the chosen weight draws. */
@StringRes
internal fun ProgressWeight.hintRes(): Int =
    when (this) {
        ProgressWeight.Thin -> R.string.appearance_progress_weight_thin_hint
        ProgressWeight.Regular -> R.string.appearance_progress_weight_regular_hint
        ProgressWeight.Thick -> R.string.appearance_progress_weight_thick_hint
    }

/** The Loading Indicator Style segments. */
internal val ProgressStyles: List<ProgressStyle> = ProgressStyle.entries

/** The word on the segment of this style. */
@StringRes
internal fun ProgressStyle.labelRes(): Int =
    when (this) {
        ProgressStyle.Standard -> R.string.appearance_progress_style_standard
        ProgressStyle.Wavy -> R.string.appearance_progress_style_wavy
    }

/** The line under the style control that says what the chosen style draws. */
@StringRes
internal fun ProgressStyle.hintRes(): Int =
    when (this) {
        ProgressStyle.Standard -> R.string.appearance_progress_style_standard_hint
        ProgressStyle.Wavy -> R.string.appearance_progress_style_wavy_hint
    }

/** The line under the Cover Fly Animation label: held off while Reduce Visual Effects is on, else what the switch does. */
@StringRes
internal fun coverFlySummaryRes(
    enabled: Boolean,
    heldOff: Boolean,
): Int =
    when {
        heldOff -> R.string.appearance_cover_fly_held
        enabled -> R.string.appearance_cover_fly_on
        else -> R.string.appearance_cover_fly_off
    }

/** The line under the Browse Layout control that says what the layout does. */
@StringRes
internal fun BrowseLayout.noteRes(): Int =
    when (this) {
        BrowseLayout.Sectioned -> R.string.appearance_browse_layout_list_note
        BrowseLayout.TopBar -> R.string.appearance_browse_layout_top_bar_note
    }

/** The line under the font control that says which face is in use. */
@StringRes
internal fun UiFont.hintRes(): Int =
    when (this) {
        UiFont.Bricolage -> R.string.appearance_font_default_hint
        UiFont.System -> R.string.appearance_font_system_hint
    }

/**
 * The one line under the UI Theme control. Normal says what it costs, Liquid Glass says what it costs too, and says so when the
 * choice cannot show: the device cannot draw it, or something holds it off for now. There is no confirm dialog.
 */
@StringRes
internal fun themeNoteRes(
    finish: ChromeFinish,
    supported: Boolean,
    heldOff: Boolean,
): Int =
    when {
        finish == ChromeFinish.Flat -> R.string.appearance_theme_note_normal
        !supported -> R.string.appearance_theme_note_unsupported
        heldOff -> R.string.appearance_theme_note_held_off
        else -> R.string.appearance_theme_note_glass
    }

/** The line under the Dynamic Cover Accent label. */
@StringRes
internal fun dynamicCoverSummaryRes(enabled: Boolean): Int =
    if (enabled) R.string.appearance_dynamic_cover_on else R.string.appearance_dynamic_cover_off

/** The line under the Launch Animation label: held off while Reduce Visual Effects is on, else what the switch does. */
@StringRes
internal fun launchFlipSummaryRes(
    enabled: Boolean,
    heldOff: Boolean,
): Int =
    when {
        heldOff -> R.string.appearance_launch_flip_held
        enabled -> R.string.appearance_launch_flip_on
        else -> R.string.appearance_launch_flip_off
    }

/** The line under the Reduce Visual Effects label. */
@StringRes
internal fun reduceEffectsSummaryRes(enabled: Boolean): Int =
    if (enabled) R.string.appearance_reduce_effects_on else R.string.appearance_reduce_effects_off
