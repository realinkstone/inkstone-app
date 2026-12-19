package moe.boundless.kmp.settings

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.ContentAction
import moe.boundless.core.model.ContentRating
import moe.boundless.feature.settings.ContentSection
import moe.boundless.feature.settings.SettingsEvent
import moe.boundless.feature.settings.SourcesSection
import moe.boundless.kmp.R
import moe.boundless.kmp.ui.components.AppSpinner
import moe.boundless.kmp.ui.panel.PanelAlertDialog
import moe.boundless.kmp.ui.panel.SettingsRow
import moe.boundless.kmp.ui.panel.SettingsRows
import moe.boundless.kmp.ui.panel.SettingsSwitchRow
import moe.boundless.kmp.ui.tag
import moe.boundless.kmp.ui.theme.PreviewLooks
import moe.boundless.kmp.ui.theme.panel

/** The numbers of the hub cards that are not in the kit. Pure, so a test pins them. */
internal object SettingsCardRecipes {
    /** The spinner in the clear logins row. */
    const val SPINNER_DP = 18

    /** The gap between a rating's label (or its reason) and its control. */
    const val CONTROL_GAP_DP = 8
}

/**
 * The frame the Reading card of the wiring still asks for: an eyebrow over a settings group. It is [SettingsSection] under the
 * name that card knows, kept so the wiring needs no change.
 */
@Composable
internal fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) = SettingsSection(title = title, content = content)
