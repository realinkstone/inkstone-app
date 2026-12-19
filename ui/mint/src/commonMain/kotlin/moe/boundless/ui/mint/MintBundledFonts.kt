package moe.boundless.ui.mint

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import moe.boundless.ui.mint.resources.Res
import moe.boundless.ui.mint.resources.instrument_serif
import moe.boundless.ui.mint.resources.inter_medium
import moe.boundless.ui.mint.resources.inter_regular
import moe.boundless.ui.mint.resources.inter_semibold
import moe.boundless.ui.mint.resources.plex_mono_medium
import moe.boundless.ui.mint.resources.plex_mono_regular
import org.jetbrains.compose.resources.Font

/** The bundled faces: Instrument Serif, Inter and IBM Plex Mono, all OFL. Licences in ui/mint/licenses. */
@Composable
public fun rememberMintFonts(): MintFonts {
    // Archivo has no Cyrillic, and a system font standing in glyph by glyph looks torn: those languages get Inter throughout.
    if (Locale.current.language in CYRILLIC_LANGUAGES) {
        val inter =
            FontFamily(
                Font(Res.font.inter_regular, FontWeight.Normal),
                Font(Res.font.inter_medium, FontWeight.Medium),
                Font(Res.font.inter_semibold, FontWeight.SemiBold),
                Font(Res.font.inter_semibold, FontWeight.Bold),
                Font(Res.font.inter_semibold, FontWeight.Black),
            )
        return MintFonts(
            display = inter,
            displayWide = inter,
            buttonWide = inter,
            mono = FontFamily(Font(Res.font.plex_mono_regular, FontWeight.Normal), Font(Res.font.plex_mono_medium, FontWeight.Medium)),
        )
    }
    // Inkstone: Instrument Serif (OFL) for headlines, Inter for body and buttons, IBM Plex Mono for labels, as on inkstone.web.app.
    val inter =
        FontFamily(
            Font(Res.font.inter_regular, FontWeight.Normal),
            Font(Res.font.inter_medium, FontWeight.Medium),
            Font(Res.font.inter_semibold, FontWeight.SemiBold),
            Font(Res.font.inter_semibold, FontWeight.Bold),
            Font(Res.font.inter_semibold, FontWeight.ExtraBold),
            Font(Res.font.inter_semibold, FontWeight.Black),
        )
    return MintFonts(
        display = inter,
        displayWide = FontFamily(Font(Res.font.instrument_serif, FontWeight.Normal)),
        buttonWide = inter,
        mono = FontFamily(Font(Res.font.plex_mono_regular, FontWeight.Normal), Font(Res.font.plex_mono_medium, FontWeight.Medium)),
    )
}

private val CYRILLIC_LANGUAGES = setOf("ru", "uk", "bg", "be", "sr", "mk", "kk", "ky", "mn", "tg")
