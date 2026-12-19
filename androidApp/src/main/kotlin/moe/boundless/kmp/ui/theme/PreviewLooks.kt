package moe.boundless.kmp.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import moe.boundless.core.model.design.AccentPalettes
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.AppearanceSettings
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.GlassTier
import moe.boundless.core.model.design.LookEnvironment
import moe.boundless.core.model.design.LookPlatform
import moe.boundless.core.model.design.LookResolver
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.kmp.ui.BoundlessTheme

/** One cell of the preview matrix. */
internal class PreviewLook(
    /** A short name for a preview title. */
    val name: String,
    /** The look to draw with. */
    val look: ResolvedLook,
)

/**
 * The preview matrix of the Flutter look (design 10): Normal and Liquid Glass, each in dark, light and AMOLED. Every composable
 * of the kit previews itself in all six, through [PreviewLooks] or one `@Preview` per cell using [of].
 */
internal object PreviewLooks {
    /** The six looks on the Default accent, Normal first. */
    val all: List<PreviewLook> =
        listOf(ChromeFinish.Flat, ChromeFinish.Glass).flatMap { finish ->
            listOf(AppearanceMode.Dark, AppearanceMode.Light, AppearanceMode.Amoled).map { mode ->
                PreviewLook(name(finish, mode), of(finish, mode))
            }
        }

    /**
     * The look of [finish] in [mode] on the [accentId] accent, resolved for an Android phone with nothing special on. The resolver
     * draws glass whatever the finish (glass is the only look), so a flat finish is forced here: the kit still has its solid recipes,
     * and its previews and tests draw them through this.
     */
    fun of(
        finish: ChromeFinish,
        mode: AppearanceMode,
        accentId: String = AccentPalettes.DEFAULT_ID,
    ): ResolvedLook {
        val look =
            LookResolver.resolve(
                AppearanceSettings(accentId = accentId, mode = mode, finish = finish),
                LookEnvironment(platform = LookPlatform.Android),
            )
        return if (finish == ChromeFinish.Flat) look.copy(tier = GlassTier.Flat, ambient = false) else look
    }

    /** The title of a matrix cell, such as `Normal dark`. */
    fun name(
        finish: ChromeFinish,
        mode: AppearanceMode,
    ): String = "${if (finish == ChromeFinish.Flat) "Normal" else "Liquid Glass"} ${mode.storedName}"
}

/**
 * Draws [content] once in each look of [PreviewLooks.all], stacked, each in its own [BoundlessTheme] on a page of that look's
 * background. For previews only.
 */
@Composable
internal fun PreviewLooks(content: @Composable (PreviewLook) -> Unit) {
    Column {
        for (cell in PreviewLooks.all) {
            BoundlessTheme(look = cell.look) {
                Box(Modifier.background(MaterialTheme.panel.background)) { content(cell) }
            }
        }
    }
}
