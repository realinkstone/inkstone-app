package moe.boundless.ui.app.settings

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.FrameRateArea
import moe.boundless.core.model.FrameRateChoice
import moe.boundless.feature.settings.frame.FrameRateEvent
import moe.boundless.feature.settings.frame.FrameRateUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.frame_rate_area_browse
import moe.boundless.ui.app.resources.frame_rate_area_history
import moe.boundless.ui.app.resources.frame_rate_area_library
import moe.boundless.ui.app.resources.frame_rate_area_reader
import moe.boundless.ui.app.resources.frame_rate_area_search
import moe.boundless.ui.app.resources.frame_rate_area_series
import moe.boundless.ui.app.resources.frame_rate_area_settings
import moe.boundless.ui.app.resources.frame_rate_everywhere
import moe.boundless.ui.app.resources.frame_rate_follow
import moe.boundless.ui.app.resources.frame_rate_hz
import moe.boundless.ui.app.resources.frame_rate_max
import moe.boundless.ui.app.resources.frame_rate_note
import moe.boundless.ui.app.resources.frame_rate_note_unknown
import moe.boundless.ui.app.resources.frame_rate_reset
import moe.boundless.ui.app.resources.frame_rate_screens
import moe.boundless.ui.app.resources.frame_rate_title
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The tags the tests find the frame rate controls by. */
public object FrameRateTags {
    public const val SCREEN: String = "frame_rate_screen"
    public const val RESET: String = "frame_rate_reset"

    public fun base(choice: FrameRateChoice): String = "frame_rate_base_${choice.storedName}"

    public fun area(
        area: FrameRateArea,
        choice: FrameRateChoice?,
    ): String = "frame_rate_${area.storedName}_${choice?.storedName ?: "app"}"
}

/**
 * Frame rate in Mint: what the whole app draws at, and each screen that differs. Maximum is the display’s top rate; a lock holds a
 * screen to that rate or the nearest the display has below it. Only rates the display reaches are offered.
 */
@Composable
public fun FrameRateScreen(
    state: FrameRateUiState,
    onEvent: (FrameRateEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    MintSettingsPage(stringResource(Res.string.frame_rate_title), onBack, modifier.testTag(FrameRateTags.SCREEN), contentPadding, animate) {
        if (!state.isLoaded) return@MintSettingsPage
        val max = stringResource(Res.string.frame_rate_max)
        val hz = stringResource(Res.string.frame_rate_hz)
        val label = { choice: FrameRateChoice -> choice.hertz?.let { hz.replace("%1\$d", it.toString()) } ?: max }
        MintBody(
            if (state.deviceHertz > 0) {
                stringResource(Res.string.frame_rate_note, state.deviceHertz)
            } else {
                stringResource(Res.string.frame_rate_note_unknown)
            },
            color = MintColors.Dim,
        )

        MintSection(stringResource(Res.string.frame_rate_everywhere))
        MintChoices(state.options, state.base, label, { onEvent(FrameRateEvent.SetBase(it)) }, optionModifier = {
            Modifier.testTag(FrameRateTags.base(it))
        })

        MintSection(stringResource(Res.string.frame_rate_screens))
        val follow = stringResource(Res.string.frame_rate_follow)
        val choices: List<FrameRateChoice?> = listOf(null) + state.options
        for (row in state.rows) {
            MonoLabel(stringResource(row.area.label()), Modifier.padding(top = 14.dp, bottom = 4.dp), MintColors.Body)
            MintChoices(
                choices,
                row.own,
                { it?.let(label) ?: follow },
                { onEvent(FrameRateEvent.SetArea(row.area, it)) },
                optionModifier = { Modifier.testTag(FrameRateTags.area(row.area, it)) },
            )
        }
        if (state.isCustom) {
            MintTextAction(
                stringResource(Res.string.frame_rate_reset),
                { onEvent(FrameRateEvent.Reset) },
                Modifier.padding(top = 22.dp).testTag(FrameRateTags.RESET),
            )
        }
    }
}

private fun FrameRateArea.label(): StringResource =
    when (this) {
        FrameRateArea.Library -> Res.string.frame_rate_area_library
        FrameRateArea.Browse -> Res.string.frame_rate_area_browse
        FrameRateArea.Search -> Res.string.frame_rate_area_search
        FrameRateArea.History -> Res.string.frame_rate_area_history
        FrameRateArea.Series -> Res.string.frame_rate_area_series
        FrameRateArea.Reader -> Res.string.frame_rate_area_reader
        FrameRateArea.Settings -> Res.string.frame_rate_area_settings
    }
