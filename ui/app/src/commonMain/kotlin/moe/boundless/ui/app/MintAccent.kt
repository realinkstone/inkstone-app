package moe.boundless.ui.app

import androidx.compose.ui.graphics.Color
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.ResolvedLook
import moe.boundless.core.model.design.SurfaceTokens
import moe.boundless.ui.mint.MintAccents
import moe.boundless.ui.mint.MintShade

/** The Mint accent for the stored accent id: gold for the default or an unknown id, else the picked Mint accent. */
public fun mintAccentFor(accentId: String?): Color = MintAccents.byId(accentId).color

/** The Mint shade for the stored [mode]: System follows [systemDark], and a dark system gives Dark, not true black. */
public fun mintShadeFor(
    mode: AppearanceMode,
    systemDark: Boolean,
): MintShade =
    when (mode) {
        AppearanceMode.Light -> MintShade.Light
        AppearanceMode.Dark -> MintShade.Dark
        AppearanceMode.Amoled -> MintShade.Black
        AppearanceMode.System -> if (systemDark) MintShade.Dark else MintShade.Light
    }

/** The Mint shade of a resolved look. */
public fun ResolvedLook.mintShade(): MintShade =
    when {
        !dark -> MintShade.Light
        surface == SurfaceTokens.Amoled -> MintShade.Black
        else -> MintShade.Dark
    }
