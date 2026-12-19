package moe.boundless.kmp.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import moe.boundless.core.model.design.TextRole

/** The style of a text [role] with the color the role draws in. The type scale alone leaves the color to the surrounding content. */
@Composable
internal fun PanelTheme.ink(role: TextRole): TextStyle = typography.style(role).copy(color = colorOf(role.color))
