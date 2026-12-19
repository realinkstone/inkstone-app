package moe.boundless.ui.app.settings.background

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.ArtworkSource
import moe.boundless.core.model.design.BackgroundStyle
import moe.boundless.feature.library.background.BackgroundEvent
import moe.boundless.feature.library.background.BackgroundUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.background_artwork
import moe.boundless.ui.app.resources.background_blur
import moe.boundless.ui.app.resources.background_blurred
import moe.boundless.ui.app.resources.background_gallery
import moe.boundless.ui.app.resources.background_look
import moe.boundless.ui.app.resources.background_no_artwork
import moe.boundless.ui.app.resources.background_note
import moe.boundless.ui.app.resources.background_opacity
import moe.boundless.ui.app.resources.background_overlay
import moe.boundless.ui.app.resources.background_restore
import moe.boundless.ui.app.resources.background_section
import moe.boundless.ui.app.resources.background_source
import moe.boundless.ui.app.resources.background_source_added
import moe.boundless.ui.app.resources.background_source_note
import moe.boundless.ui.app.resources.background_source_read
import moe.boundless.ui.app.resources.background_source_updated
import moe.boundless.ui.app.resources.background_standard
import moe.boundless.ui.app.resources.background_standard_note
import moe.boundless.ui.app.resources.background_title
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.app.settings.SettingsSliderRow
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintChoices
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintSection
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintTone
import moe.boundless.ui.mint.MonoLabel
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Background page. */
public object BackgroundTags {
    public const val SCREEN: String = "background_screen"
    public const val RESTORE: String = "background_restore"
}

/** The Background page in Mint: whether library artwork stands behind the app, which title it is, and how opaque, dark and soft. */
@Composable
public fun BackgroundScreen(
    state: BackgroundUiState,
    onEvent: (BackgroundEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    MintSettingsPage(
        stringResource(Res.string.background_title),
        onBack,
        modifier.testTag(BackgroundTags.SCREEN),
        contentPadding,
        animate,
    ) {
        if (!state.isLoaded) {
            Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
            return@MintSettingsPage
        }
        val styles =
            mapOf(
                BackgroundStyle.Standard to stringResource(Res.string.background_standard),
                BackgroundStyle.Blurred to stringResource(Res.string.background_blurred),
                BackgroundStyle.Gallery to stringResource(Res.string.background_gallery),
            )
        MintSection(stringResource(Res.string.background_section))
        MintBody(stringResource(Res.string.background_note), color = MintColors.Dim)
        MintChoices(BackgroundStyle.entries, state.style, { styles.getValue(it) }, { onEvent(BackgroundEvent.SetStyle(it)) })
        if (state.style == BackgroundStyle.Standard) {
            MintBody(stringResource(Res.string.background_standard_note), Modifier.padding(top = 8.dp), MintColors.Dim)
        } else {
            MintSection(stringResource(Res.string.background_artwork))
            if (state.artwork == null) MintBody(stringResource(Res.string.background_no_artwork), color = MintColors.Dim)
            MonoLabel(stringResource(Res.string.background_source), Modifier.padding(top = 6.dp, bottom = 2.dp), MintColors.Body)
            val sources =
                mapOf(
                    ArtworkSource.LastRead to stringResource(Res.string.background_source_read),
                    ArtworkSource.LastAdded to stringResource(Res.string.background_source_added),
                    ArtworkSource.LastUpdated to stringResource(Res.string.background_source_updated),
                )
            MintChoices(ArtworkSource.entries, state.source, { sources.getValue(it) }, { onEvent(BackgroundEvent.SetSource(it)) })
            MintBody(stringResource(Res.string.background_source_note), Modifier.padding(top = 8.dp), MintColors.Dim)

            MintSection(stringResource(Res.string.background_look))
            SettingsSliderRow(
                stringResource(Res.string.background_opacity),
                state.opacity.toDouble(),
                0.0,
                100.0,
                5.0,
                { "${it.toInt()}%" },
                { onEvent(BackgroundEvent.SetOpacity(it.toInt())) },
            )
            SettingsSliderRow(
                stringResource(Res.string.background_overlay),
                state.overlay.toDouble(),
                0.0,
                100.0,
                5.0,
                { "${it.toInt()}%" },
                { onEvent(BackgroundEvent.SetOverlay(it.toInt())) },
            )
            SettingsSliderRow(
                stringResource(Res.string.background_blur),
                state.blur.toDouble(),
                0.0,
                100.0,
                5.0,
                { "${it.toInt()}" },
                { onEvent(BackgroundEvent.SetBlur(it.toInt())) },
            )
        }
        MintTextAction(
            stringResource(Res.string.background_restore),
            { onEvent(BackgroundEvent.RestoreDefaults) },
            Modifier.padding(top = 22.dp).testTag(BackgroundTags.RESTORE),
            tone = MintTone.Error,
        )
    }
}
