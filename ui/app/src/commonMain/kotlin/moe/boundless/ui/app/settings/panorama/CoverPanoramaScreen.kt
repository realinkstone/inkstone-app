package moe.boundless.ui.app.settings.panorama

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.panorama.PanoramaLook
import moe.boundless.core.model.panorama.PanoramaSpeed
import moe.boundless.feature.settings.panorama.CoverPanoramaEvent
import moe.boundless.feature.settings.panorama.CoverPanoramaUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.panorama_background
import moe.boundless.ui.app.resources.panorama_footer
import moe.boundless.ui.app.resources.panorama_look
import moe.boundless.ui.app.resources.panorama_look_crisp
import moe.boundless.ui.app.resources.panorama_look_crisp_note
import moe.boundless.ui.app.resources.panorama_look_hazy
import moe.boundless.ui.app.resources.panorama_look_hazy_note
import moe.boundless.ui.app.resources.panorama_look_smooth
import moe.boundless.ui.app.resources.panorama_look_smooth_note
import moe.boundless.ui.app.resources.panorama_motion
import moe.boundless.ui.app.resources.panorama_moving
import moe.boundless.ui.app.resources.panorama_moving_note
import moe.boundless.ui.app.resources.panorama_moving_reduced
import moe.boundless.ui.app.resources.panorama_note_off
import moe.boundless.ui.app.resources.panorama_note_on
import moe.boundless.ui.app.resources.panorama_panorama
import moe.boundless.ui.app.resources.panorama_speed
import moe.boundless.ui.app.resources.panorama_speed_fast
import moe.boundless.ui.app.resources.panorama_speed_normal
import moe.boundless.ui.app.resources.panorama_speed_note
import moe.boundless.ui.app.resources.panorama_speed_slow
import moe.boundless.ui.app.resources.panorama_standard
import moe.boundless.ui.app.resources.panorama_title
import moe.boundless.ui.app.resources.panorama_turn_on
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintToggleRow
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Cover Panorama page. */
public object CoverPanoramaTags {
    public const val SCREEN: String = "cover_panorama_screen"
}

/** The Cover Panorama page in Mint: Standard or Panorama behind series pages, the blur look, and whether and how fast the cover moves. */
@Composable
public fun CoverPanoramaScreen(
    state: CoverPanoramaUiState,
    onEvent: (CoverPanoramaEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    MintSettingsPage(
        stringResource(Res.string.panorama_title),
        onBack,
        modifier.testTag(CoverPanoramaTags.SCREEN),
        contentPadding,
        animate,
    ) {
        if (!state.isLoaded) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
            return@MintSettingsPage
        }
        val settings = state.settings
        MintSection(stringResource(Res.string.panorama_background))
        MintBody(
            stringResource(if (settings.enabled) Res.string.panorama_note_on else Res.string.panorama_note_off),
            color = MintColors.Dim,
        )
        val panoramaName = stringResource(Res.string.panorama_panorama)
        val standardName = stringResource(Res.string.panorama_standard)
        MintChoices(
            listOf(false, true),
            settings.enabled,
            { if (it) panoramaName else standardName },
            { onEvent(CoverPanoramaEvent.SetEnabled(it)) },
        )
        if (!state.showsOptions) {
            MintBody(stringResource(Res.string.panorama_turn_on), Modifier.padding(top = 14.dp), MintColors.Dim)
            return@MintSettingsPage
        }

        MintSection(stringResource(Res.string.panorama_look))
        val looks =
            mapOf(
                PanoramaLook.Crisp to stringResource(Res.string.panorama_look_crisp),
                PanoramaLook.Smooth to stringResource(Res.string.panorama_look_smooth),
                PanoramaLook.Hazy to stringResource(Res.string.panorama_look_hazy),
            )
        MintBody(
            stringResource(
                when (settings.look) {
                    PanoramaLook.Crisp -> Res.string.panorama_look_crisp_note
                    PanoramaLook.Smooth -> Res.string.panorama_look_smooth_note
                    PanoramaLook.Hazy -> Res.string.panorama_look_hazy_note
                },
            ),
            color = MintColors.Dim,
        )
        MintChoices(PanoramaLook.entries, settings.look, { looks.getValue(it) }, { onEvent(CoverPanoramaEvent.SetLook(it)) })

        MintSection(stringResource(Res.string.panorama_motion))
        MintToggleRow(
            stringResource(Res.string.panorama_moving),
            settings.motion,
            { if (animate) onEvent(CoverPanoramaEvent.SetMotion(it)) },
            note = stringResource(if (animate) Res.string.panorama_moving_note else Res.string.panorama_moving_reduced),
        )
        if (state.showsSpeed && animate) {
            MintSection(stringResource(Res.string.panorama_speed))
            MintBody(stringResource(Res.string.panorama_speed_note), color = MintColors.Dim)
            val speeds =
                mapOf(
                    PanoramaSpeed.Slow to stringResource(Res.string.panorama_speed_slow),
                    PanoramaSpeed.Normal to stringResource(Res.string.panorama_speed_normal),
                    PanoramaSpeed.Fast to stringResource(Res.string.panorama_speed_fast),
                )
            MintChoices(PanoramaSpeed.entries, settings.speed, { speeds.getValue(it) }, { onEvent(CoverPanoramaEvent.SetSpeed(it)) })
        }
        MintBody(stringResource(Res.string.panorama_footer), Modifier.padding(top = 14.dp), MintColors.Dim)
    }
}
