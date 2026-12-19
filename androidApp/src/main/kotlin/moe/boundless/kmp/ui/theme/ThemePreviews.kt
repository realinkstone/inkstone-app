package moe.boundless.kmp.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import moe.boundless.core.model.design.AppearanceMode
import moe.boundless.core.model.design.ChromeFinish
import moe.boundless.core.model.design.TextRole
import moe.boundless.kmp.ui.BoundlessTheme

/**
 * A card of the theme in use: the text roles, an accent gradient, a native button and switch, and the M3 container tints. It
 * exists so the six looks of [PreviewLooks] can be compared by eye against the Flutter screens; nothing in the app shows it.
 */
@Composable
private fun ThemeSampler() {
    val panel = MaterialTheme.panel
    Column(
        modifier =
            Modifier
                .padding(Dimens.screenGutter)
                .background(panel.surfaceSolid, panel.shapes.card)
                .border(Dimens.dividerFlat, panel.border, panel.shapes.card)
                .padding(Dimens.panelCardPadding),
        verticalArrangement = Arrangement.spacedBy(Dimens.spaceS),
    ) {
        Text("SECTION ONE", style = panel.typography.style(TextRole.Caps), color = panel.accentInk)
        Text("A title in the house face", style = panel.typography.style(TextRole.Title), color = panel.text)
        Text(
            "Body copy reads in the muted ink and wraps to a second line when it has to.",
            style = MaterialTheme.typography.bodyLarge,
            color = panel.textMuted,
        )
        Text("Meta line, 13", style = MaterialTheme.typography.bodySmall, color = panel.textMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.spaceM)) {
            Button(onClick = {}) { Text("Native button") }
            Switch(checked = true, onCheckedChange = {})
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Dimens.chipGap)) {
            Text(
                "Accent",
                style = panel.typography.style(TextRole.Ui),
                color = panel.accent.onAccent,
                modifier =
                    Modifier
                        .background(panel.accent.brush, panel.shapes.button)
                        .padding(Dimens.buttonPadding),
            )
            Text(
                "Chip",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier =
                    Modifier
                        .background(MaterialTheme.colorScheme.secondaryContainer, panel.shapes.pill)
                        .padding(Dimens.chipPadding),
            )
        }
    }
}

@Composable
private fun SamplerPreview(
    finish: ChromeFinish,
    mode: AppearanceMode,
) {
    BoundlessTheme(look = PreviewLooks.of(finish, mode)) {
        Column(Modifier.background(MaterialTheme.panel.background)) { ThemeSampler() }
    }
}

@Preview(name = "Normal dark", showBackground = true)
@Composable
private fun NormalDarkPreview() = SamplerPreview(ChromeFinish.Flat, AppearanceMode.Dark)

@Preview(name = "Normal light", showBackground = true)
@Composable
private fun NormalLightPreview() = SamplerPreview(ChromeFinish.Flat, AppearanceMode.Light)

@Preview(name = "Normal AMOLED", showBackground = true)
@Composable
private fun NormalAmoledPreview() = SamplerPreview(ChromeFinish.Flat, AppearanceMode.Amoled)

@Preview(name = "Liquid Glass dark", showBackground = true)
@Composable
private fun GlassDarkPreview() = SamplerPreview(ChromeFinish.Glass, AppearanceMode.Dark)

@Preview(name = "Liquid Glass light", showBackground = true)
@Composable
private fun GlassLightPreview() = SamplerPreview(ChromeFinish.Glass, AppearanceMode.Light)

@Preview(name = "Liquid Glass AMOLED", showBackground = true)
@Composable
private fun GlassAmoledPreview() = SamplerPreview(ChromeFinish.Glass, AppearanceMode.Amoled)

@Preview(name = "All six looks", showBackground = true)
@Composable
private fun MatrixPreview() = PreviewLooks { ThemeSampler() }
