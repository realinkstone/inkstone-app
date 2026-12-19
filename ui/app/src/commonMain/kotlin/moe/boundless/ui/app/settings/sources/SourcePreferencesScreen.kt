package moe.boundless.ui.app.settings.sources

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SettingsUiState
import moe.boundless.ui.app.resources.Res
import moe.boundless.ui.app.resources.sourceprefs_clear
import moe.boundless.ui.app.resources.sourceprefs_confirm_cancel
import moe.boundless.ui.app.resources.sourceprefs_confirm_clear
import moe.boundless.ui.app.resources.sourceprefs_confirm_message
import moe.boundless.ui.app.resources.sourceprefs_confirm_title
import moe.boundless.ui.app.resources.sourceprefs_note
import moe.boundless.ui.app.resources.sourceprefs_title
import moe.boundless.ui.app.resources.sourceprefs_update
import moe.boundless.ui.app.settings.MintSettingsPage
import moe.boundless.ui.mint.MintBody
import moe.boundless.ui.mint.MintColors
import moe.boundless.ui.mint.MintDialog
import moe.boundless.ui.mint.MintLineRow
import moe.boundless.ui.mint.MintSpinner
import moe.boundless.ui.mint.MintTextAction
import moe.boundless.ui.mint.MintToast
import moe.boundless.ui.mint.MintToggleRow
import moe.boundless.ui.mint.MintTone
import org.jetbrains.compose.resources.stringResource

/** Test tags of the Source Preferences page. */
public object SourcePreferencesTags {
    public const val SCREEN: String = "source_preferences_screen"
    public const val AUTO_UPDATE: String = "source_preferences_auto_update"
    public const val CLEAR: String = "source_preferences_clear"
}

/** The Source Preferences page in Mint: the update check at launch and clearing the saved logins. */
@Composable
public fun SourcePreferencesScreen(
    state: SettingsUiState,
    onEvent: (SettingsEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
    animate: Boolean = true,
) {
    var confirm by remember { mutableStateOf(false) }
    Box(modifier.fillMaxSize().testTag(SourcePreferencesTags.SCREEN)) {
        MintSettingsPage(stringResource(Res.string.sourceprefs_title), onBack, Modifier, contentPadding, animate) {
            if (!state.isLoaded) {
                Box(Modifier.fillMaxWidth().padding(top = 40.dp), contentAlignment = Alignment.Center) { MintSpinner() }
                return@MintSettingsPage
            }
            MintToggleRow(
                stringResource(Res.string.sourceprefs_update),
                state.sources.autoUpdateOnLaunch,
                { onEvent(SettingsEvent.SetAutoUpdateOnLaunch(it)) },
                Modifier.testTag(SourcePreferencesTags.AUTO_UPDATE),
            )
            MintLineRow(stringResource(Res.string.sourceprefs_clear)) {
                if (state.sources.isClearingLogins) {
                    MintSpinner()
                } else {
                    MintTextAction(
                        stringResource(Res.string.sourceprefs_confirm_clear),
                        { confirm = true },
                        Modifier.testTag(SourcePreferencesTags.CLEAR),
                        tone = MintTone.Error,
                    )
                }
            }
            MintBody(stringResource(Res.string.sourceprefs_note), color = MintColors.Dim)
        }
        if (confirm) {
            MintDialog(
                stringResource(Res.string.sourceprefs_confirm_title),
                { confirm = false },
                message = stringResource(Res.string.sourceprefs_confirm_message),
                animate = animate,
            ) {
                MintTextAction(stringResource(Res.string.sourceprefs_confirm_cancel), { confirm = false }, tone = MintTone.Dim)
                MintTextAction(
                    stringResource(Res.string.sourceprefs_confirm_clear),
                    {
                        confirm = false
                        onEvent(SettingsEvent.ClearSavedLogins)
                    },
                    tone = MintTone.Error,
                )
            }
        }
        MintToast(
            state.message?.id,
            state.message?.text,
            { state.message?.let { onEvent(SettingsEvent.MessageShown(it.id)) } },
            Modifier.align(Alignment.BottomCenter).padding(contentPadding),
            isError = state.message?.isError == true,
        )
    }
}
